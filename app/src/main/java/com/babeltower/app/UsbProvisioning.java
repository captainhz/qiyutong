package com.babeltower.app;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.babeltower.app.pairing.KeyTransfer;
import com.babeltower.app.pairing.PairingChannel;
import java.io.IOException;
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/** A foreground-only pairing dialog owns one listener and at most one authenticated request. */
final class UsbProvisioning implements AutoCloseable {
    interface Listener {
        void review(boolean beijing, boolean doubao);
        void finished(String message, boolean saved);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger decision = new AtomicInteger();
    private final Preferences preferences;
    private final Listener listener;
    private final char[] code;
    private final long deadline = SystemClock.elapsedRealtime() + PairingChannel.LIFETIME_MS;
    private final Runnable expire = () -> finish("配对已过期，请重新打开电脑配置", false);
    private ServerSocket server;
    private Socket client;
    private volatile boolean closed;
    private volatile boolean saved;

    UsbProvisioning(Preferences preferences, Listener listener) {
        this.preferences = preferences;
        this.listener = listener;
        code = String.format(Locale.ROOT, "%08d", new SecureRandom().nextInt(100_000_000)).toCharArray();
    }

    String pairingCode() { return new String(code); }

    void start() {
        main.postDelayed(expire, PairingChannel.LIFETIME_MS);
        new Thread(this::serve, "qiyutong-usb-provisioning").start();
    }

    void approve() { decision.compareAndSet(0, 1); }

    private void serve() {
        try (ServerSocket local = new ServerSocket()) {
            synchronized (this) {
                if (!active()) return;
                server = local;
            }
            local.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}),
                    PairingChannel.PORT), 1);
            for (int attempts = 0; attempts < 3 && active(); attempts++) {
                try (Socket socket = local.accept()) {
                    char[] attemptCode;
                    synchronized (this) {
                        if (!active()) return;
                        client = socket;
                        attemptCode = code.clone();
                    }
                    socket.setSoTimeout(5000);
                    PairingChannel channel;
                    try { channel = PairingChannel.authenticate(socket, attemptCode, false); }
                    catch (Exception e) { continue; }
                    finally { Arrays.fill(attemptCode, '\0'); }
                    try (PairingChannel authenticated = channel) {
                        local.close();
                        receive(socket, authenticated);
                    } catch (Exception e) {
                        finish("电脑连接已中断，请核对保存状态", false);
                    }
                    return;
                } finally {
                    synchronized (this) { client = null; }
                }
            }
            if (active()) finish("配对失败 3 次，请重新获取配对码", false);
        } catch (IOException e) {
            if (active()) finish("无法开启 USB 配对，请重试", false);
        }
    }

    private void receive(Socket socket, PairingChannel channel) throws Exception {
        try (KeyTransfer keys = KeyTransfer.decode(channel.receive())) {
            main.post(() -> {
                if (active()) listener.review(keys.beijing.length != 0, keys.doubao.length != 0);
            });
            socket.setSoTimeout(200);
            while (active() && decision.get() == 0) {
                try {
                    // While awaiting physical approval, a peer may only wait or disconnect.
                    socket.getInputStream().read();
                    throw new IOException();
                } catch (SocketTimeoutException waiting) { /* Check approval and deadline again. */ }
            }
            if (!active()) return;
            channel.send(PairingChannel.APPROVED);
            socket.setSoTimeout(3000);
            if (!channel.received(PairingChannel.COMMIT)) throw new IOException();
            synchronized (this) {
                if (!active()) return;
                try { preferences.importUsbKeys(keys.beijing, keys.doubao); saved = true; }
                catch (Exception e) { /* The status contains no credential or platform exception text. */ }
            }
            try { channel.send(saved ? PairingChannel.SAVED : PairingChannel.SAVE_FAILED); }
            finally { finish(saved ? "凭据已加密保存" : "加密保存失败，原凭据已保留", saved); }
        }
    }

    private boolean active() { return !closed && SystemClock.elapsedRealtime() < deadline; }

    private void finish(String message, boolean success) {
        main.post(() -> {
            if (closed) return;
            close();
            boolean committed = success || saved;
            listener.finished(committed ? "凭据已加密保存" : message, committed);
        });
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(expire);
        Arrays.fill(code, '\0');
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        try { if (client != null) client.close(); } catch (IOException ignored) {}
    }
}
