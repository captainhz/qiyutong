package com.babeltower.app;

import com.babeltower.app.doubao.proto.AstService;
import com.babeltower.app.doubao.proto.AuBase;
import com.babeltower.app.doubao.proto.Events;
import com.babeltower.app.doubao.proto.Rpcmeta;
import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/** AST v2 protobuf messages, not the general-purpose Doubao realtime protocol.
 * See notes/doubao-protocol.md for official schema provenance and known ambiguities.
 * Transport must wait for ready before audio and drain responses after finish.
 */
public final class DoubaoProtocol {
    public static final String ENDPOINT="wss://openspeech.bytedance.com/api/v4/ast/v2/translate";
    public static final String RESOURCE_ID="volc.service_type.10053";
    public static final int SAMPLE_RATE=16000;
    public static final int CHUNK_MILLIS=80;
    public static final int CHUNK_BYTES=2560;
    private final String sessionId=UUID.randomUUID().toString();
    private final String sourceLanguage;
    private final Captions source, target;
    private final ClassroomCaptions classroom;

    public DoubaoProtocol(String sourceLanguage) { this(sourceLanguage, null); }

    DoubaoProtocol(String sourceLanguage, TranscriptSession transcript) {
        this(sourceLanguage, transcript, false);
    }

    DoubaoProtocol(String sourceLanguage, TranscriptSession transcript, boolean englishClassroom) {
        if(sourceLanguage==null || sourceLanguage.trim().isEmpty() || "auto".equals(sourceLanguage))
            throw new IllegalArgumentException("AST requires an explicit source language");
        this.sourceLanguage=sourceLanguage;
        source=new Captions(transcript, true);
        target=new Captions(transcript, false);
        classroom=englishClassroom ? new ClassroomCaptions(transcript) : null;
    }

    private AstService.TranslateRequest.Builder request(Events.Type event) {
        return AstService.TranslateRequest.newBuilder()
                .setRequestMeta(Rpcmeta.RequestMeta.newBuilder().setSessionID(sessionId))
                .setEvent(event);
    }

    public byte[] setup() {
        AstService.ReqParams.Builder params=AstService.ReqParams.newBuilder().setMode("s2t");
        if(classroom!=null) params.setSourceLanguage("zhen").setTargetLanguage("zhen").setEnableSourceLanguageDetect(true);
        else params.setSourceLanguage(sourceLanguage).setTargetLanguage("zh");
        return request(Events.Type.StartSession)
                .setSourceAudio(AuBase.Audio.newBuilder().setFormat("wav").setCodec("raw")
                        .setRate(SAMPLE_RATE).setBits(16).setChannel(1))
                .setRequest(params)
                .build().toByteArray();
    }

    public byte[] audio(byte[] pcm) {
        // Official schemas and both Java/Python demos use bytes binary_data=14.
        // The documentation's illustrative "data" key is NOT Audio's wire field 1.
        return request(Events.Type.TaskRequest)
                .setSourceAudio(AuBase.Audio.newBuilder().setBinaryData(ByteString.copyFrom(pcm)))
                .build().toByteArray();
    }

    public byte[] finish() {
        return request(Events.Type.FinishSession).build().toByteArray();
    }

