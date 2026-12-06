package com.babeltower.app;

import android.os.Handler;
import android.os.Looper;
import com.babeltower.app.doubao.proto.AstService;
import com.babeltower.app.doubao.proto.Events;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONObject;

/** Credential/model setup probe only: never captures, encodes or sends audio.
 * All public methods and result callbacks use the main thread. Cancellation is silent.
 * Ready proves configuration acceptance only, not translation quality or the audio path.
 */
public final class ConnectionProbe {
    public interface Listener { void result(boolean success, String message); }

    static final long TIMEOUT_MILLIS = 25000;
    static final long CLOSE_TIMEOUT_MILLIS = 2000;
    static final int MAX_MESSAGE_SIZE = 64 * 1024;
    private static final String SUCCESS = "连接测试通过 · 服务端已就绪并受理配置；未测试音频通路或翻译质量";
    private static final String PROTOCOL_ERROR = "服务端协议响应异常，无法确认配置；请核对模型版本和接入平台";
    private static final String CLOSED = "服务端在就绪前结束连接，未确认配置；请检查模型权限后重试";
    private static final String SEND_ERROR = "连接发送失败，未确认配置；请检查网络后重试";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final WebSocket.Factory factory;
    private final OkHttpClient ownedClient;
    private final Set<Attempt> closing = new HashSet<>();
    private long generation;
    private Attempt current;
    private boolean disposed;

