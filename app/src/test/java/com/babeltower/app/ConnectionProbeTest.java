package com.babeltower.app;

import android.os.Looper;
import com.babeltower.app.doubao.proto.AstService;
import com.babeltower.app.doubao.proto.Events;
import com.babeltower.app.doubao.proto.Rpcmeta;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

/** Entirely offline: fake sockets only, no audio, no real credentials or paid calls. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@LooperMode(LooperMode.Mode.PAUSED)
public class ConnectionProbeTest {
    private static final String SECRET = "test-only-secret-never-display";
    private FakeFactory factory;
    private ConnectionProbe probe;
    private Output output;

    @Before public void setUp() {
        factory = new FakeFactory();
        probe = new ConnectionProbe(factory);
        output = new Output();
    }
    @After public void tearDown() { probe.dispose(); idle(); }

    private static void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    private static void advance(long millis) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS);
    }
    private FakeSocket start(String provider) {
        probe.start(new EngineConfig(provider, "beijing", "en"), SECRET, output);
        assertTrue(probe.active());
        return factory.sockets.get(factory.sockets.size() - 1);
    }
    private static byte[] packet(Events.Type event) {
        return AstService.TranslateResponse.newBuilder().setEvent(event).build().toByteArray();
    }
    private void assertFailure(String category) {
        assertFalse(probe.active());
        assertEquals(1, output.results.size());
        assertFalse(output.results.get(0));
        assertTrue(output.message.contains(category));
        assertSafe(output.message);
    }
    private static void assertSafe(String text) {
        assertFalse(text.contains(SECRET));
        assertFalse(text.contains("https://"));
        assertFalse(text.contains("wss://"));
        assertFalse(text.contains("server-raw-detail"));
    }
    private void assertSuccess() {
        assertFalse(probe.active());
        assertEquals(1, output.results.size());
        assertTrue(output.results.get(0));
        assertTrue(output.message.contains("服务端已就绪"));
        assertTrue(output.message.contains("未测试音频通路或翻译质量"));
        assertSafe(output.message);
    }

    @Test public void openaiWaitsForCreatedThenUpdatedAndClosesWithoutAudio() throws Exception {
        FakeSocket ws = start("openai");
        assertEquals("Bearer " + SECRET, ws.request().header("Authorization"));
        assertEquals(TranslationProtocol.OPENAI_MODEL, ws.request().url().queryParameter("model"));
        ws.open(); idle();
        assertTrue(probe.active()); assertTrue(ws.texts.isEmpty()); assertTrue(output.results.isEmpty());
        ws.text("{\"type\":\"session.created\"}"); idle();
        assertTrue(probe.active()); assertTrue(output.results.isEmpty());
        assertEquals(new TranslationProtocol("openai").setup(), ws.texts.get(0));
        ws.text("{\"type\":\"session.updated\"}"); idle();
        assertSuccess();
        assertEquals(2, ws.texts.size());
        assertEquals("session.close", new JSONObject(ws.texts.get(1)).getString("type"));
        assertTrue(ws.binaries.isEmpty()); assertEquals(1, ws.closeCalls); assertEquals(0, ws.cancelCalls);
    }

    @Test public void qwenWaitsForCreatedAndUsesTextOnlySetupAndFinish() throws Exception {
        FakeSocket ws = start("qwen"); ws.open(); idle();
        assertTrue(ws.texts.isEmpty());
        assertEquals(QwenProtocol.MODEL, ws.request().url().queryParameter("model"));
        ws.text("{\"type\":\"session.created\"}"); idle();
        assertTrue(output.results.isEmpty());
        assertEquals(new QwenProtocol().setup(), ws.texts.get(0));
        assertEquals("text", new JSONObject(ws.texts.get(0)).getJSONObject("session")
                .getJSONArray("output_modalities").getString(0));
        ws.text("{\"type\":\"session.updated\"}"); idle();
        assertSuccess(); assertEquals(2, ws.texts.size());
        assertEquals(new QwenProtocol().finish(), ws.texts.get(1));
        assertTrue(ws.binaries.isEmpty()); assertEquals(1, ws.closeCalls);
    }

    @Test public void geminiSetsUpOnOpenAndRequiresSetupComplete() throws Exception {
        FakeSocket ws = start("gemini");
        assertEquals(SECRET, ws.request().url().queryParameter("key"));
        ws.open(); idle();
        assertEquals(new TranslationProtocol("gemini").setup(), ws.texts.get(0));
        assertTrue(probe.active()); assertTrue(output.results.isEmpty());
        ws.text("{\"serverContent\":{\"turnComplete\":true}}"); idle();
        assertTrue(output.results.isEmpty());
        ws.text("{\"setupComplete\":{}}"); idle();
        assertSuccess(); assertEquals(2, ws.texts.size());
        assertEquals(new TranslationProtocol("gemini").finish(), ws.texts.get(1));
        assertFalse(new JSONObject(ws.texts.get(1)).getJSONObject("realtimeInput").has("audio"));
        assertTrue(ws.binaries.isEmpty()); assertEquals(1, ws.closeCalls);
    }

    @Test public void doubaoBinarySessionStartAndFinishKeepIdentityWithoutAudio() throws Exception {
        FakeSocket ws = start("doubao"); ws.open(); idle();
        assertEquals(SECRET, ws.request().header("X-Api-Key"));
        assertEquals(DoubaoProtocol.RESOURCE_ID, ws.request().header("X-Api-Resource-Id"));
        assertEquals(1, ws.binaries.size()); assertTrue(output.results.isEmpty());
        AstService.TranslateRequest setup = AstService.TranslateRequest.parseFrom(ws.binaries.get(0).toByteArray());
        assertEquals(Events.Type.StartSession, setup.getEvent());
        assertEquals("s2t", setup.getRequest().getMode());
        assertEquals("en", setup.getRequest().getSourceLanguage());
        assertEquals("zh", setup.getRequest().getTargetLanguage());
        assertTrue(setup.getSourceAudio().getBinaryData().isEmpty());
        assertTrue(setup.getSourceAudio().getData().isEmpty());
        ws.binary(packet(Events.Type.SessionStarted)); idle();
        assertSuccess(); assertEquals(2, ws.binaries.size()); assertTrue(ws.texts.isEmpty());
        AstService.TranslateRequest finish = AstService.TranslateRequest.parseFrom(ws.binaries.get(1).toByteArray());
        assertEquals(Events.Type.FinishSession, finish.getEvent()); assertFalse(finish.hasSourceAudio());
        assertEquals(setup.getRequestMeta().getSessionID(), finish.getRequestMeta().getSessionID());
        assertEquals(1, ws.closeCalls);
    }

    @Test public void duplicateCreatedDoesNotSendSetupTwice() {
        FakeSocket ws = start("qwen"); ws.open();
        ws.text("{\"type\":\"session.created\"}"); ws.text("{\"type\":\"session.created\"}"); idle();
        assertEquals(1, ws.texts.size()); assertTrue(output.results.isEmpty());
    }

    @Test public void updatedBeforeCreatedCannotClaimConfigurationAccepted() {
        FakeSocket ws = start("openai"); ws.open(); ws.text("{\"type\":\"session.updated\"}"); idle();
        assertFailure("协议"); assertTrue(ws.texts.isEmpty()); assertEquals(1, ws.cancelCalls);
    }

    @Test public void createdBeforeTransportOpenIsRejected() {
        FakeSocket ws = start("qwen"); ws.text("{\"type\":\"session.created\"}"); idle();
        assertFailure("协议"); assertTrue(ws.texts.isEmpty());
    }

    @Test public void geminiBinaryJsonControlFramesAreSupported() {
        FakeSocket ws = start("gemini"); ws.open();
        ws.binary(ByteString.encodeUtf8("{\"setupComplete\":{}}").toByteArray()); idle(); assertSuccess();
    }

    @Test public void geminiNullSetupCompleteIsNotReady() {
        FakeSocket ws = start("gemini"); ws.open(); ws.text("{\"setupComplete\":null}"); idle();
        assertFailure("协议");
    }

    @Test public void serverErrorIsSanitizedAndNeverReturnsItsDetails() {
        FakeSocket ws = start("openai"); ws.open();
        ws.text("{\"type\":\"error\",\"error\":{\"code\":\"invalid_api_key\",\"message\":\""
                + SECRET + " https://server-raw-detail\"}}"); idle();
        assertFailure("认证"); assertEquals(1, ws.cancelCalls);
    }

    @Test public void unknownErrorCodeCannotEscapeIntoMessage() {
        FakeSocket ws = start("qwen"); ws.open();
        ws.text("{\"type\":\"error\",\"error\":{\"code\":\"" + SECRET
                + " https://server-raw-detail\"}}"); idle(); assertFailure("拒绝会话配置");
    }

    @Test public void geminiPermissionErrorIsSafelyClassified() {
        FakeSocket ws = start("gemini"); ws.open();
        ws.text("{\"error\":{\"status\":\"PERMISSION_DENIED\",\"message\":\"server-raw-detail\"}}"); idle();
        assertFailure("访问被拒绝");
    }

    @Test public void doubaoBinaryErrorOverridesReadyEvent() {
        FakeSocket ws = start("doubao"); ws.open();
        ws.binary(AstService.TranslateResponse.newBuilder().setEvent(Events.Type.SessionStarted)
                .setResponseMeta(Rpcmeta.ResponseMeta.newBuilder().setStatusCode(45000001)).build().toByteArray());
        idle(); assertFailure("会话参数"); assertEquals(1, ws.binaries.size());
    }

    @Test public void doubaoSessionFailedEvenWithZeroCodeIsFailure() {
        FakeSocket ws = start("doubao"); ws.open(); ws.binary(packet(Events.Type.SessionFailed)); idle();
        assertFailure("拒绝会话配置");
    }

    @Test public void doubaoTextFrameCannotMasqueradeAsReady() {
        FakeSocket ws = start("doubao"); ws.open(); ws.text("{\"type\":\"session.updated\"}"); idle();
        assertFailure("协议");
    }

    @Test public void malformedJsonAndProtobufAreRejected() {
        FakeSocket json = start("openai"); json.open(); json.text("not json"); idle(); assertFailure("协议");
        output = new Output();
        FakeSocket binary = start("doubao"); binary.open(); binary.binary(new byte[] {(byte) 0xff}); idle();
        assertFailure("协议");
    }

    @Test public void oversizedTextIsRejectedBeforeParsing() {
        FakeSocket ws = start("gemini"); ws.open();
        ws.text(new String(new char[ConnectionProbe.MAX_MESSAGE_SIZE + 1])); idle();
        assertFailure("消息过大"); assertEquals(1, ws.cancelCalls);
    }

    @Test public void oversizedBinaryIsRejectedBeforeProtobufDecoding() {
        FakeSocket ws = start("doubao"); ws.open();
        ws.binary(new byte[ConnectionProbe.MAX_MESSAGE_SIZE + 1]); idle();
        assertFailure("消息过大"); assertEquals(1, ws.cancelCalls);
    }

    @Test public void deeplyNestedSmallJsonIsRejectedBeforeRecursiveParsing() {
        FakeSocket ws = start("gemini"); ws.open();
        StringBuilder text = new StringBuilder("{\"nested\":");
        for (int i = 0; i < 1000; i++) text.append('[');
        text.append('0');
        for (int i = 0; i < 1000; i++) text.append(']');
        ws.text(text.append('}').toString()); idle(); assertFailure("协议");
    }

    @Test public void finishSendExceptionStillReleasesReadyDoubaoSession() {
        FakeSocket ws = start("doubao"); ws.open(); idle(); ws.throwSend = true;
        ws.binary(packet(Events.Type.SessionStarted)); idle();
        assertSuccess(); assertTrue(output.message.contains("强制释放")); assertEquals(1, ws.cancelCalls);
    }

    @Test public void timeoutIsBoundedAndCanceledSocketCannotSucceedLater() {
        FakeSocket ws = start("openai"); ws.open(); ws.text("{\"type\":\"session.created\"}"); idle();
        advance(ConnectionProbe.TIMEOUT_MILLIS - 1); assertTrue(output.results.isEmpty()); assertTrue(probe.active());
        advance(1); assertFailure("超时"); assertEquals(1, ws.cancelCalls);
        ws.text("{\"type\":\"session.updated\"}"); idle(); assertEquals(1, output.results.size());
    }

    @Test public void cancelIsSilentAndDropsQueuedReadyAndTimeout() {
        FakeSocket ws = start("gemini"); ws.open(); idle(); ws.text("{\"setupComplete\":{}}");
        probe.cancel(); idle(); advance(ConnectionProbe.TIMEOUT_MILLIS);
        assertFalse(probe.active()); assertTrue(output.results.isEmpty()); assertEquals(1, ws.cancelCalls);
    }

    @Test public void replacingProviderDropsAllOldCallbacks() {
        FakeSocket old = start("qwen"); old.open(); idle();
        Output oldOutput = output; output = new Output();
        FakeSocket fresh = start("gemini");
        old.text("{\"type\":\"session.created\"}"); old.text("{\"type\":\"session.updated\"}");
        old.failure(401); old.listener.onClosed(old, 1000, SECRET); old.open();
        fresh.open(); idle();
        assertTrue(probe.active()); assertTrue(oldOutput.results.isEmpty()); assertTrue(output.results.isEmpty());
        fresh.text("{\"setupComplete\":{}}"); idle(); assertSuccess();
    }

    @Test public void onClosingBeforeReadyIsFailureWithoutServerReason() {
        FakeSocket ws = start("openai"); ws.open();
        ws.listener.onClosing(ws, 1008, SECRET + " https://server-raw-detail"); idle();
        assertFailure("就绪前"); assertEquals(1, ws.cancelCalls);
    }

    @Test public void onClosedWithoutOnClosingStillFailsBeforeReady() {
        FakeSocket ws = start("qwen"); ws.open(); ws.listener.onClosed(ws, 1000, SECRET); idle();
        assertFailure("就绪前");
    }

    @Test public void protocolCloseBeforeReadyFailsForEveryProvider() {
        String[] providers = {"openai", "qwen", "gemini", "doubao"};
        String[] frames = {"{\"type\":\"session.closed\"}", "{\"type\":\"session.finished\"}", "{\"goAway\":{}}"};
        for (int i = 0; i < providers.length; i++) {
            output = new Output(); FakeSocket ws = start(providers[i]); ws.open();
            if (i == 3) ws.binary(packet(Events.Type.SessionCanceled)); else ws.text(frames[i]);
            idle(); assertFailure("就绪前");
        }
    }

    @Test public void httpFailuresAreClassifiedWithoutThrowablesOrResponseBody() {
        int[] statuses = {401, 403, 404, 429, 503, 0};
        String[] categories = {"认证", "访问被拒绝", "模型或接口", "额度", "暂时不可用", "网络"};
        for (int i = 0; i < statuses.length; i++) {
            output = new Output(); FakeSocket ws = start("gemini"); ws.failure(statuses[i]); idle();
            assertFailure(categories[i]); assertEquals(1, ws.cancelCalls);
        }
    }

    @Test public void setupSendFalseAndThrownExceptionFailSafely() {
        FakeSocket ws = start("gemini"); ws.sendAllowed = false; ws.open(); idle(); assertFailure("发送失败");
        output = new Output(); ws = start("doubao"); ws.throwSend = true; ws.open(); idle(); assertFailure("发送失败");
    }

    @Test public void finishSendFailurePreservesReadyProofButForcesRelease() {
        FakeSocket ws = start("gemini"); ws.open(); idle(); ws.sendAllowed = false;
        ws.text("{\"setupComplete\":{}}"); idle();
        assertSuccess(); assertTrue(output.message.contains("强制释放")); assertEquals(1, ws.cancelCalls);
        assertEquals(0, ws.closeCalls);
    }

    @Test public void closeFalseAndExceptionForceReleaseWithoutDuplicateResult() {
        FakeSocket ws = start("gemini"); ws.open(); idle(); ws.closeAllowed = false;
        ws.text("{\"setupComplete\":{}}"); idle(); assertSuccess(); assertEquals(1, ws.cancelCalls);
        output = new Output(); ws = start("gemini"); ws.open(); idle(); ws.throwClose = true;
        ws.text("{\"setupComplete\":{}}"); idle(); assertSuccess(); assertEquals(1, ws.cancelCalls);
    }

    @Test public void successfulCloseHasShortForceCancelDeadline() {
        FakeSocket ws = start("gemini"); ws.open(); ws.text("{\"setupComplete\":{}}"); idle(); assertSuccess();
        advance(ConnectionProbe.CLOSE_TIMEOUT_MILLIS - 1); assertEquals(0, ws.cancelCalls);
        advance(1); assertEquals(1, ws.cancelCalls);
        advance(ConnectionProbe.TIMEOUT_MILLIS); assertEquals(1, output.results.size());
    }

    @Test public void onClosedRemovesForceCancelDeadline() {
        FakeSocket ws = start("gemini"); ws.open(); ws.text("{\"setupComplete\":{}}"); idle();
        ws.listener.onClosed(ws, 1000, SECRET); idle(); advance(ConnectionProbe.TIMEOUT_MILLIS);
        assertSuccess(); assertEquals(0, ws.cancelCalls);
    }

    @Test public void failureDuringCleanupReleasesWithoutChangingSuccess() {
        FakeSocket ws = start("gemini"); ws.open(); ws.text("{\"setupComplete\":{}}"); idle();
        ws.failure(503); idle(); advance(ConnectionProbe.CLOSE_TIMEOUT_MILLIS);
        assertSuccess(); assertEquals(1, ws.cancelCalls);
    }

    @Test public void cancelAlsoReleasesSocketWaitingForClose() {
        FakeSocket ws = start("gemini"); ws.open(); ws.text("{\"setupComplete\":{}}"); idle();
        probe.cancel(); advance(ConnectionProbe.TIMEOUT_MILLIS);
        assertSuccess(); assertEquals(1, ws.cancelCalls);
    }

    @Test public void duplicateReadyCannotCreateDuplicateResultsOrFinishFrames() {
        FakeSocket ws = start("gemini"); ws.open();
        ws.text("{\"setupComplete\":{}}"); ws.text("{\"setupComplete\":{}}"); idle();
        assertSuccess(); assertEquals(2, ws.texts.size()); assertEquals(1, ws.closeCalls);
    }

    @Test public void workerCallbacksAreDeliveredOnlyOnMainLooper() throws Exception {
        FakeSocket ws = start("gemini");
        Thread worker = new Thread(() -> { ws.open(); ws.text("{\"setupComplete\":{}}"); });
        worker.start(); worker.join();
        assertTrue(output.results.isEmpty()); idle(); assertSuccess(); assertTrue(output.mainThread);
    }

    @Test public void invalidCredentialReportsSafelyWithoutOpeningSocket() {
        probe.start(new EngineConfig("qwen", "beijing", "en"), "sk-sp-" + SECRET, output);
        idle(); assertFailure("凭据格式"); assertTrue(factory.sockets.isEmpty());
    }

    @Test public void canceledValidationResultCannotAffectReplacement() {
        probe.start(new EngineConfig("openai", "beijing", "en"), "bad\n" + SECRET, output);
        Output old = output; output = new Output(); FakeSocket fresh = start("gemini");
        fresh.open(); fresh.text("{\"setupComplete\":{}}"); idle();
        assertTrue(old.results.isEmpty()); assertSuccess();
    }

    @Test public void factoryExceptionIsSanitizedAndRemovesTimeout() {
        factory.throwCreate = true;
        probe.start(new EngineConfig("gemini", "beijing", "en"), SECRET, output);
        idle(); assertFailure("网络"); advance(ConnectionProbe.TIMEOUT_MILLIS);
        assertEquals(1, output.results.size());
    }

    @Test public void disposeCancelsPendingAttemptAndRejectsReuseWithoutNetwork() {
        FakeSocket ws = start("openai"); probe.dispose(); probe.dispose();
        ws.open(); ws.text("{\"type\":\"session.updated\"}"); idle();
        assertFalse(probe.active()); assertTrue(output.results.isEmpty());
        probe.start(new EngineConfig("openai", "beijing", "en"), SECRET, output); idle();
        assertFailure("已释放"); assertEquals(1, factory.sockets.size());
    }

    private static final class Output implements ConnectionProbe.Listener {
        final List<Boolean> results = new ArrayList<>();
        String message = "";
        boolean mainThread;
        @Override public void result(boolean success, String message) {
            results.add(success); this.message = message;
            mainThread = Looper.myLooper() == Looper.getMainLooper();
        }
    }

    private static final class FakeFactory implements WebSocket.Factory {
        final List<FakeSocket> sockets = new ArrayList<>();
        boolean throwCreate;
        @Override public WebSocket newWebSocket(Request request, WebSocketListener listener) {
            if (throwCreate) throw new IllegalStateException(SECRET + " https://server-raw-detail");
            FakeSocket socket = new FakeSocket(request, listener); sockets.add(socket); return socket;
        }
    }

    private static final class FakeSocket implements WebSocket {
        final Request request;
        final WebSocketListener listener;
        final List<String> texts = new ArrayList<>();
        final List<ByteString> binaries = new ArrayList<>();
        boolean sendAllowed = true, closeAllowed = true, throwSend, throwClose;
        int closeCalls, cancelCalls;
        FakeSocket(Request request, WebSocketListener listener) { this.request = request; this.listener = listener; }
        Response response(int status) {
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                    .message("server-raw-detail " + SECRET).build();
        }
        void open() { listener.onOpen(this, response(101)); }
        void text(String text) { listener.onMessage(this, text); }
        void binary(byte[] bytes) { listener.onMessage(this, ByteString.of(bytes)); }
        void failure(int status) {
            listener.onFailure(this, new IOException(SECRET + " https://server-raw-detail"), status == 0 ? null : response(status));
        }
        @Override public Request request() { return request; }
        @Override public long queueSize() { return 0; }
        @Override public boolean send(String text) {
            if (throwSend) throw new IllegalStateException(SECRET);
            if (sendAllowed) texts.add(text); return sendAllowed;
        }
        @Override public boolean send(ByteString bytes) {
            if (throwSend) throw new IllegalStateException(SECRET);
            if (sendAllowed) binaries.add(bytes); return sendAllowed;
        }
        @Override public boolean close(int code, String reason) {
            closeCalls++; assertEquals(1000, code); assertSafe(reason);
            if (throwClose) throw new IllegalStateException(SECRET);
            return closeAllowed;
        }
        @Override public void cancel() { cancelCalls++; }
    }
}
