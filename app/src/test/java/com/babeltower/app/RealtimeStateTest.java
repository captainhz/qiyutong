package com.babeltower.app;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import static org.junit.Assert.*;

/** Synthetic event/state tests only: no microphone, WebSocket or paid API is opened. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@LooperMode(LooperMode.Mode.PAUSED)
public class RealtimeStateTest {
    static final class Output implements RealtimeTranslator.Listener {
        String message="",source="",target="";
        public void state(RealtimeTranslator.State state,String message) { this.message=message; }
        public void caption(boolean original,String delta) { if(original) source+=delta; else target+=delta; }
        public void snapshot(boolean original,String text) { if(original) source=text; else target=text; }
        public void level(int level) {}
    }
    static void set(Object object,String name,Object value) throws Exception {
        Field f=object.getClass().getDeclaredField(name); f.setAccessible(true); f.set(object,value);
    }
    static void event(RealtimeTranslator translator,String kind,String text) throws Exception {
        Method m=RealtimeTranslator.class.getDeclaredMethod("handle",TranslationProtocol.Event.class); m.setAccessible(true);
        m.invoke(translator,new TranslationProtocol.Event(kind,text));
    }
    @Test public void canceledDuringDrainCannotClaimCompletedCaptions() throws Exception {
        Output out=new Output(); RealtimeTranslator t=new RealtimeTranslator(out);
        try {
            set(t,"state",RealtimeTranslator.State.FINISHING);
            event(t,"canceled","");
            assertEquals(RealtimeTranslator.State.STOPPED,t.state());
            assertTrue(out.message.contains("取消")); assertTrue(out.message.contains("不完整"));
            assertFalse(out.message.contains("收尾完成"));
        } finally { t.dispose(); }
    }
    @Test public void serverFinishedIsDistinctFromCancellation() throws Exception {
        Output out=new Output(); RealtimeTranslator t=new RealtimeTranslator(out);
        try {
            set(t,"state",RealtimeTranslator.State.FINISHING); event(t,"closed","");
            assertEquals(RealtimeTranslator.State.STOPPED,t.state());
            assertTrue(out.message.contains("收尾完成"));
        } finally { t.dispose(); }
    }
    @Test public void incompleteQwenResponseIsNotMisreportedAsBadConfiguration() throws Exception {
        Output out=new Output(); RealtimeTranslator t=new RealtimeTranslator(out);
        try {
            set(t,"state",RealtimeTranslator.State.LISTENING); event(t,"error","response_incomplete");
            assertEquals(RealtimeTranslator.State.ERROR,t.state());
            assertTrue(out.message.contains("未完整")); assertFalse(out.message.contains("拒绝翻译配置"));
        } finally { t.dispose(); }
    }
    @Test public void retiredSessionMessagesCannotStopCurrentSession() throws Exception {
        Output out=new Output(); RealtimeTranslator t=new RealtimeTranslator(out);
        try {
            set(t,"generation",20L); set(t,"state",RealtimeTranslator.State.FINISHING);
            Method receive=RealtimeTranslator.class.getDeclaredMethod("receive",long.class,String.class,okio.ByteString.class);
            receive.setAccessible(true); receive.invoke(t,19L,"{\"type\":\"session.finished\"}",null);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(RealtimeTranslator.State.FINISHING,t.state()); assertEquals("",out.message);
        } finally { t.dispose(); }
    }
    @Test public void binaryDoubaoSubtitleReachesSnapshotChannel() throws Exception {
        Output out=new Output(); RealtimeTranslator t=new RealtimeTranslator(out);
        try {
            set(t,"generation",20L); set(t,"state",RealtimeTranslator.State.FINISHING);
            set(t,"doubao",new DoubaoProtocol("en")); set(t,"engine",new EngineConfig("doubao","beijing","en"));
            byte[] bytes=com.babeltower.app.doubao.proto.AstService.TranslateResponse.newBuilder()
                .setEvent(com.babeltower.app.doubao.proto.Events.Type.TranslationSubtitleEnd).setText("你好世界").build().toByteArray();
            Method receive=RealtimeTranslator.class.getDeclaredMethod("receive",long.class,String.class,okio.ByteString.class);
            receive.setAccessible(true); receive.invoke(t,20L,null,okio.ByteString.of(bytes));
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("你好世界",out.target); assertEquals("",out.source);
        } finally { t.dispose(); }
    }
}
