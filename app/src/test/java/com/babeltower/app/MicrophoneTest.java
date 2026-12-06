package com.babeltower.app;

import android.media.MediaRecorder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioRecord;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Synthetic PCM through Android's simulated AudioRecord; never opens a physical microphone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class MicrophoneTest {
    @Test public void speechInputProducesPcmAndStopsWithoutSendingExtraChunks() throws Exception {
        Microphone mic=new Microphone();
        CountDownLatch stopped=new CountDownLatch(1);
        AtomicReference<String> error=new AtomicReference<>();
        AtomicReference<byte[]> audio=new AtomicReference<>();
        AtomicInteger source=new AtomicInteger(-1),level=new AtomicInteger(),calls=new AtomicInteger();
        ShadowAudioRecord.setSourceProvider(record -> {
            source.set(record.getAudioSource());
            return new ShadowAudioRecord.AudioRecordSource() {
                @Override public int readInShortArray(short[] samples,int offset,int count,boolean blocking) {
                    Arrays.fill(samples,offset,offset+count,(short)1000); return count;
                }
            };
        });
        try {
            mic.start(16000,80,new Microphone.Listener() {
                public void audio(byte[] pcm,int value) {
                    calls.incrementAndGet(); audio.set(pcm); level.set(value); mic.stop(false);
                }
                public void failed(String message) { error.set(message); }
                public void stopped() { stopped.countDown(); }
            });
            assertTrue(stopped.await(5,TimeUnit.SECONDS));
            assertNull(error.get());
            assertEquals(MediaRecorder.AudioSource.VOICE_RECOGNITION,source.get());
            assertEquals(1,calls.get());
            assertEquals(2560,audio.get().length);
            assertEquals((byte)0xe8,audio.get()[0]); assertEquals((byte)3,audio.get()[1]);
            assertTrue(level.get()>5);
        } finally { mic.stop(false); ShadowAudioRecord.clearSource(); }
    }
}
