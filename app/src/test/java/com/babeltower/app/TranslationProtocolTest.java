package com.babeltower.app;

import org.json.JSONObject;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class TranslationProtocolTest {
    private final TranslationProtocol openai=new TranslationProtocol("openai");
    private final TranslationProtocol gemini=new TranslationProtocol("gemini");
    @Test public void openAiUsesDedicatedTranslationConfig() throws Exception {
        JSONObject message=new JSONObject(openai.setup());
        assertEquals("session.update",message.getString("type"));
        JSONObject session=message.getJSONObject("session");
        assertFalse(session.has("instructions")); assertFalse(session.has("modalities"));
        JSONObject audio=session.getJSONObject("audio");
        assertEquals("zh",audio.getJSONObject("output").getString("language"));
        assertEquals("gpt-realtime-whisper",audio.getJSONObject("input").getJSONObject("transcription").getString("model"));
        assertTrue(audio.getJSONObject("input").isNull("noise_reduction"));
    }
    @Test public void openAiAudioHasSessionPrefix() throws Exception {
        JSONObject message=new JSONObject(openai.audio("AAABAA=="));
        assertEquals("session.input_audio_buffer.append",message.getString("type"));
        assertEquals("AAABAA==",message.getString("audio")); assertEquals(24000,openai.sampleRate()); assertEquals(200,openai.chunkMillis());
    }
    @Test public void openAiCloseIsNotCommitOrResponseCreate() throws Exception {
        assertEquals("session.close",new JSONObject(openai.finish()).getString("type"));
    }
    @Test public void openAiHasIndependentAppendOnlyStreams() throws Exception {
        List<TranslationProtocol.Event> events=openai.events("{\"type\":\"session.input_transcript.delta\",\"delta\":\"Hel\",\"elapsed_ms\":200}");
        assertEquals("source",events.get(0).kind); assertEquals("Hel",events.get(0).text);
        events=openai.events("{\"type\":\"session.output_transcript.delta\",\"delta\":\"你\",\"elapsed_ms\":200}");
        assertEquals("target",events.get(0).kind); assertEquals("你",events.get(0).text);
    }
    @Test public void openAiReadyOnlyAfterConfigurationAcknowledged() throws Exception {
        assertEquals("created",openai.events("{\"type\":\"session.created\"}").get(0).kind);
        assertEquals("ready",openai.events("{\"type\":\"session.updated\"}").get(0).kind);
        assertEquals("closed",openai.events("{\"type\":\"session.closed\"}").get(0).kind);
    }
    @Test public void openAiReadsActualExpiryRatherThanAssumingSixtyMinutes() throws Exception {
        List<TranslationProtocol.Event> events=openai.events("{\"type\":\"session.created\",\"session\":{\"expires_at\":1800000000}}");
        assertEquals("expires",events.get(1).kind); assertEquals("1800000000",events.get(1).text);
    }
    @Test public void translatedAudioDoesNotBecomeCaptions() throws Exception {
        assertTrue(openai.events("{\"type\":\"session.output_audio.delta\",\"delta\":\"AAAA\"}").isEmpty());
        assertTrue(gemini.events("{\"serverContent\":{\"modelTurn\":{\"parts\":[{\"inlineData\":{\"data\":\"AAAA\"}}]}}}").isEmpty());
    }
    @Test public void geminiUsesTranslationSpecificNestedConfiguration() throws Exception {
        JSONObject setup=new JSONObject(gemini.setup()).getJSONObject("setup");
        assertEquals("models/gemini-3.5-live-translate-preview",setup.getString("model"));
        assertFalse(setup.has("systemInstruction")); assertFalse(setup.has("inputAudioTranscription"));
        JSONObject generation=setup.getJSONObject("generationConfig");
        assertEquals("AUDIO",generation.getJSONArray("responseModalities").getString(0));
        assertTrue(generation.has("inputAudioTranscription")); assertTrue(generation.has("outputAudioTranscription"));
        assertEquals("zh-Hans",generation.getJSONObject("translationConfig").getString("targetLanguageCode"));
        assertFalse(generation.getJSONObject("translationConfig").getBoolean("echoTargetLanguage"));
    }
    @Test public void geminiStreamsRawMono16kPcm() throws Exception {
        JSONObject audio=new JSONObject(gemini.audio("AAAA")).getJSONObject("realtimeInput").getJSONObject("audio");
        assertEquals("audio/pcm;rate=16000",audio.getString("mimeType")); assertEquals("AAAA",audio.getString("data"));
        assertEquals(16000,gemini.sampleRate()); assertEquals(100,gemini.chunkMillis());
        assertTrue(new JSONObject(gemini.finish()).getJSONObject("realtimeInput").getBoolean("audioStreamEnd"));
    }
    @Test public void geminiParsesBothCaptionsInSameMessageWithoutFinishedFlag() throws Exception {
        List<TranslationProtocol.Event> events=gemini.events("{\"serverContent\":{\"inputTranscription\":{\"text\":\"Hello\",\"languageCode\":\"en\"},\"outputTranscription\":{\"text\":\"你好\",\"languageCode\":\"zh-Hans\"}}}");
        assertEquals(2,events.size()); assertEquals("source",events.get(0).kind); assertEquals("Hello",events.get(0).text);
        assertEquals("target",events.get(1).kind); assertEquals("你好",events.get(1).text);
    }
    @Test public void geminiRecognizesSetupAndGoAway() throws Exception {
        assertEquals("ready",gemini.events("{\"setupComplete\":{}}").get(0).kind);
        assertEquals("goAway",gemini.events("{\"goAway\":{\"timeLeft\":\"10s\"}}").get(0).kind);
    }
    @Test public void errorParsingNeverReturnsRawMessagesOrCredentials() throws Exception {
        List<TranslationProtocol.Event> events=openai.events("{\"type\":\"error\",\"error\":{\"code\":\"invalid_api_key\",\"message\":\"sk-sensitive\"}}");
        assertEquals(1,events.size()); assertEquals("error",events.get(0).kind); assertEquals("invalid_api_key",events.get(0).text);
    }
    @Test public void unknownEventsAreIgnored() throws Exception { assertTrue(openai.events("{\"type\":\"future.event\"}").isEmpty()); }
    @Test(expected=org.json.JSONException.class) public void malformedEventsAreRejected() throws Exception { gemini.events("not json"); }
}
