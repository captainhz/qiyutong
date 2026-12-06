package com.babeltower.app;

import okhttp3.HttpUrl;
import okhttp3.Request;

/** Fixed, official endpoints only. Provider selection never silently falls back to another vendor. */
final class EngineConfig {
    static final String[] IDS={"qwen","doubao","openai","gemini"};
    static final String[] NAMES={"千问 3.8 LiveTranslate","豆包同声传译 2.0","OpenAI · Realtime Translate","Google · Gemini Live Translate"};
    static final String[] QWEN_ENDPOINTS={"beijing","singapore","qianwen"};
    static final String[] QWEN_ENDPOINT_NAMES={"阿里云百炼 · 北京（兼容域名）","阿里云百炼 · 新加坡（兼容域名）","千问平台 · 按量付费 API"};
    static final String[] LANGUAGES={"en","ja","ko","de","fr","es","pt","id","ru","it","ar","tr","ms","vi","th","nl","ro","pl","cs","yue-CN","sh-CN"};
    static final String[] LANGUAGE_NAMES={"英语","日语","韩语","德语","法语","西班牙语","葡萄牙语","印尼语","俄语","意大利语","阿拉伯语","土耳其语","马来语","越南语","泰语","荷兰语","罗马尼亚语","波兰语","捷克语","粤语","上海话"};
    final String provider,qwenEndpoint,sourceLanguage;
    final boolean englishClassroom;
    EngineConfig(String provider,String qwenEndpoint,String sourceLanguage) {
        this(provider,qwenEndpoint,sourceLanguage,false);
    }
    EngineConfig(String provider,String qwenEndpoint,String sourceLanguage,boolean englishClassroom) {
        if(indexOf(IDS,provider)<0) throw new IllegalArgumentException("未知翻译引擎");
        if(indexOf(QWEN_ENDPOINTS,qwenEndpoint)<0) throw new IllegalArgumentException("未知千问接入平台");
        if(indexOf(LANGUAGES,sourceLanguage)<0) throw new IllegalArgumentException("不支持的豆包源语言");
        this.provider=provider; this.qwenEndpoint=qwenEndpoint; this.sourceLanguage=sourceLanguage;
        this.englishClassroom=englishClassroom;
    }
    static int indexOf(String[] values,String value) {
        for(int i=0;i<values.length;i++) if(values[i].equals(value)) return i;
        return -1;
    }
    static String name(String provider) {
        int index=indexOf(IDS,provider); return index<0?"未知引擎":NAMES[index];
    }
    static String shortName(String provider) {
        switch(provider) {
            case "openai": return "OPENAI";
            case "gemini": return "GOOGLE GEMINI";
            case "qwen": return "千问 3.8";
            case "doubao": return "豆包同传 2.0";
            default: return "未知引擎";
        }
    }
    static boolean supportsClassroom(String provider) {
        return "qwen".equals(provider) || "doubao".equals(provider);
    }
    Request request(String key) {
        if(key==null || !key.matches("[\\x21-\\x7E]+")) throw new IllegalArgumentException("无效凭据格式");
        if("qwen".equals(provider) && key.startsWith("sk-sp-")) throw new IllegalArgumentException("不能使用 Token Plan Key");
        switch(provider) {
            case "openai": return new Request.Builder()
                .url("wss://api.openai.com/v1/realtime/translations?model="+TranslationProtocol.OPENAI_MODEL)
                .header("Authorization","Bearer "+key).build();
            case "gemini":
                HttpUrl url=new HttpUrl.Builder().scheme("https").host("generativelanguage.googleapis.com")
                    .addPathSegments("ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
                    .addQueryParameter("key",key).build();
                return new Request.Builder().url(url).build();
            case "qwen":
                String host="qianwen".equals(qwenEndpoint)?"maas.qianwenaiapi.com":
                    "singapore".equals(qwenEndpoint)?"dashscope-intl.aliyuncs.com":"dashscope.aliyuncs.com";
                return new Request.Builder().url("wss://"+host+"/api-ws/v1/realtime?model="+QwenProtocol.MODEL)
                    .header("Authorization","Bearer "+key).build();
            case "doubao": return new Request.Builder()
                .url("wss://openspeech.bytedance.com/api/v4/ast/v2/translate")
                .header("X-Api-Key",key).header("X-Api-Resource-Id","volc.service_type.10053").build();
            default: throw new IllegalArgumentException("未知翻译引擎");
        }
    }
    int sampleRate() { return "openai".equals(provider)?24000:16000; }
    int chunkMillis() { return "openai".equals(provider)?200:"doubao".equals(provider)?80:100; }
    boolean setupOnOpen() { return "gemini".equals(provider) || "doubao".equals(provider); }
    int drainMillis() { return "gemini".equals(provider)?5000:15000; }
    String languageHint() {
        if(englishClassroom) return "英语课堂 · 英语 → 中文";
        return "doubao".equals(provider)?LANGUAGE_NAMES[indexOf(LANGUAGES,sourceLanguage)]+" → 中文":"外语自动识别 → 中文";
    }
}