    public ConnectionProbe() {
        this(new OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS).build(), true);
    }

    /** Injected factories remain caller-owned. No real network is needed in tests. */
    ConnectionProbe(WebSocket.Factory factory) { this(factory, false); }

    private ConnectionProbe(WebSocket.Factory factory, boolean own) {
        if (factory == null) throw new IllegalArgumentException("缺少连接工厂");
        this.factory = factory;
        ownedClient = own ? (OkHttpClient) factory : null;
    }

    public void start(EngineConfig config, String key, Listener listener) {
        requireMain();
        if (listener == null) throw new IllegalArgumentException("缺少测试监听器");
        cancel();
        final Attempt attempt = new Attempt(generation, listener);
        current = attempt;
        if (disposed) {
            main.post(() -> fail(attempt, "连接测试器已释放，请重新打开设置"));
            return;
        }
        final Request request;
        try {
            request = config.request(key);
            attempt.provider = config.provider;
            attempt.setupOnOpen = config.setupOnOpen();
            if ("doubao".equals(config.provider)) attempt.doubao = new DoubaoProtocol(config.sourceLanguage,null,config.englishClassroom);
            else if ("qwen".equals(config.provider)) attempt.qwen = new QwenProtocol();
            else attempt.protocol = new TranslationProtocol(config.provider);
        } catch (RuntimeException ignored) {
            main.post(() -> fail(attempt, "凭据格式或引擎配置无效，请检查对应平台的设置"));
            return;
        }
        attempt.timeout = () -> fail(attempt, "连接测试超时，未收到服务端就绪确认；请检查网络、凭据和模型权限");
        main.postDelayed(attempt.timeout, TIMEOUT_MILLIS);
        try {
            attempt.socket = factory.newWebSocket(request, new WebSocketListener() {
                @Override public void onOpen(WebSocket ws, Response response) {
                    main.post(() -> {
                        if (!live(attempt)) { if (!closing.contains(attempt)) safeCancel(ws); return; }
                        attempt.opened = true;
                        if (attempt.setupOnOpen) setup(attempt);
                    });
                }
                @Override public void onMessage(WebSocket ws, String text) {
                    // Check before queuing or JSON parsing; never retain an oversized message on the main queue.
                    if (text.length() > MAX_MESSAGE_SIZE) oversized(attempt);
                    else main.post(() -> receive(attempt, text, null));
                }
                @Override public void onMessage(WebSocket ws, ByteString bytes) {
                    if (bytes.size() > MAX_MESSAGE_SIZE) oversized(attempt);
                    else main.post(() -> receive(attempt, null, bytes));
                }
                @Override public void onFailure(WebSocket ws, Throwable error, Response response) {
                    final int status = response == null ? 0 : response.code();
                    // Never retain/log throwable, request URL, response body or server-supplied reason.
                    main.post(() -> {
                        releaseClosing(attempt, true);
                        fail(attempt, networkError(status));
                    });
                }
                @Override public void onClosing(WebSocket ws, int code, String reason) {
                    main.post(() -> {
                        if (live(attempt)) fail(attempt, CLOSED);
                        else if (!closing.contains(attempt)) safeCancel(ws);
                    });
                }
                @Override public void onClosed(WebSocket ws, int code, String reason) {
                    main.post(() -> {
                        releaseClosing(attempt, false);
                        fail(attempt, CLOSED);
                    });
                }
            });
            if (attempt.socket == null) main.post(() -> fail(attempt, SEND_ERROR));
        } catch (RuntimeException ignored) {
            main.post(() -> fail(attempt, networkError(0)));
        }
    }

    public boolean active() { requireMain(); return current != null; }

    public void cancel() {
        requireMain();
        generation++;
        if (current != null) {
            remove(current.timeout);
            safeCancel(current.socket);
            current.listener = null;
            current = null;
        }
        for (Attempt attempt : new ArrayList<>(closing)) releaseClosing(attempt, true);
    }

    public void dispose() {
        requireMain();
        cancel();
        disposed = true;
        if (ownedClient != null) {
            ownedClient.dispatcher().executorService().shutdown();
            ownedClient.connectionPool().evictAll();
        }
    }

    private void oversized(Attempt attempt) {
        main.post(() -> fail(attempt, "服务端消息过大，已终止连接测试；未解析消息内容"));
    }

    private void receive(Attempt attempt, String raw, ByteString binary) {
        if (!live(attempt)) return;
        try {
            if (attempt.doubao != null) {
                if (binary == null) { fail(attempt, PROTOCOL_ERROR); return; }
                AstService.TranslateResponse response = AstService.TranslateResponse.parseFrom(binary.toByteArray());
                int status = response.getResponseMeta().getStatusCode();
                int event = response.getEventValue();
                if ((status != 0 && status != 20000000) || event == Events.Type.SessionFailed_VALUE) {
                    fail(attempt, apiError(Integer.toString(status))); return;
                }
                if (event == Events.Type.SessionStarted_VALUE) ready(attempt);
                else if (event == Events.Type.SessionFinished_VALUE || event == Events.Type.SessionCanceled_VALUE)
                    fail(attempt, CLOSED);
                return;
            }
            // Parse control messages only; do not accumulate captions or decode audio/base64.
            String text = raw != null ? raw : binary.utf8();
            if (!boundedJsonDepth(text)) { fail(attempt, PROTOCOL_ERROR); return; }
            JSONObject root = new JSONObject(text);
            String type = root.optString("type");
            if (root.has("error") || "error".equals(type)) {
                JSONObject error = root.optJSONObject("error");
                fail(attempt, apiError(error == null ? "" : error.optString("code", error.optString("status"))));
                return;
            }
            if ("gemini".equals(attempt.provider)) {
                if (root.has("goAway")) fail(attempt, CLOSED);
                else if (root.has("setupComplete")) {
                    if (root.optJSONObject("setupComplete") == null) fail(attempt, PROTOCOL_ERROR);
                    else ready(attempt);
                }
            } else {
                if ("session.created".equals(type)) setup(attempt);
                else if ("session.updated".equals(type)) ready(attempt);
                else if ("session.closed".equals(type) || "session.finished".equals(type)) fail(attempt, CLOSED);
                else if ("conversation.item.input_audio_transcription.failed".equals(type))
                    fail(attempt, apiError(""));
            }
        } catch (Exception ignored) {
            fail(attempt, PROTOCOL_ERROR);
        }
    }

    private void setup(Attempt attempt) {
        if (!live(attempt) || attempt.setupSent) return;
        if (!attempt.opened) { fail(attempt, PROTOCOL_ERROR); return; }
        try {
            boolean sent = attempt.doubao != null ? attempt.socket.send(ByteString.of(attempt.doubao.setup()))
                    : attempt.socket.send(attempt.qwen != null ? attempt.qwen.setup() : attempt.protocol.setup());
            if (!sent) { fail(attempt, SEND_ERROR); return; }
            attempt.setupSent = true;
        } catch (Exception ignored) { fail(attempt, SEND_ERROR); }
    }

    private void ready(Attempt attempt) {
        if (!live(attempt)) return;
        // A ready received before our setup was sent cannot prove this configuration was accepted.
        if (!attempt.setupSent) { fail(attempt, PROTOCOL_ERROR); return; }
        remove(attempt.timeout);
        current = null;
        Listener listener = attempt.listener;
        attempt.listener = null;
        boolean graceful = false;
        try {
            boolean sent = attempt.doubao != null ? attempt.socket.send(ByteString.of(attempt.doubao.finish()))
                    : attempt.socket.send(attempt.qwen != null ? attempt.qwen.finish() : attempt.protocol.finish());
            graceful = sent && attempt.socket.close(1000, "Connection probe complete");
        } catch (Exception ignored) { /* Ready remains true even if teardown cannot be enqueued. */ }
        if (graceful) {
            closing.add(attempt);
            attempt.closeTimeout = () -> releaseClosing(attempt, true);
            main.postDelayed(attempt.closeTimeout, CLOSE_TIMEOUT_MILLIS);
        } else safeCancel(attempt.socket);
        listener.result(true, graceful ? SUCCESS : SUCCESS + "；连接已强制释放");
    }

    private void fail(Attempt attempt, String message) {
        if (!live(attempt)) return;
        remove(attempt.timeout);
        current = null;
        safeCancel(attempt.socket);
        Listener listener = attempt.listener;
        attempt.listener = null;
        listener.result(false, message);
    }

    private boolean live(Attempt attempt) { return current == attempt && attempt.generation == generation; }
    private void releaseClosing(Attempt attempt, boolean force) {
        if (!closing.remove(attempt)) return;
        remove(attempt.closeTimeout);
        if (force) safeCancel(attempt.socket);
        attempt.socket = null;
    }
    private void remove(Runnable task) { if (task != null) main.removeCallbacks(task); }
    private static void safeCancel(WebSocket socket) {
        if (socket != null) try { socket.cancel(); } catch (RuntimeException ignored) { }
    }
    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) throw new IllegalStateException("请在主线程调用连接测试器");
    }

    // A small payload can still exhaust the Android JSON parser stack through deep nesting.
    private static boolean boundedJsonDepth(String text) {
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '{' || c == '[') { if (++depth > 32) return false; }
            else if (c == '}' || c == ']') { if (--depth < 0) return false; }
            else if (c == '/' || c == '#') return false; // Do not accept lenient-parser comments.
        }
        return depth == 0 && quote == 0; // Remaining syntax is validated by JSONObject.
    }

    private static String networkError(int status) {
        switch (status) {
            case 401: return "凭据认证失败，请检查对应平台的 API Key";
            case 403: return "访问被拒绝，请检查模型权限、账号地区和接入平台";
            case 404: return "模型或接口不可用，请核对模型权限和接入平台";
            case 429: return "额度不足或请求过多，请检查账单和速率限制";
            default: return status >= 500 && status <= 599 ? "服务商暂时不可用，请稍后重试"
                    : "连接失败，请检查网络、设备时间和官方 API 可达性";
        }
    }

    private static String apiError(String code) {
        // Exact allowlist: never display any server field (even an apparent error code).
        switch (code) {
            case "401": case "UNAUTHENTICATED": case "invalid_api_key": case "invalid_api_key_error":
                return networkError(401);
            case "403": case "PERMISSION_DENIED": case "permission_denied":
                return networkError(403);
            case "404": case "NOT_FOUND": case "model_not_found": return networkError(404);
            case "429": case "RESOURCE_EXHAUSTED": case "insufficient_quota": case "rate_limit_exceeded":
                return networkError(429);
            case "45000001": return "服务商拒绝会话参数，请检查源语言和同传服务权限";
            default: return "服务商拒绝会话配置，请检查凭据、模型权限和接入平台";
        }
    }

    private static final class Attempt {
        final long generation;
        Listener listener;
        String provider;
        boolean setupOnOpen, opened, setupSent;
        WebSocket socket;
        TranslationProtocol protocol;
        QwenProtocol qwen;
        DoubaoProtocol doubao;
        Runnable timeout, closeTimeout;
        Attempt(long generation, Listener listener) { this.generation = generation; this.listener = listener; }
    }
}
