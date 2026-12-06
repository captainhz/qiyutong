package com.babeltower.app;

import org.json.JSONObject;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class QwenProtocolTest {
    private final QwenProtocol protocol = new QwenProtocol();

    private String message(String type, String item, String field, String text, String eventId) throws Exception {
        JSONObject o = new JSONObject().put("type", type).put("item_id", item)
                .put("response_id", "r1").put("content_index", 0).put("output_index", 0)
                .put(field, text);
        if (eventId != null) o.put("event_id", eventId);
        return o.toString();
    }
    private String emit(String type, String item, String field, String text) throws Exception {
        List<TranslationProtocol.Event> events = protocol.events(message(type, item, field, text, null));
        assertEquals(1, events.size());
        return events.get(0).text;
    }

    private String translationLink(String original, String translation) throws Exception {
        return new JSONObject().put("type", "conversation.item.created").put("previous_item_id", original)
            .put("item", new JSONObject().put("id", translation).put("role", "assistant")).toString();
    }

    private JSONObject finalSource(String item, String text) throws Exception {
        return new JSONObject(message("conversation.item.input_audio_transcription.completed",
            item, "transcript", text, null));
    }

    @Test public void classroomKeepsOnlyTheEnglishTurnAndItsLinkedTranslation() throws Exception {
        TranscriptSession record = new TranscriptSession("千问");
        QwenProtocol classroom = new QwenProtocol(record, true);
        assertTrue(classroom.events(message("conversation.item.input_audio_transcription.delta",
            "zh", "delta", "OK", null)).isEmpty());
        assertTrue(classroom.events(translationLink("zh", "zh-out")).isEmpty());
        assertTrue(classroom.events(message("response.text.delta", "zh-out", "delta", "好的", null)).isEmpty());
        assertTrue(classroom.events(message("response.text.delta", "en-out", "delta", "请翻开", null)).isEmpty());
        assertTrue(classroom.events(message("response.text.delta", "en-out", "delta", "课本", null)).isEmpty());
        assertTrue(classroom.events(finalSource("zh", "OK，翻开课本。").toString()).isEmpty());
        assertFalse(record.hasText());

        List<TranslationProtocol.Event> english = classroom.events(finalSource("en", "Open your books.").toString());
        assertEquals(1, english.size());
        assertEquals("Open your books.", english.get(0).text);
        assertEquals("请翻开课本", classroom.events(translationLink("en", "en-out")).get(0).text);
        assertEquals("请翻开课本。", classroom.events(message("response.text.done",
            "en-out", "text", "请翻开课本。", null)).get(0).text);
        assertTrue(classroom.events(message("response.text.done", "zh-out", "text", "好的。", null)).isEmpty());
        assertEquals("Open your books.", record.original());
        assertEquals("请翻开课本。", record.translated());
        assertEquals(0, record.alignment.counterpart(true, record.original(), record.translated(), 0));
        assertEquals(0, record.alignment.counterpart(false, record.translated(), record.original(), 0));
    }

    @Test public void classroomUsesLanguageAndNeverPublishesAnUnlinkedResponse() throws Exception {
        TranscriptSession record = new TranscriptSession("千问");
        QwenProtocol classroom = new QwenProtocol(record, true);
        assertTrue(classroom.events(finalSource("zh", "Ni hao.").put("language", "zh-CN").toString()).isEmpty());
        assertTrue(classroom.events(finalSource("en", "下一页。").put("language", "en").toString()).isEmpty());
        assertTrue(classroom.events(translationLink("zh", "zh-out")).isEmpty());
        String response = "{\"type\":\"response.done\",\"response\":{\"id\":\"r1\",\"status\":\"completed\",\"output\":[{\"id\":\"zh-out\",\"content\":[{\"type\":\"text\",\"text\":\"你好\"}]},{\"id\":\"unlinked\",\"content\":[{\"type\":\"text\",\"text\":\"没有关联\"}]}]}}";
        assertTrue(classroom.events(response).isEmpty());
        assertFalse(record.hasText());
    }

    @Test public void setupUsesActual38TextOnlyNestedAudioAndAutoSource() throws Exception {
        assertEquals("qwen3.8-livetranslate-flash-realtime", QwenProtocol.MODEL);
        JSONObject setup = new JSONObject(protocol.setup());
        assertEquals("session.update", setup.getString("type"));
        JSONObject s = setup.getJSONObject("session");
        assertEquals("[\"text\"]", s.getJSONArray("output_modalities").toString());
        assertEquals("zh", s.getJSONObject("translation").getString("language"));
        JSONObject input = s.getJSONObject("audio").getJSONObject("input");
        assertEquals("pcm", input.getJSONObject("format").getString("type"));
        assertEquals(16000, input.getJSONObject("format").getInt("sample_rate"));
        assertEquals("speaker_detection", input.getJSONObject("turn_detection").getString("type"));
        assertEquals(0.5, input.getJSONObject("turn_detection").getDouble("threshold"), 0.0);
        for (String legacy : new String[]{"modalities", "sample_rate", "turn_detection", "input_audio_format", "input_audio_transcription"})
            assertFalse(s.has(legacy));
    }

    @Test public void wireUsesAppendAndFinishNotOmniResponseCreate() throws Exception {
        JSONObject audio = new JSONObject(protocol.audio("AAABAA=="));
        assertEquals("input_audio_buffer.append", audio.getString("type"));
        assertEquals("AAABAA==", audio.getString("audio"));
        assertEquals("session.finish", new JSONObject(protocol.finish()).getString("type"));
        assertEquals("created", protocol.events("{\"type\":\"session.created\"}").get(0).kind);
        assertEquals("ready", protocol.events("{\"type\":\"session.updated\"}").get(0).kind);
        assertEquals("closed", protocol.events("{\"type\":\"session.finished\"}").get(0).kind);
    }

    @Test public void sourceDeltaAccumulatesThenFinalReplaces() throws Exception {
        assertEquals("Hel", emit("conversation.item.input_audio_transcription.delta", "s1", "delta", "Hel"));
        assertEquals("Hello", emit("conversation.item.input_audio_transcription.delta", "s1", "delta", "lo"));
        assertEquals("Hello!", emit("conversation.item.input_audio_transcription.completed", "s1", "transcript", "Hello!"));
        assertTrue(protocol.events(message("conversation.item.input_audio_transcription.completed", "s1", "transcript", "Hello!", null)).isEmpty());
        assertTrue(protocol.events(message("conversation.item.input_audio_transcription.delta", "s1", "delta", "lo", null)).isEmpty());
    }

    @Test public void translationFinalDoesNotDuplicateAndResponseFallbackReplaces() throws Exception {
        assertEquals("你", emit("response.text.delta", "t1", "delta", "你"));
        assertEquals("你好", emit("response.text.delta", "t1", "delta", "好"));
        assertTrue(protocol.events(message("response.text.done", "t1", "text", "你好", null)).isEmpty());
        String done = "{\"type\":\"response.done\",\"response\":{\"id\":\"r1\",\"status\":\"completed\",\"output\":[{\"id\":\"t1\",\"content\":[{\"type\":\"text\",\"text\":\"你好！\"}]}]}}";
        assertEquals("你好！", protocol.events(done).get(0).text);
        assertTrue(protocol.events(done).isEmpty());
    }

    @Test public void independentStreamsAndLateDoneKeepNewSentence() throws Exception {
        emit("response.text.delta", "t1", "delta", "一");
        emit("response.text.delta", "t2", "delta", "二");
        List<TranslationProtocol.Event> source = protocol.events(message("conversation.item.input_audio_transcription.delta", "s1", "delta", "one", null));
        assertEquals("sourceSnapshot", source.get(0).kind);
        assertEquals("one", source.get(0).text);
        List<TranslationProtocol.Event> target = protocol.events(message("response.text.done", "t1", "text", "第一。", null));
        assertEquals("targetSnapshot", target.get(0).kind);
        assertEquals("第一。\n二", target.get(0).text);
    }

    @Test public void contentAndResponseIdsSeparateBuckets() throws Exception {
        String first = message("response.text.delta", "t1", "delta", "A", null);
        assertEquals("A", protocol.events(first).get(0).text);
        JSONObject second = new JSONObject(first).put("content_index", 1).put("delta", "B");
        assertEquals("A\nB", protocol.events(second.toString()).get(0).text);
        second.put("response_id", "r2").put("delta", "C");
        assertEquals("A\nB\nC", protocol.events(second.toString()).get(0).text);
    }

    @Test public void duplicateEventIdIsIgnoredAndCacheIsBounded() throws Exception {
        String first = message("response.text.delta", "t1", "delta", "A", "e1");
        protocol.events(first);
        assertTrue(protocol.events(first).isEmpty());
        for (int i = 0; i < 600; i++) protocol.events("{\"type\":\"future\",\"event_id\":\"later" + i + "\"}");
        assertEquals("AA", protocol.events(first).get(0).text);
    }

    @Test public void completionErrorsAreNotClosedOrSuccessAndNeverLeakServerMessage() throws Exception {
        for (String status : new String[]{"failed", "incomplete", "cancelled"}) {
            List<TranslationProtocol.Event> events = protocol.events("{\"type\":\"response.done\",\"response\":{\"status\":\"" + status + "\",\"status_details\":{\"message\":\"sk-secret\"}}}");
            assertEquals(1, events.size()); assertEquals("error", events.get(0).kind);
            assertEquals("response_" + status, events.get(0).text);
            assertFalse(events.get(0).text.contains("sk-secret"));
        }
        List<TranslationProtocol.Event> events = protocol.events("{\"type\":\"error\",\"error\":{\"message\":\"sk-secret\",\"code\":\"st-secret\"}}");
        assertEquals("error", events.get(0).kind);
        assertEquals("qwen_error", events.get(0).text);
        assertFalse(events.get(0).text.contains("secret"));
        assertEquals("asr_failed", protocol.events("{\"type\":\"conversation.item.input_audio_transcription.failed\",\"error\":{\"message\":\"sk-secret\"}}").get(0).text);
        assertEquals("response_failed", protocol.events("{\"type\":\"response.done\",\"response\":{\"status\":\"sk-secret\"}}").get(0).text);
        assertTrue(protocol.events("{\"type\":\"response.done\",\"response\":{\"status\":\"completed\"}}").isEmpty());
    }

    @Test public void snapshotsAndItemHistoryAreBounded() throws Exception {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 20000; i++) longText.append('x');
        assertEquals(8000, emit("response.text.delta", "large", "delta", longText.toString()).length());
        String last = "";
        for (int i = 0; i < 100; i++) last = emit("response.text.delta", "t" + i, "delta", "sentence" + i);
        assertTrue(last.length() <= 8000);
        assertFalse(last.contains("sentence0\n"));
        assertTrue(last.endsWith("sentence99"));
    }

    @Test public void clearRemovesBothCaptionHistories() throws Exception {
        emit("response.text.delta", "t1", "delta", "old");
        emit("conversation.item.input_audio_transcription.delta", "s1", "delta", "old");
        protocol.clearCaptions();
        assertEquals("new", emit("response.text.delta", "t2", "delta", "new"));
        assertEquals("new source", emit("conversation.item.input_audio_transcription.delta", "s2", "delta", "new source"));
    }

    @Test public void clearSuppressesOldDeltaFinalAndResponseFallbackButAllowsNewItems() throws Exception {
        emit("response.text.delta", "t1", "delta", "old target");
        emit("conversation.item.input_audio_transcription.delta", "s1", "delta", "old source");
        protocol.clearCaptions();
        assertTrue(protocol.events(message("response.text.delta", "t1", "delta", " late", "late1")).isEmpty());
        assertTrue(protocol.events(message("response.text.done", "t1", "text", "old target final", "late2")).isEmpty());
        assertTrue(protocol.events(message("conversation.item.input_audio_transcription.delta", "s1", "delta", " late", "late3")).isEmpty());
        assertTrue(protocol.events(message("conversation.item.input_audio_transcription.completed", "s1", "transcript", "old source final", "late4")).isEmpty());
        String done = "{\"type\":\"response.done\",\"response\":{\"id\":\"r1\",\"status\":\"completed\",\"output\":[{\"id\":\"t1\",\"content\":[{\"type\":\"text\",\"text\":\"old target final\"}]}]}}";
        assertTrue(protocol.events(done).isEmpty());
        JSONObject latePart = new JSONObject(message("response.text.delta", "t1", "delta", "other content", null)).put("content_index", 1);
        assertTrue(protocol.events(latePart.toString()).isEmpty());
        assertEquals("new target", emit("response.text.delta", "t2", "delta", "new target"));
        assertEquals("new source", emit("conversation.item.input_audio_transcription.delta", "s2", "delta", "new source"));
        protocol.clearCaptions();
        assertTrue(protocol.events(done).isEmpty());
        assertTrue(protocol.events(message("response.text.done", "t2", "text", "new target final", null)).isEmpty());
        assertEquals("third", emit("response.text.delta", "t3", "delta", "third"));
    }

    @Test public void clearAlsoHidesRecentlyEvictedItemsAndTombstonesRemainBounded() throws Exception {
        for (int i = 0; i < 100; i++) emit("response.text.delta", "t" + i, "delta", "text" + i);
        protocol.clearCaptions();
        assertTrue(protocol.events(message("response.text.done", "t0", "text", "old final", null)).isEmpty());
        for (int i = 100; i < 700; i++) {
            emit("response.text.delta", "t" + i, "delta", "text" + i);
            protocol.clearCaptions();
        }
        // Very old identifiers intentionally expire instead of retaining unbounded history.
        assertEquals("ancient", emit("response.text.done", "t0", "text", "ancient"));
        assertTrue(protocol.events(message("response.text.done", "t699", "text", "recent", null)).isEmpty());
    }

    @Test public void missingIdsUnknownAndLegacyEventsAreIgnored() throws Exception {
        assertTrue(protocol.events("{\"type\":\"response.text.delta\",\"delta\":\"orphan\"}").isEmpty());
        assertTrue(protocol.events("{\"type\":\"response.text.text\",\"text\":\"old\",\"stash\":\"old\"}").isEmpty());
        assertTrue(protocol.events("{\"type\":\"response.audio.delta\",\"delta\":\"AAAA\"}").isEmpty());
        assertTrue(protocol.events("{\"type\":\"future\"}").isEmpty());
    }

    @Test(expected = org.json.JSONException.class) public void malformedJsonIsRejected() throws Exception {
        protocol.events("not json");
    }
}
