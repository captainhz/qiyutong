package com.babeltower.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class ListeningHealthTest {
    @Test public void distinguishesNoFramesFromSilenceAndUntranslatedSound() {
        ListeningHealth h=new ListeningHealth(); h.start(0);
        assertEquals("正常",h.message(5000,"正常"));
        assertTrue(h.message(6000,"正常").contains("未收到麦克风数据"));
        h.audio(9000,0);
        assertTrue(h.message(9000,"正常").contains("收音很弱或无声"));
        h.audio(16000,35);
        assertTrue(h.message(16000,"正常").contains("已收到声音，尚无字幕"));
        h.event(16000,"targetSnapshot","翻译成功");
        assertEquals("正常",h.message(16000,"正常"));
    }
    @Test public void filteredSpeechAndServerSilenceAreVisibleButExpire() {
        ListeningHealth h=new ListeningHealth(); h.start(0); h.audio(10000,40);
        h.event(10000,"diagnostic","filtered");
        assertTrue(h.message(10000,"正常").contains("已跳过"));
        h.event(11000,"diagnostic","muted");
        assertTrue(h.message(11000,"正常").contains("暂未检测到语音"));
        h.audio(21000,40);
        assertTrue(h.message(21000,"正常").contains("尚无字幕"));
    }
    @Test public void continuousEnglishWithoutTranslationDoesNotKeepResettingWait() {
        ListeningHealth h=new ListeningHealth(); h.start(0);
        h.event(1000,"sourceSnapshot","First sentence.");
        h.event(16000,"sourceSnapshot","First sentence. Second sentence.");
        h.audio(16000,40);
        assertTrue(h.message(16000,"正常").contains("等待中文译文"));
        h.event(17000,"targetSnapshot","译文"); h.audio(17000,40);
        assertEquals("正常",h.message(17000,"正常"));
    }
    @Test public void newSessionCannotInheritOldWarnings() {
        ListeningHealth h=new ListeningHealth(); h.start(0);
        h.event(10000,"diagnostic","timing"); h.audio(10000,40);
        assertTrue(h.message(10000,"正常").contains("时间信息"));
        h.start(11000);
        assertEquals("正常",h.message(11000,"正常"));
    }
}
