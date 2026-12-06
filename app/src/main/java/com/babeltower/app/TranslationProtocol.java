package com.babeltower.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Wire contracts for translation models, not conversational Live/Realtime substitutes. */
public final class TranslationProtocol {
    public static final String OPENAI_MODEL="gpt-realtime-translate";
    public static final String GEMINI_MODEL="gemini-3.5-live-translate-preview";
    public final boolean openai;
    public TranslationProtocol(String provider) { openai="openai".equals(provider); }
    public int sampleRate() { return openai?24000:16000; }
    public int chunkMillis() { return openai?200:100; }
    private static JSONObject obj(Object... pairs) throws JSONException {
        JSONObject o=new JSONObject(); for(int i=0;i<pairs.length;i+=2) o.put((String)pairs[i],pairs[i+1]); return o;
    }
    public String setup() throws JSONException {
        if(openai) return obj("type","session.update","session",obj("audio",obj(
            "input",obj("transcription",obj("model","gpt-realtime-whisper"),"noise_reduction",JSONObject.NULL),
            "output",obj("language","zh")))).toString();
        return obj("setup",obj("model","models/"+GEMINI_MODEL,"generationConfig",obj(
            "responseModalities",new JSONArray().put("AUDIO"),
            "inputAudioTranscription",new JSONObject(),"outputAudioTranscription",new JSONObject(),
            "translationConfig",obj("targetLanguageCode","zh-Hans","echoTargetLanguage",false)))).toString();
    }
    public String audio(String base64) throws JSONException {
        if(openai) return obj("type","session.input_audio_buffer.append","audio",base64).toString();
        return obj("realtimeInput",obj("audio",obj("data",base64,"mimeType","audio/pcm;rate=16000"))).toString();
    }
    public String finish() throws JSONException {
        return openai?obj("type","session.close").toString():obj("realtimeInput",obj("audioStreamEnd",true)).toString();
    }
    public static final class Event {
        public final String kind,text;
        Event(String kind,String text) { this.kind=kind; this.text=text; }
    }
    public List<Event> events(String raw) throws JSONException {
        JSONObject root=new JSONObject(raw); List<Event> events=new ArrayList<>();
        JSONObject error=root.optJSONObject("error");
        if(error!=null) { events.add(new Event("error",error.optString("code",error.optString("status","unknown")))); return events; }
        if(openai) {
            String type=root.optString("type");
            if("session.created".equals(type)) events.add(new Event("created",""));
            if("session.updated".equals(type)) events.add(new Event("ready",""));
            if("session.input_transcript.delta".equals(type)) events.add(new Event("source",root.optString("delta")));
            if("session.output_transcript.delta".equals(type)) events.add(new Event("target",root.optString("delta")));
            if("session.closed".equals(type)) events.add(new Event("closed",""));
            JSONObject session=root.optJSONObject("session");
            if(session!=null && session.optLong("expires_at",0)>0)
                events.add(new Event("expires",Long.toString(session.optLong("expires_at"))));
        } else {
            if(root.has("setupComplete")) events.add(new Event("ready",""));
            JSONObject content=root.optJSONObject("serverContent");
            if(content!=null) {
                JSONObject source=content.optJSONObject("inputTranscription"), target=content.optJSONObject("outputTranscription");
                if(source!=null) events.add(new Event("source",source.optString("text")));
                if(target!=null) events.add(new Event("target",target.optString("text")));
                if(content.optBoolean("turnComplete")) events.add(new Event("turnComplete",""));
            }
            if(root.has("goAway")) events.add(new Event("goAway",""));
        }
        return events;
    }
}
