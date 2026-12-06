package com.babeltower.app;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import okio.ByteString;

/** Main-looper session state; retired-session callbacks never affect a new connection. */
final class RealtimeTranslator {
    enum State { IDLE, CONNECTING, LISTENING, FINISHING, STOPPED, ERROR }
    interface Listener {
        void state(State state,String message);
        void caption(boolean source,String delta);
        void snapshot(boolean source,String text);
        void level(int value);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final OkHttpClient client=new OkHttpClient.Builder()
        .connectTimeout(20,TimeUnit.SECONDS).readTimeout(0,TimeUnit.MILLISECONDS)
        .pingInterval(20,TimeUnit.SECONDS).build();
    private final Listener listener;
    private State state=State.IDLE;
    private long generation;
    private WebSocket socket;
    private Microphone mic;
    private EngineConfig engine;
    private TranslationProtocol protocol;
    private QwenProtocol qwen;
    private DoubaoProtocol doubao;
    private TranscriptSession transcript;
    private Runnable connectTimeout,drainTimeout,expiry;
    private final ListeningHealth health=new ListeningHealth();
    private String healthMessage="";
    private final Runnable healthTick=new Runnable() {
        @Override public void run() {
            if(state!=State.LISTENING) return;
            String next=health.message(android.os.SystemClock.elapsedRealtime(),"正在聆听 · "+engine.languageHint());
            if(!next.equals(healthMessage)) { healthMessage=next; listener.state(state,next); }
            main.postDelayed(this,1000);
        }
    };
    RealtimeTranslator(Listener listener) { this.listener=listener; }
    State state() { return state; }
    boolean active() { return state==State.CONNECTING || state==State.LISTENING || state==State.FINISHING; }
    void start(EngineConfig config,String key,TranscriptSession transcript) {
        Request request=config.request(key); // Validate before activating a session. Never log this request.
        abort();
        final long token=++generation;
        engine=config;
        this.transcript=transcript;
        qwen="qwen".equals(config.provider)?new QwenProtocol(transcript,config.englishClassroom):null;
        doubao="doubao".equals(config.provider)?new DoubaoProtocol(config.sourceLanguage,transcript,config.englishClassroom):null;
        protocol=qwen==null && doubao==null?new TranslationProtocol(config.provider):null;
        change(State.CONNECTING,"连接中 · 尚未开启麦克风");
        connectTimeout=() -> { if(token==generation && state==State.CONNECTING) fail("连接超时，请检查网络、凭据和模型权限"); };
        main.postDelayed(connectTimeout,25000);
        socket=client.newWebSocket(request,new WebSocketListener() {
            @Override public void onOpen(WebSocket ws,Response response) {
                main.post(() -> { if(token!=generation) { ws.cancel(); return; } if(engine.setupOnOpen()) sendSetup(); });
            }
            @Override public void onMessage(WebSocket ws,String text) { receive(token,text,null); }
            @Override public void onMessage(WebSocket ws,ByteString bytes) { receive(token,null,bytes); }
            @Override public void onFailure(WebSocket ws,Throwable error,Response response) {
                final int status=response==null?0:response.code();
                main.post(() -> { if(token==generation) fail(networkError(status)); });
            }
            @Override public void onClosing(WebSocket ws,int code,String reason) {
                ws.close(code,null);
                main.post(() -> {
                    if(token!=generation) return;
                    if(state==State.FINISHING && "gemini".equals(engine.provider)) done("已停止 · 连接已关闭，末尾字幕可能不完整");
                    else fail("连接已关闭（"+code+"），末尾字幕可能不完整；请点开始重连");
                });
            }
        });
    }
    private void receive(long token,String raw,ByteString binary) {
        main.post(() -> {
            if(token!=generation) return;
            try {
                List<TranslationProtocol.Event> events;
                if(doubao!=null) {
                    if(binary==null) { fail("豆包返回了非预期的文本帧，已停止收音；请核对同传服务权限"); return; }
                    events=doubao.events(binary.toByteArray());
                } else {
                    String text=raw!=null?raw:binary.utf8();
                    events=qwen!=null?qwen.events(text):protocol.events(text);
                }
                for(TranslationProtocol.Event event:events) {
                    if(token!=generation) break;
                    handle(event);
                }
            } catch(Exception e) { fail("服务端返回了无法识别的翻译协议，请检查模型版本"); }
        });
    }
    private void sendSetup() {
        try {
            if(doubao!=null) send(doubao.setup());
            else send(qwen!=null?qwen.setup():protocol.setup());
        } catch(Exception e) { fail("无法创建翻译配置"); }
    }
    private void handle(TranslationProtocol.Event event) {
        health.event(android.os.SystemClock.elapsedRealtime(),event.kind,event.text);
        switch(event.kind) {
            case "created": if(state==State.CONNECTING) sendSetup(); break;
            case "ready":
                if(state!=State.CONNECTING) break;
                remove(connectTimeout);
                health.start(android.os.SystemClock.elapsedRealtime());
                healthMessage="正在聆听 · "+engine.languageHint();
                change(State.LISTENING,healthMessage);
                main.postDelayed(healthTick,1000);
                final long token=generation;
                mic=new Microphone();
                mic.start(engine.sampleRate(),engine.chunkMillis(),new Microphone.Listener() {
                    public void audio(byte[] bytes,int level) {
                        main.post(() -> {
                            if(token!=generation || (state!=State.LISTENING && state!=State.FINISHING)) return;
                            try {
                                boolean sent;
                                if(doubao!=null) sent=send(doubao.audio(bytes));
                                else {
                                    String encoded=Base64.encodeToString(bytes,Base64.NO_WRAP);
                                    sent=send(qwen!=null?qwen.audio(encoded):protocol.audio(encoded));
                                }
                                if(sent) {
                                    health.audio(android.os.SystemClock.elapsedRealtime(),level);
                                    listener.level(state==State.LISTENING?level:0);
                                }
                            } catch(Exception e) { fail("音频编码失败，请重试"); }
                        });
                    }
                    public void failed(String message) { main.post(() -> { if(token==generation) fail(message); }); }
                    public void stopped() {
                        main.post(() -> { if(token==generation && state==State.FINISHING) { mic=null; closeInput(); } });
                    }
                });
                break;
            case "source":
                if(transcript!=null) transcript.update(true,"stream",event.text,false,false);
                listener.caption(true,event.text); break;
            case "target":
                if(transcript!=null) transcript.update(false,"stream",event.text,false,false);
                listener.caption(false,event.text); break;
            case "sourceSnapshot": listener.snapshot(true,event.text); break;
            case "targetSnapshot": listener.snapshot(false,event.text); break;
            case "error": fail(apiError(event.text)); break;
            case "closed":
                if(state==State.FINISHING) done("已停止 · 服务端字幕收尾完成");
                else done("服务端已结束会话 · 请点开始继续");
                break;
            case "canceled": done("服务端已取消会话 · 末尾字幕可能不完整"); break;
            case "turnComplete": break; // Gemini translation has no guaranteed final-turn handshake.
            case "goAway":
                if(state==State.LISTENING) finish("服务端会话即将到期 · 正在收尾，请稍后重新开始");
                else if(state==State.CONNECTING) fail("服务端会话不可用，请重新开始");
                break;
            case "expires":
                remove(expiry);
                long delay=Math.max(0,Long.parseLong(event.text)*1000-System.currentTimeMillis()-10000);
                expiry=() -> { if(active()) finish("会话即将到期 · 正在收尾，请稍后重新开始"); };
                main.postDelayed(expiry,delay);
                break;
        }
    }
    private boolean canSend() {
        if(socket==null) return false;
        if(socket.queueSize()>128*1024) { fail("网络发送积压，已停止收音；请改善网络后重试"); return false; }
        return true;
    }
    private boolean send(String message) {
        if(!canSend()) return false;
        if(!socket.send(message)) { fail("连接不可用，请重新开始"); return false; }
        return true;
    }
    private boolean send(byte[] message) {
        if(!canSend()) return false;
        if(!socket.send(ByteString.of(message))) { fail("连接不可用，请重新开始"); return false; }
        return true;
    }
    void clearCaptions() { if(qwen!=null) qwen.clearCaptions(); if(doubao!=null) doubao.clearCaptions(); }
    void finish() { finish("已停止收音 · 正在接收末尾字幕…"); }
    private void finish(String message) {
        if(state==State.FINISHING) return;
        if(state==State.CONNECTING) { done("已取消连接"); return; }
        if(state!=State.LISTENING) return;
        change(State.FINISHING,message); listener.level(0);
        final long token=generation;
        drainTimeout=() -> { if(token==generation) fail("麦克风收尾超时，已终止会话；末尾字幕可能不完整"); };
        main.postDelayed(drainTimeout,3000);
        if(mic!=null) mic.stop(true); else closeInput();
    }
    private void closeInput() {
        remove(drainTimeout);
        final long token=generation; listener.level(0);
        try {
            boolean sent=doubao!=null?send(doubao.finish()):send(qwen!=null?qwen.finish():protocol.finish());
            if(!sent) return;
        } catch(Exception e) { fail("收尾失败，末尾字幕可能不完整"); return; }
        drainTimeout=() -> { if(token==generation) done("gemini".equals(engine.provider)?
            "已停止 · 已等待 5 秒收尾，末尾字幕可能不完整":"已停止 · 收尾超时，末尾字幕可能不完整"); };
        main.postDelayed(drainTimeout,engine.drainMillis());
    }
    void abort() { release(); state=State.IDLE; }
    void dispose() { abort(); client.dispatcher().executorService().shutdown(); client.connectionPool().evictAll(); }
    private void stopMic() { if(mic!=null) { mic.stop(false); mic=null; } listener.level(0); }
    private void release() {
        main.removeCallbacks(healthTick);
        generation++; transcript=null; qwen=null; doubao=null; protocol=null; stopMic(); remove(connectTimeout); remove(drainTimeout); remove(expiry);
        if(socket!=null) { socket.cancel(); socket=null; }
    }
    private void done(String message) {
        if(socket!=null) socket.close(1000,"Translation stopped");
        socket=null; release(); change(State.STOPPED,message);
    }
    private void fail(String message) { release(); change(State.ERROR,message); }
    private void change(State next,String message) { state=next; listener.state(next,message); }
    private void remove(Runnable task) { if(task!=null) main.removeCallbacks(task); }
    private static String networkError(int code) {
        if(code==401) return "认证失败（401）· 请在设置中检查对应平台的凭据";
        if(code==403) return "访问被拒绝（403）· 请检查模型开通、账号地区与接入平台";
        if(code==404) return "模型或接口不可用（404）· 请核对账号模型权限和接入平台";
        if(code==429) return "额度不足或请求过多（429）· 请检查账单与限额";
        if(code>=500) return "服务商暂时不可用（"+code+"）· 请稍后重试";
        return "连接失败 · 请检查网络、设备时间和官方 API 可达性，再点开始重连";
    }
    private static String apiError(String code) {
        String c=code.toLowerCase(java.util.Locale.ROOT);
        if(c.contains("key") || c.contains("auth") || c.equals("401")) return "凭据认证失败 · 请在设置中重新配置，临时凭据可能已过期";
        if(c.contains("quota") || c.contains("rate") || c.contains("exhausted") || c.equals("429")) return "服务商额度或速率限制 · 请检查账单后重试";
        if(c.contains("permission") || c.equals("403")) return "账号没有此模型权限，请检查开通状态、平台和地区";
        if(c.contains("incomplete") || c.contains("response_failed") || c.contains("response_cancelled")) return "模型响应未完整完成，已停止；请重试，勿将当前字幕视为完整结果";
        if(c.equals("asr_failed")) return "千问原文识别失败，已停止；请检查音频和服务权限后重试";
        if(c.equals("45000151")) return "豆包拒绝音频格式；请核对设备音频采集与同传接口版本";
        if(c.equals("45000001")) return "豆包请求参数无效；请检查所选语言和同传 2.0 权限";
        if(c.equals("45000081")) return "豆包等待音频超时，已停止；请检查麦克风与网络";
        return "服务商拒绝翻译配置或请求 · 请检查凭据、模型权限及 API 版本；未自动重试扣费";
    }
}
