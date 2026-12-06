package com.babeltower.app;

import org.junit.Test;
import okhttp3.Request;
import static org.junit.Assert.*;

public class EngineConfigTest {
    private EngineConfig config(String id) { return new EngineConfig(id,"beijing","en"); }
    @Test public void fourModelsAreNamedWithoutSubstitutions() {
        assertEquals(4,EngineConfig.IDS.length);
        assertEquals("千问 3.8 LiveTranslate",EngineConfig.name("qwen"));
        assertEquals("豆包同声传译 2.0",EngineConfig.name("doubao"));
        assertEquals("qwen3.8-livetranslate-flash-realtime",QwenProtocol.MODEL);
    }
    @Test public void openAiRetainsDedicatedTranslationEndpoint() {
        Request r=config("openai").request("test-only");
        assertEquals("api.openai.com",r.url().host());
        assertEquals("/v1/realtime/translations",r.url().encodedPath());
        assertEquals("Bearer test-only",r.header("Authorization"));
    }
    @Test public void googleUsesOnlyOfficialHostAndEncodesKeyQuery() {
        Request r=config("gemini").request("test+only/=");
        assertEquals("generativelanguage.googleapis.com",r.url().host());
        assertEquals("test+only/=",r.url().queryParameter("key"));
        assertNull(r.header("Authorization"));
    }
    @Test public void qwenPlatformsHaveExplicitDistinctHosts() {
        String[] hosts={"dashscope.aliyuncs.com","dashscope-intl.aliyuncs.com","maas.qianwenaiapi.com"};
        for(int i=0;i<hosts.length;i++) {
            Request r=new EngineConfig("qwen",EngineConfig.QWEN_ENDPOINTS[i],"en").request("test-only");
            assertEquals(hosts[i],r.url().host()); assertEquals(QwenProtocol.MODEL,r.url().queryParameter("model"));
            assertEquals("Bearer test-only",r.header("Authorization"));
            assertNull(r.url().queryParameter("key"));
        }
    }
    @Test public void doubaoUsesNewSpeechKeyAndExactResource() {
        Request r=config("doubao").request("test-only");
        assertEquals("openspeech.bytedance.com",r.url().host());
        assertEquals("/api/v4/ast/v2/translate",r.url().encodedPath());
        assertEquals("test-only",r.header("X-Api-Key"));
        assertEquals("volc.service_type.10053",r.header("X-Api-Resource-Id"));
        assertNull(r.header("Authorization")); assertNull(r.header("X-Api-App-Id"));
    }
    @Test public void audioRatesAndHandshakesMatchEachProtocol() {
        assertEquals(24000,config("openai").sampleRate()); assertEquals(200,config("openai").chunkMillis());
        assertEquals(16000,config("qwen").sampleRate()); assertEquals(100,config("qwen").chunkMillis());
        assertEquals(16000,config("doubao").sampleRate()); assertEquals(80,config("doubao").chunkMillis());
        assertTrue(config("doubao").setupOnOpen()); assertTrue(config("gemini").setupOnOpen());
        assertFalse(config("qwen").setupOnOpen()); assertFalse(config("openai").setupOnOpen());
    }
    @Test public void doubaoDoesNotClaimAutomaticLanguageDetection() {
        assertEquals("英语 → 中文",config("doubao").languageHint());
        assertEquals("日语 → 中文",new EngineConfig("doubao","beijing","ja").languageHint());
        assertTrue(config("qwen").languageHint().contains("自动"));
    }
    @Test(expected=IllegalArgumentException.class) public void unknownProviderCannotFallBackToGoogle() { config("unknown"); }
    @Test(expected=IllegalArgumentException.class) public void arbitraryQwenHostsAreRejected() { new EngineConfig("qwen","attacker.example","en"); }
    @Test(expected=IllegalArgumentException.class) public void autoIsNotValidDoubaoSource() { new EngineConfig("doubao","beijing","auto"); }
    @Test(expected=IllegalArgumentException.class) public void headerInjectionKeyRejected() { config("openai").request("key\r\nInjected: value"); }
    @Test(expected=IllegalArgumentException.class) public void tokenPlanCannotBeSentToPayAsYouGoEndpoint() { config("qwen").request("sk-sp-not-a-real-key"); }
}
