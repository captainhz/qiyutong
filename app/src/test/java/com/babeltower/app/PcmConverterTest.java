package com.babeltower.app;

import org.junit.Test;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import static org.junit.Assert.*;

public class PcmConverterTest {
    @Test public void identicalRatePreservesSignedLittleEndianSamples() {
        byte[] pcm=new PcmConverter(24000,24000).convert(new short[]{0,1,-1,32767,-32768},5);
        assertArrayEquals(new byte[]{0,0,1,0,-1,-1,-1,127,0,-128},pcm);
    }
    @Test public void downsamplingAveragesWithoutIntegerOverflow() {
        byte[] pcm=new PcmConverter(48000,16000).convert(new short[]{30000,30000,30000,-30000,-30000,-30000},6);
        assertArrayEquals(new byte[]{48,117,-48,-118},pcm);
    }
    @Test public void frameLengthsMatchBothProviders() {
        short[] samples=new short[9600];
        assertEquals(9600,new PcmConverter(48000,24000).convert(samples,9600).length);
        assertEquals(3200,new PcmConverter(48000,16000).convert(samples,4800).length);
    }
    @Test public void fragmentedReadsAreIdenticalToContinuousConversion() throws Exception {
        short[] samples=new short[4410]; for(int i=0;i<samples.length;i++) samples[i]=(short)(Math.sin(i*.07)*30000);
        byte[] all=new PcmConverter(44100,24000).convert(samples,samples.length);
        PcmConverter streaming=new PcmConverter(44100,24000); ByteArrayOutputStream parts=new ByteArrayOutputStream();
        for(int start=0;start<samples.length;start+=137) {
            short[] part=Arrays.copyOfRange(samples,start,Math.min(samples.length,start+137)); parts.write(streaming.convert(part,part.length));
        }
        assertEquals(4800,all.length); assertArrayEquals(all,parts.toByteArray());
    }
    @Test public void upsamplingFallbackPreservesDuration() { assertEquals(4800,new PcmConverter(16000,24000).convert(new short[1600],1600).length); }
    @Test public void silenceIsNotDropped() { assertArrayEquals(new byte[9600],new PcmConverter(24000,24000).convert(new short[4800],4800)); }
    @Test(expected=IllegalArgumentException.class) public void invalidRatesRejected() { new PcmConverter(0,16000); }
    @Test(expected=IllegalArgumentException.class) public void invalidCountsRejected() { new PcmConverter(24000,24000).convert(new short[2],3); }
}