    public synchronized List<TranslationProtocol.Event> events(byte[] raw) {
        List<TranslationProtocol.Event> result=new ArrayList<>();
        final AstService.TranslateResponse response;
        try {
            response=AstService.TranslateResponse.parseFrom(raw);
        } catch(InvalidProtocolBufferException e) {
            // Local decode error. Never echo raw payloads, messages or credentials.
            result.add(new TranslationProtocol.Event("error","-1"));
            return result;
        }
        int code=response.getResponseMeta().getStatusCode();
        int event=response.getEventValue();
        if((code!=0 && code!=20000000) || event==Events.Type.SessionFailed_VALUE) {
            result.add(new TranslationProtocol.Event("error",Integer.toString(code)));
            return result;
        }
        if(classroom!=null && event>=Events.Type.SourceSubtitleStart_VALUE
                && event<=Events.Type.TranslationSubtitleEnd_VALUE) {
            classroom.receive(result,response);
            return result;
        }
        switch(event) {
            case Events.Type.AudioMuted_VALUE:
                result.add(new TranslationProtocol.Event("diagnostic","muted")); break;
            case Events.Type.SessionStarted_VALUE:
                result.add(new TranslationProtocol.Event("ready","")); break;
            case Events.Type.SessionFinished_VALUE:
                result.add(new TranslationProtocol.Event("closed","")); break;
            case Events.Type.SessionCanceled_VALUE:
                result.add(new TranslationProtocol.Event("canceled","")); break;
            case Events.Type.SourceSubtitleStart_VALUE:
                source.start(); snapshot(result,"sourceSnapshot",source); break;
            case Events.Type.SourceSubtitleResponse_VALUE:
                source.partial(response.getText()); snapshot(result,"sourceSnapshot",source); break;
            case Events.Type.SourceSubtitleEnd_VALUE:
                source.end(response.getText()); source.align(response); snapshot(result,"sourceSnapshot",source); break;
            case Events.Type.TranslationSubtitleStart_VALUE:
                target.start(); snapshot(result,"targetSnapshot",target); break;
            case Events.Type.TranslationSubtitleResponse_VALUE:
                target.partial(response.getText()); snapshot(result,"targetSnapshot",target); break;
            case Events.Type.TranslationSubtitleEnd_VALUE:
                target.end(response.getText()); target.align(response); snapshot(result,"targetSnapshot",target); break;
            default:
                // Usage, muted audio, TTS and future events are not subtitle text.
                break;
        }
        return result;
    }

    public synchronized void clearCaptions() {
        if(classroom!=null) classroom.clear();
        else { source.clear(); target.clear(); }
    }

    private static void snapshot(List<TranslationProtocol.Event> out,String kind,Captions captions) {
        out.add(new TranslationProtocol.Event(kind,captions.value()));
    }

    /** AST has no shared subtitle ID. Publish only translations covered by finalized English audio. */
    private static final class ClassroomCaptions {
        private static final int MAX_SEGMENTS=128;
        private final TreeMap<Long,Boolean> recognized=new TreeMap<>();
        private final LinkedHashMap<Long,String> pending=new LinkedHashMap<>();
        private final TreeSet<Long> translated=new TreeSet<>();
        private final CaptionBuffer originals=new CaptionBuffer(), translations=new CaptionBuffer();
        private final TranscriptSession transcript;
        private int latestStart=-1, clearedThrough=-1;

        ClassroomCaptions(TranscriptSession transcript) { this.transcript=transcript; }

        void receive(List<TranslationProtocol.Event> out, AstService.TranslateResponse frame) {
            int event=frame.getEventValue();
            if(event==Events.Type.SourceSubtitleResponse_VALUE || event==Events.Type.TranslationSubtitleResponse_VALUE) return;
            int start=frame.getStartTime(), end=frame.getEndTime();
            latestStart=Math.max(latestStart,start);
            if(start<0 || end<=start) {
                if(event==Events.Type.SourceSubtitleEnd_VALUE || event==Events.Type.TranslationSubtitleEnd_VALUE)
                    out.add(new TranslationProtocol.Event("diagnostic","timing"));
                return;
            }
            long range=((long)start << 32) | end;
            if(event==Events.Type.SourceSubtitleEnd_VALUE) {
                if(recognized.containsKey(range)) return;
                String language=frame.getDetectedLanguage().trim();
                // Language detection is optional on the wire. Match Qwen's conservative
                // script fallback when it is absent; an explicit non-English tag still wins.
                boolean english=ClassroomLanguage.isEnglish(language,frame.getText());
                recognized.put(range,english);
                if(recognized.size()>MAX_SEGMENTS) recognized.pollFirstEntry();
                if(english) publish(out,true,range,frame.getText());
                else if(!frame.getText().trim().isEmpty()) out.add(new TranslationProtocol.Event("diagnostic","filtered"));
            } else if(event==Events.Type.TranslationSubtitleEnd_VALUE && !frame.getText().trim().isEmpty()) {
                if(translated.contains(range) || pending.containsKey(range)) return;
                pending.put(range,frame.getText());
                if(pending.size()>MAX_SEGMENTS) pending.remove(pending.keySet().iterator().next());
            } else return;
            resolve(out);
        }

