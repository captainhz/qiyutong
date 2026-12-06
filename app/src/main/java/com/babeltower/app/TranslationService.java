package com.babeltower.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;

public final class TranslationService extends Service implements RealtimeTranslator.Listener {
    private static final String CHANNEL = "live_translation";
    private static final String STOP = "com.babeltower.app.STOP_TRANSLATION";
    private static final int NOTIFICATION_ID = 1;
    private final CaptionBuffer source = new CaptionBuffer(), target = new CaptionBuffer();
    private RealtimeTranslator translator;
    private RealtimeTranslator.Listener listener;
    private TranscriptFiles files;
    private TranscriptSession transcript, pendingSave;
    private TranscriptSession reviewTranscript;
    private RealtimeTranslator.State lastState = RealtimeTranslator.State.IDLE;
    private String message = "准备就绪 · 点击开始聆听";
    private String engineName;
    private long started;
    private String copyingRecord;
    private final BroadcastReceiver sleep = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                stopNow("设备已息屏 · 收音停止");
            }
        }
    };

    final class LocalBinder extends Binder {
        TranslationService service() { return TranslationService.this; }
    }

    @Override public void onCreate() {
        super.onCreate();
        files = new TranscriptFiles(getFilesDir());
        translator = new RealtimeTranslator(this);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(sleep, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(sleep, filter);
    }

    @Override public IBinder onBind(Intent intent) { return new LocalBinder(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            if (active()) translator.finish();
            else stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    boolean active() { return translator.active(); }
    RealtimeTranslator.State currentState() { return translator.state(); }
    long started() { return started; }
    String engineName() { return engineName; }
    boolean hasPendingSave() { return pendingSave != null; }

    int counterpart(boolean original, String visible, String otherVisible, int offset) {
        return reviewTranscript == null ? -1
            : reviewTranscript.alignment.counterpart(original, visible, otherVisible, offset);
    }

    void attach(RealtimeTranslator.Listener next) {
        listener = next;
        next.snapshot(true, source.value());
        next.snapshot(false, target.value());
        next.state(lastState, message);
    }

    void detach(RealtimeTranslator.Listener previous) {
        if (listener == previous) listener = null;
    }

    void begin(EngineConfig config, String key) {
        if (active() || pendingSave != null) return;
        PowerManager power = getSystemService(PowerManager.class);
        if (!power.isInteractive()) return;
        try {
            startService(new Intent(this, TranslationService.class));
            startForeground(NOTIFICATION_ID, notification());
        } catch (RuntimeException e) {
            state(RealtimeTranslator.State.ERROR, "无法在后台继续收音，请在祺语通主界面重试");
            return;
        }
        source.clear();
        target.clear();
        copyingRecord=null;
        started = SystemClock.elapsedRealtime();
        engineName = EngineConfig.shortName(config.provider);
        transcript = new TranscriptSession(EngineConfig.name(config.provider));
        reviewTranscript = transcript;
        try {
            translator.start(config, key, transcript);
        } catch (RuntimeException e) {
            translator.abort();
            state(RealtimeTranslator.State.ERROR, "Key 格式无效，请到设置中重新保存");
        }
    }

    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 0, new Intent(this, TranslationService.class)
            .setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "同传进行中", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder.setSmallIcon(R.drawable.ic_mark).setContentTitle("祺语通同传进行中")
            .setContentText("息屏后停止收音并保存字幕").setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder(null, "停止同传", stop).build()).build();
    }

    void finish() {
        if (currentState() == RealtimeTranslator.State.FINISHING) stopNow("已立即结束 · 末尾字幕可能不完整");
        else translator.finish();
    }

    private void stopNow(String reason) {
        if (!active()) return;
        translator.abort();
        state(RealtimeTranslator.State.STOPPED, reason);
    }

    void clearCaptions() {
        translator.clearCaptions();
        if (reviewTranscript != null) reviewTranscript.alignment.clear();
        source.clear();
        target.clear();
    }

    boolean savePending() {
        if (pendingSave == null) return true;
        TranscriptSession saved = pendingSave;
        try {
            files.save(saved);
        } catch (java.io.IOException | RuntimeException e) {
            message = "字幕保存失败 · 点击此处重试";
            return false;
        }
        pendingSave = null;
        message = "字幕记录已保存";
        copyingRecord=saved.fileName;
        StationCopies.copySaved(this, files.named(saved.fileName),result ->
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if(!saved.fileName.equals(copyingRecord) || active() || pendingSave!=null
                        || lastState==RealtimeTranslator.State.ERROR) return;
                message="字幕已保存 · "+result;
                if(listener!=null) listener.state(lastState,message);
            }));
        return true;
    }

    @Override public void state(RealtimeTranslator.State state, String detail) {
        if (state == RealtimeTranslator.State.STOPPED || state == RealtimeTranslator.State.ERROR) {
            if (transcript != null && transcript.hasText()) {
                pendingSave = transcript;
                detail += savePending() ? " · 字幕已保存" : " · 字幕保存失败，点击重试";
            }
            transcript = null;
            stopForeground(true);
            stopSelf();
        }
        message = detail;
        lastState = state;
        if (listener != null) listener.state(state, detail);
    }

    @Override public void caption(boolean original, String delta) {
        (original ? source : target).append(delta);
        if (listener != null) listener.caption(original, delta);
    }

    @Override public void snapshot(boolean original, String text) {
        CaptionBuffer buffer = original ? source : target;
        buffer.clear();
        buffer.append(text);
        if (listener != null) listener.snapshot(original, text);
    }

    @Override public void level(int value) {
        if (listener != null) listener.level(value);
    }

    @Override public void onTaskRemoved(Intent rootIntent) { stopNow("已关闭祺语通 · 收音停止"); }

    @Override public void onDestroy() {
        stopNow("同传服务已结束");
        savePending();
        unregisterReceiver(sleep);
        translator.dispose();
        super.onDestroy();
    }
}
