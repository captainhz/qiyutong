package com.babeltower.app;

/** Transient health signals only: no audio, transcript text, or credentials are retained. */
final class ListeningHealth {
    private long started, audio=-1, audible=-1, source=-1, firstSource=-1, target=-1, noticeAt=-1;
    private String notice="";

    void start(long now) {
        started=now; audio=audible=source=firstSource=target=noticeAt=-1; notice="";
    }
    void audio(long now,int level) {
        audio=now;
        if(level>=5) audible=now;
    }
    void event(long now,String kind,String text) {
        if("diagnostic".equals(kind)) { notice=text; noticeAt=now; }
        else if(!text.trim().isEmpty()) {
            if("source".equals(kind) || "sourceSnapshot".equals(kind)) {
                source=now;
                if(firstSource<0) firstSource=now;
            }
            if("target".equals(kind) || "targetSnapshot".equals(kind)) target=now;
            if(source==now || target==now) { notice=""; noticeAt=-1; }
        }
    }
    String message(long now,String normal) {
        if(now-started<6000) return normal;
        if(audio<0 || now-audio>=5000)
            return "未收到麦克风数据 · 请检查系统麦克风权限，或停止后重试";
        if(noticeAt>=0 && now-noticeAt<8000) {
            if("filtered".equals(notice)) return "英语课堂 · 已跳过中文或非英文发言";
            if("timing".equals(notice)) return "豆包字幕缺少有效时间信息 · 暂无法确认课堂译文，请停止后重试";
            if("muted".equals(notice)) return "豆包暂未检测到语音 · 请靠近麦克风，并检查其他录音应用";
        }
        if(now-(audible<0?started:audible)>=8000)
            return "收音很弱或无声 · 请靠近麦克风，检查系统麦克风开关与其他录音应用";
        if(source<0 && target<0 && now-started>=15000)
            return "已收到声音，尚无字幕 · 请说一整句英文并稍作停顿；持续无字幕请停止重试";
        if(source>=0 && now-(target<0?firstSource:target)>=15000 && now-source<10000)
            return "英文已收到，正在等待中文译文 · 持续无译文请停止重试";
        return normal;
    }
}