        private void resolve(List<TranslationProtocol.Event> out) {
            Iterator<Map.Entry<Long,String>> iterator=pending.entrySet().iterator();
            while(iterator.hasNext()) {
                Map.Entry<Long,String> translation=iterator.next();
                long range=translation.getKey();
                int start=(int)(range >>> 32), end=(int)range;
                int coveredThrough=start;
                boolean rejected=false;
                for(Map.Entry<Long,Boolean> source : recognized.entrySet()) {
                    long span=source.getKey();
                    int sourceStart=(int)(span >>> 32), sourceEnd=(int)span;
                    if(sourceStart>=end) break;
                    if(sourceEnd<=start) continue;
                    if(!source.getValue()) { rejected=true; break; }
                    if(sourceStart<=coveredThrough) coveredThrough=Math.max(coveredThrough,sourceEnd);
                }
                if(!rejected && coveredThrough<end) continue;
                iterator.remove();
                translated.add(range);
                if(translated.size()>MAX_SEGMENTS) translated.pollFirst();
                if(!rejected) publish(out,false,range,translation.getValue());
            }
        }

        private void publish(List<TranslationProtocol.Event> out, boolean original, long range, String text) {
            if(transcript!=null) transcript.update(original,Long.toString(range),text,true,true);
            if((int)(range >>> 32)<=clearedThrough) return;
            if (transcript != null) transcript.align(original, Long.toString(range), null,
                    (int)(range >>> 32), (int)range);
            CaptionBuffer display=original?originals:translations;
            if(!display.value().isEmpty()) display.append("\n");
            display.append(text);
            out.add(new TranslationProtocol.Event(original?"sourceSnapshot":"targetSnapshot",display.value()));
        }

        void clear() {
            clearedThrough=latestStart;
            originals.clear();
            translations.clear();
            if (transcript != null) transcript.alignment.clear();
        }
    }

    /** Conservative display policy, not a claim that Response.text is cumulative.
     * Keep only the latest temporary fragment. End replaces it with terminal text;
     * only terminal text enters history. Source/target are never sentence-aligned.
     */
    private static final class Captions {
        private final CaptionBuffer committed=new CaptionBuffer();
        private final CaptionBuffer draft=new CaptionBuffer();
        private boolean ended,active,suppressed;
        private final TranscriptSession transcript;
        private final boolean original;
        private long segment;

        Captions(TranscriptSession transcript, boolean original) {
            this.transcript = transcript;
            this.original = original;
        }

        private void archive(String text, boolean done) {
            if (transcript != null) transcript.update(original, Long.toString(segment), text, true, done);
        }
        void align(AstService.TranslateResponse frame) {
            if (transcript != null && !suppressed) transcript.align(original, Long.toString(segment), null,
                    frame.getStartTime(), frame.getEndTime());
        }
        void start() {
            segment++;
            draft.clear(); ended=false; active=true; suppressed=false;
        }
        void partial(String text) {
            if(ended) segment++;
            archive(text, false);
            if(suppressed) { ended=false; active=true; return; }
            draft.clear(); draft.append(text); ended=false; active=true;
        }
        void end(String text) {
            if(!ended) archive(text, true);
            draft.clear();
            if(!suppressed && !ended && !text.isEmpty()) {
                if(!committed.value().isEmpty()) committed.append("\n");
                committed.append(text);
            }
            ended=true; active=false; suppressed=false;
        }
        String value() {
            CaptionBuffer visible=new CaptionBuffer();
            visible.append(committed.value());
            if(!draft.value().isEmpty()) {
                if(!committed.value().isEmpty()) visible.append("\n");
                visible.append(draft.value());
            }
            return visible.value();
        }
        void clear() {
            committed.clear(); draft.clear();
            // Clearing a live sentence must also hide its queued partials and End.
            // Keep the boundary state: End or the next Start releases suppression.
            // Do not reset ended, otherwise a duplicate End could restore history.
            if(active) suppressed=true;
        }
    }
}
