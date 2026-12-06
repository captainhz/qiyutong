package com.babeltower.app;

import com.babeltower.app.doubao.proto.AstService;
import com.babeltower.app.doubao.proto.Events;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class TranscriptTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void qwenArchivesTextOutsideTheDisplayWindowAndKeepsClearedItems() throws Exception {
        TranscriptSession session = new TranscriptSession("千问 3.8");
        QwenProtocol qwen = new QwenProtocol(session);
        qwen.events(qwenSource("item-0","delta","待修正",false));
        qwen.clearCaptions();
        assertTrue(qwen.events(qwenSource("item-0","transcript","已清屏但仍保存",true)).isEmpty());
        String block = new String(new char[300]).replace('\0','字');
        for (int i=1;i<=70;i++) qwen.events(qwenSource("item-"+i,"transcript",block,true));
        assertTrue(session.original().startsWith("已清屏但仍保存\n"));
        assertTrue(session.original().length() > CaptionBuffer.LIMIT);
        assertFalse(session.original().contains("待修正"));
    }

    @Test public void doubaoCommitsFinalTextAfterClearWithoutDuplicateEnd() {
        TranscriptSession session = new TranscriptSession("豆包");
        DoubaoProtocol doubao = new DoubaoProtocol("en",session);
        doubao.events(doubao(Events.Type.TranslationSubtitleStart,""));
        doubao.events(doubao(Events.Type.TranslationSubtitleResponse,"临时稿"));
        doubao.clearCaptions();
        doubao.events(doubao(Events.Type.TranslationSubtitleEnd,"最终译文"));
        doubao.events(doubao(Events.Type.TranslationSubtitleEnd,"重复消息"));
        doubao.events(doubao(Events.Type.SourceSubtitleResponse,"unfinished tail"));
        assertEquals("最终译文",session.translated());
        assertEquals("unfinished tail",session.original());
    }

    @Test public void writesAndFindsUtf8FilesInBothLanguages() throws Exception {
        TranscriptFiles files = new TranscriptFiles(temporary.newFolder());
        TranscriptSession session = new TranscriptSession("千问 3.8");
        session.update(true,"stream","Meeting at nine.",false,false);
        session.update(false,"stream","An untranslated sentence.\n九点开会。 Please join.\n请准备 API 演示。\n2026",false,false);
        files.save(session);
        assertEquals(1,files.search("MEETING").size());
        assertEquals(1,files.search("九点").size());
        assertTrue(files.search("不存在").isEmpty());
        String exported=files.read(files.search("").get(0));
        assertTrue(exported.contains("【中文译文】\n九点开会。\n请准备 API 演示。\n2026"));
        assertFalse(exported.contains("An untranslated sentence."));
        assertFalse(exported.contains("Please join."));
        assertTrue(exported.contains("【外文原文】\nMeeting at nine."));
        assertNull(files.named("../outside.txt"));
    }

    @Test public void movesAndRenamesExistingRecordsWithoutBreakingSearchOrExportNames() throws Exception {
        java.io.File directory = temporary.newFolder();
        TranscriptFiles files = new TranscriptFiles(directory);
        TranscriptSession session = new TranscriptSession("豆包");
        session.update(true, "stream", "Today's lesson", false, false);
        session.update(false, "stream", "今天的课程", false, false);
        files.save(session);
        java.io.File record = files.named(session.fileName);
        TranscriptCatalog catalog = new TranscriptCatalog(directory);
        assertEquals(TranscriptCatalog.UNFILED, catalog.read().folder(record));
        String originalName = files.exports().baseName(record, java.util.Collections.emptySet());
        String folder = catalog.createFolder("英语课", record);
        catalog.rename(record, "第一课");
        catalog.renameFolder(folder, "英语课堂");
        assertThrows(IllegalArgumentException.class, () -> catalog.removeFolder(folder, files));
        TranscriptCatalog.Snapshot reopened = new TranscriptCatalog(directory).read();
        assertEquals("第一课", reopened.title(record));
        assertEquals(folder, reopened.folder(record));
        assertEquals("英语课堂", reopened.folderName(folder));
        assertEquals(record, files.search("今天的课程").get(0));
        assertEquals(originalName, files.exports().baseName(record, java.util.Collections.emptySet()));
        catalog.move(record, TranscriptCatalog.UNFILED);
        catalog.removeFolder(folder, files);
        assertFalse(catalog.read().hasFolder(folder));
        assertTrue(record.isFile());
        java.io.File export = files.exports().text(files, record);
        files.delete(record);
        assertTrue(files.exports().deleteCached(record));
        catalog.forget(record);
        assertFalse(export.exists());
        assertTrue(files.search("").isEmpty());
        assertEquals("", catalog.read().title(record));
        assertThrows(java.io.FileNotFoundException.class, () -> files.exports().text(files, record));
    }

    private static String qwenSource(String id,String field,String text,boolean done) throws Exception {
        return new JSONObject().put("type","conversation.item.input_audio_transcription."
                +(done?"completed":"delta")).put("item_id",id).put(field,text).toString();
    }

    private static byte[] doubao(Events.Type type,String text) {
        return AstService.TranslateResponse.newBuilder().setEvent(type).setText(text).build().toByteArray();
    }
}
