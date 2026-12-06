package com.babeltower.app;

import java.io.ByteArrayOutputStream;

/** Streaming area-average resampler; preserves phase across AudioRecord reads. */
public final class PcmConverter {
    private final int sourceRate, targetRate;
    private int filled;
    private long sum;
    public PcmConverter(int sourceRate,int targetRate) {
        if(sourceRate<=0 || targetRate<=0) throw new IllegalArgumentException("Invalid sample rate");
        this.sourceRate=sourceRate; this.targetRate=targetRate;
    }
    public byte[] convert(short[] samples,int count) {
        if(count<0 || count>samples.length) throw new IllegalArgumentException("Invalid sample count");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream((int)((long)count*targetRate/sourceRate+1)*2);
        for(int i=0;i<count;i++) {
            int remaining=targetRate;
            while(remaining>0) {
                int take=Math.min(remaining,sourceRate-filled);
                sum+=(long)samples[i]*take; filled+=take; remaining-=take;
                if(filled==sourceRate) {
                    int value=(int)(sum/sourceRate);
                    bytes.write(value & 255); bytes.write((value >> 8)&255);
                    sum=0; filled=0;
                }
            }
        }
        return bytes.toByteArray();
    }
}
