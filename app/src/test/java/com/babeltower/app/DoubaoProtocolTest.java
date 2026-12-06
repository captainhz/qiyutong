package com.babeltower.app;

import com.babeltower.app.doubao.proto.AstService;
import com.babeltower.app.doubao.proto.AuBase;
import com.babeltower.app.doubao.proto.Rpcmeta;
import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class DoubaoProtocolTest {
    private final DoubaoProtocol protocol=new DoubaoProtocol("en");

    private byte[] response(int event,String text) {
        return AstService.TranslateResponse.newBuilder().setEventValue(event).setText(text).build().toByteArray();
    }
    private byte[] response(int event,String text,int start,int end,String language) {
        return AstService.TranslateResponse.newBuilder().setEventValue(event).setText(text)
            .setStartTime(start).setEndTime(end).setDetectedLanguage(language).build().toByteArray();
    }
    private TranslationProtocol.Event event(int type,String text) {
        List<TranslationProtocol.Event> result=protocol.events(response(type,text));
        assertEquals(1,result.size());
        return result.get(0);
    }
    private static String repeated(String value,int count) {
        StringBuilder result=new StringBuilder();
        for(int i=0;i<count;i++) result.append(value);
        return result.toString();
    }

    @Test public void setupIsDedicatedSpeechToTextWithExplicitLanguages() throws Exception {
        AstService.TranslateRequest setup=AstService.TranslateRequest.parseFrom(protocol.setup());
        assertEquals(100,setup.getEventValue());
        assertEquals("s2t",setup.getRequest().getMode());
        assertEquals("en",setup.getRequest().getSourceLanguage());
        assertEquals("zh",setup.getRequest().getTargetLanguage());
        assertEquals("wav",setup.getSourceAudio().getFormat());
        assertEquals("raw",setup.getSourceAudio().getCodec());
        assertEquals(16000,setup.getSourceAudio().getRate());
        assertEquals(16,setup.getSourceAudio().getBits());
        assertEquals(1,setup.getSourceAudio().getChannel());
        assertFalse(setup.hasTargetAudio());
        assertEquals("",setup.getRequest().getSpeakerId());
        assertEquals(36,setup.getRequestMeta().getSessionID().length());
        assertNotEquals(setup.getRequestMeta().getSessionID(),
                AstService.TranslateRequest.parseFrom(new DoubaoProtocol("ja").setup()).getRequestMeta().getSessionID());
    }

    @Test public void classroomEnablesLanguageDetectionAndWaitsForEnglishSource() throws Exception {
        TranscriptSession record=new TranscriptSession("豆包");
        DoubaoProtocol classroom=new DoubaoProtocol("ja",record,true);
        AstService.ReqParams params=AstService.TranslateRequest.parseFrom(classroom.setup()).getRequest();
        assertEquals("s2t",params.getMode());
        assertEquals("zhen",params.getSourceLanguage());
        assertEquals("zhen",params.getTargetLanguage());
        assertTrue(params.getEnableSourceLanguageDetect());
        assertTrue(classroom.events(response(651,"请翻开课本")).isEmpty());
        assertTrue(classroom.events(response(654,"Open your books")).isEmpty());
        assertTrue(classroom.events(response(655,"Open your books.",0,800,"")).isEmpty());
        assertTrue(classroom.events(response(655,"请翻到下一页。",900,1600,"")).isEmpty());
        assertEquals("filtered",classroom.events(response(652,"请翻开课本。",0,800,"zh")).get(0).text);
        assertFalse(record.hasText());
        List<TranslationProtocol.Event> events=classroom.events(response(652,"Turn to the next page.",900,1600,"en-US"));
        assertEquals(2,events.size());
        assertEquals("Turn to the next page.",events.get(0).text);
        assertEquals("请翻到下一页。",events.get(1).text);
        assertEquals("Turn to the next page.",record.original());
        assertEquals("请翻到下一页。",record.translated());
        assertEquals(0, record.alignment.counterpart(true, record.original(), record.translated(), 0));
        assertEquals(0, record.alignment.counterpart(false, record.translated(), record.original(), 0));
    }

    @Test public void classroomDropsMixedAndUnmatchedTranslationsAndClearsOnlyDisplay() {
        TranscriptSession record=new TranscriptSession("豆包");
        DoubaoProtocol classroom=new DoubaoProtocol("en",record,true);
        classroom.events(response(652,"First.",0,100,"en"));
        classroom.events(response(652,"第二句。",100,200,"zh"));
        assertTrue(classroom.events(response(655,"第一句和第二句。",0,200,"")).isEmpty());
        assertEquals("timing",classroom.events(response(655,"缺少时间戳",0,0,"")).get(0).text);
        assertEquals("filtered",classroom.events(response(652,"中文里有 API。",220,240,"")).get(0).text);
        assertTrue(classroom.events(response(655,"缺少语种",220,240,"")).isEmpty());
        assertTrue(classroom.events(response(655,"未匹配",250,280,"")).isEmpty());
        classroom.clearCaptions();
        assertTrue(classroom.events(response(655,"第一句。",0,100,"")).isEmpty());
        assertEquals("第一句。",record.translated());
        assertEquals("Next.",classroom.events(response(652,"Next.",300,400,"en")).get(0).text);
        assertEquals("下一句。",classroom.events(response(655,"下一句。",310,390,"")).get(0).text);
        assertTrue(classroom.events(response(655,"下一句。",310,390,"")).isEmpty());
        assertEquals("First.\nNext.",record.original());
        assertEquals("第一句。\n下一句。",record.translated());
    }

    @Test public void missingLanguageDoesNotSilentlyDiscardEnglishAndItsTranslation() {
        for(String language:new String[]{"","und"}) {
            TranscriptSession record=new TranscriptSession("豆包");
            DoubaoProtocol p=new DoubaoProtocol("en",record,true);
            assertTrue(p.events(response(655,"请打开课本。",0,900,"")).isEmpty());
            List<TranslationProtocol.Event> events=p.events(response(652,"Please open your books.",0,900,language));
            assertEquals(2,events.size());
            assertEquals("sourceSnapshot",events.get(0).kind);
            assertEquals("targetSnapshot",events.get(1).kind);
            assertEquals("Please open your books.",record.original());
            assertEquals("请打开课本。",record.translated());
        }
    }
    @Test public void chineseWithoutLanguageTagRemainsExcludedFromDisplayAndHistory() {
        TranscriptSession record=new TranscriptSession("豆包");
        DoubaoProtocol p=new DoubaoProtocol("en",record,true);
        p.events(response(655,"This is Chinese speech.",0,900,""));
        List<TranslationProtocol.Event> result=p.events(response(652,"这是中文发言。",0,900,""));
        assertEquals(1,result.size());
        assertEquals("diagnostic",result.get(0).kind);
        assertEquals("filtered",result.get(0).text);
        assertFalse(record.hasText());
    }
    @Test public void explicitNonEnglishLanguageStillOverridesLatinText() {
        TranscriptSession record=new TranscriptSession("豆包");
        DoubaoProtocol p=new DoubaoProtocol("en",record,true);
        p.events(response(652,"Bonjour.",0,900,"fr"));
        assertTrue(p.events(response(655,"你好。",0,900,"")).isEmpty());
        assertFalse(record.hasText());
    }
    @Test public void mutedAudioReportsHealthWithoutCreatingCaptions() {
        TranslationProtocol.Event notice=event(250,"");
        assertEquals("diagnostic",notice.kind);
        assertEquals("muted",notice.text);
    }

    @Test public void audioUsesRawBytesInFieldFourteenNotStringData() throws Exception {
        byte[] pcm=new byte[DoubaoProtocol.CHUNK_BYTES];
        pcm[0]=(byte)0xff; pcm[1]=(byte)0x80;
        AstService.TranslateRequest packet=AstService.TranslateRequest.parseFrom(protocol.audio(pcm));
        assertEquals(200,packet.getEventValue());
        assertArrayEquals(pcm,packet.getSourceAudio().getBinaryData().toByteArray());
        assertEquals("",packet.getSourceAudio().getData());
        assertEquals(AstService.TranslateRequest.parseFrom(protocol.setup()).getRequestMeta().getSessionID(),
                packet.getRequestMeta().getSessionID());
        assertEquals(80,DoubaoProtocol.CHUNK_MILLIS);
        assertEquals(2560,pcm.length);
        CodedInputStream nested=CodedInputStream.newInstance(packet.getSourceAudio().toByteArray());
        assertEquals((14<<3)|2,nested.readTag());
        assertArrayEquals(pcm,nested.readByteArray());
        assertTrue(nested.isAtEnd());
    }

    @Test public void finishHasNoAudioAndKeepsSessionId() throws Exception {
        AstService.TranslateRequest finish=AstService.TranslateRequest.parseFrom(protocol.finish());
        assertEquals(102,finish.getEventValue());
        assertFalse(finish.hasSourceAudio());
        assertFalse(finish.hasRequest());
        assertEquals(AstService.TranslateRequest.parseFrom(protocol.setup()).getRequestMeta().getSessionID(),
                finish.getRequestMeta().getSessionID());
    }

    @Test public void officialWireNumbersStayStable() {
        assertEquals(1,AstService.TranslateRequest.REQUEST_META_FIELD_NUMBER);
        assertEquals(2,AstService.TranslateRequest.EVENT_FIELD_NUMBER);
        assertEquals(4,AstService.TranslateRequest.SOURCE_AUDIO_FIELD_NUMBER);
        assertEquals(6,AstService.TranslateRequest.REQUEST_FIELD_NUMBER);
        assertEquals(6,Rpcmeta.RequestMeta.SESSIONID_FIELD_NUMBER);
        assertEquals(1,AuBase.Audio.DATA_FIELD_NUMBER);
        assertEquals(14,AuBase.Audio.BINARY_DATA_FIELD_NUMBER);
        assertEquals(4,AstService.TranslateResponse.TEXT_FIELD_NUMBER);
        assertEquals(5,AstService.TranslateResponse.START_TIME_FIELD_NUMBER);
        assertEquals(6,AstService.TranslateResponse.END_TIME_FIELD_NUMBER);
        assertEquals(10,AstService.TranslateResponse.DETECTED_LANGUAGE_FIELD_NUMBER);
    }

    @Test public void knownBinaryFixtureParsesWithoutJsonOrCustomFraming() {
        // field2 varint651 (source response), field4 UTF8 "Hi".
        List<TranslationProtocol.Event> parsed=protocol.events(new byte[]{0x10,(byte)0x8b,0x05,0x22,0x02,0x48,0x69});
        assertEquals(1,parsed.size());
        assertEquals("sourceSnapshot",parsed.get(0).kind);
        assertEquals("Hi",parsed.get(0).text);
    }

    @Test public void lifecycleAndNonCaptionEvents() {
        assertEquals("ready",event(150,"").kind);
        assertEquals("closed",event(152,"").kind);
        assertEquals("canceled",event(151,"").kind);
        assertEquals("muted",event(250,"must not appear").text);
        for(int ignored:new int[]{154,350,351,352,999})
            assertTrue(protocol.events(response(ignored,"must not appear")).isEmpty());
    }

    @Test public void sourceAndTargetAreIndependentAndEndReplacesDraft() {
        assertEquals("",event(650,"").text);
        assertEquals("Hello",event(651,"Hello").text);
        assertEquals("world",event(651,"world").text); // latest fragment only; no invented concatenation
        assertEquals("",event(653,"").text);
        assertEquals("targetSnapshot",event(654,"你好").kind);
        assertEquals("Hello world.",event(652,"Hello world.").text);
        assertEquals("你好，世界。",event(655,"你好，世界。").text);
        assertEquals("Hello world.",event(652,"Hello world.").text); // repeated terminal doesn't duplicate
        assertEquals("Hello world.",event(650,"").text);
        assertEquals("Hello world.\nNext",event(651,"Next").text);
        assertEquals("Hello world.\nNext sentence.",event(652,"Next sentence.").text);
        assertEquals("你好，世界。",event(653,"").text);
    }

    @Test public void newStartClearsOnlyUncommittedDraft() {
        event(652,"Saved.");
        event(650,""); event(651,"stale");
        assertEquals("Saved.",event(650,"").text);
        assertEquals("Saved.\nFinal.",event(652,"Final.").text);
    }

    @Test public void emptyEndDoesNotCommitAnUnverifiedPartial() {
        event(651,"unverified fragment");
        assertEquals("",event(652,"").text);
    }

    @Test public void eachVisibleStreamIsBoundedAndPreservesSurrogatePairs() {
        assertEquals(CaptionBuffer.LIMIT,event(652,repeated("x",9000)).text.length());
        event(650,"");
        String visible=event(651,repeated("\uD83D\uDE00",5000)+"z").text;
        assertTrue(visible.length()<=CaptionBuffer.LIMIT);
        assertFalse(Character.isLowSurrogate(visible.charAt(0)));
        assertEquals(8000,event(655,repeated("中",9000)).text.length());
        assertEquals(8000,event(650,"").text.length());
    }

    @Test public void clearingCaptionsResetsBothCommittedAndDraftText() {
        event(652,"old source"); event(655,"旧译文");
        event(650,""); event(651,"draft");
        protocol.clearCaptions();
        assertEquals("",event(650,"").text);
        assertEquals("",event(653,"").text);
        assertEquals("new",event(652,"new").text);
        assertEquals("新",event(655,"新").text);
    }

    @Test public void clearDuringActiveSentenceSuppressesQueuedPartialsAndEndForBothStreams() {
        event(650,""); event(651,"old source draft");
        event(653,""); event(654,"旧译文草稿");
        protocol.clearCaptions();
        assertEquals("",event(651,"old source updated").text);
        assertEquals("",event(654,"旧译文更新").text);
        protocol.clearCaptions(); // A second clear must not release suppression.
        assertEquals("",event(652,"Old complete source.").text);
        assertEquals("",event(655,"旧的完整译文。").text);
        assertEquals("",event(652,"Old complete source.").text);
        assertEquals("",event(655,"旧的完整译文。").text);
        event(650,""); event(653,"");
        assertEquals("new draft",event(651,"new draft").text);
        assertEquals("新草稿",event(654,"新草稿").text);
        assertEquals("New sentence.",event(652,"New sentence.").text);
        assertEquals("新的句子。",event(655,"新的句子。").text);
    }

    @Test public void clearAfterStartBeforeFirstPartialStillSuppressesCurrentSentence() {
        event(650,"");
        protocol.clearCaptions();
        assertEquals("",event(651,"queued partial").text);
        assertEquals("",event(652,"queued final").text);
        event(650,"");
        assertEquals("next",event(652,"next").text);
    }

    @Test public void nextStartReleasesSuppressionEvenWithoutOldEnd() {
        event(651,"old draft"); // Response alone also establishes an active sentence.
        protocol.clearCaptions();
        assertEquals("",event(651,"old updated draft").text);
        event(650,"");
        assertEquals("new draft",event(651,"new draft").text);
        assertEquals("new final",event(652,"new final").text);
    }

    @Test public void clearAfterCompletedSentenceDoesNotReviveDuplicateEnd() {
        event(652,"old source"); event(655,"旧译文");
        protocol.clearCaptions();
        assertEquals("",event(652,"old source").text);
        assertEquals("",event(655,"旧译文").text);
        event(650,""); event(653,"");
        assertEquals("next",event(652,"next").text);
        assertEquals("下一句",event(655,"下一句").text);
    }

    @Test public void clearingOneActiveStreamDoesNotSuppressANewOtherStream() {
        event(651,"active source");
        protocol.clearCaptions();
        assertEquals("",event(652,"cleared source final").text);
        event(653,"");
        assertEquals("新译文",event(655,"新译文").text);
        event(650,"");
        assertEquals("new source",event(652,"new source").text);
    }

    @Test public void cancellationRemainsDistinctWithSuccessOrMissingStatus() {
        for(int success:new int[]{0,20000000}) {
            byte[] packet=AstService.TranslateResponse.newBuilder().setEventValue(151)
                    .setResponseMeta(Rpcmeta.ResponseMeta.newBuilder().setStatusCode(success)
                            .setMessage("sensitive cancellation detail"))
                    .build().toByteArray();
            TranslationProtocol.Event canceled=protocol.events(packet).get(0);
            assertEquals("canceled",canceled.kind);
            assertEquals("",canceled.text);
        }
        assertEquals("canceled",event(151,"").kind);
        assertEquals("closed",event(152,"").kind);
    }

    @Test public void successCodesDoNotBecomeErrorsAndFailedEventAlwaysDoes() {
        for(int success:new int[]{0,20000000}) {
            byte[] packet=AstService.TranslateResponse.newBuilder().setEventValue(150)
                    .setResponseMeta(Rpcmeta.ResponseMeta.newBuilder().setStatusCode(success)).build().toByteArray();
            assertEquals("ready",protocol.events(packet).get(0).kind);
        }
        assertEquals("error",event(153,"").kind);
        assertEquals("0",event(153,"").text);
        byte[] failure=AstService.TranslateResponse.newBuilder().setEventValue(153)
                .setText("sensitive text").setData(ByteString.copyFromUtf8("sensitive payload"))
                .setResponseMeta(Rpcmeta.ResponseMeta.newBuilder().setStatusCode(45000001)
                        .setMessage("API key secret must not leak"))
                .build().toByteArray();
        TranslationProtocol.Event result=protocol.events(failure).get(0);
        assertEquals("error",result.kind); assertEquals("45000001",result.text);
    }

    @Test public void malformedProtobufOnlyReturnsLocalNumericError() {
        TranslationProtocol.Event error=protocol.events(new byte[]{0x22,(byte)0xff}).get(0);
        assertEquals("error",error.kind); assertEquals("-1",error.text);
    }

    @Test(expected=IllegalArgumentException.class) public void autoIsNotAnOfficialSourceLanguage() {
        new DoubaoProtocol("auto");
    }
}
