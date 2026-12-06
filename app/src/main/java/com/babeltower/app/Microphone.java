package com.babeltower.app;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Process;

/** A single-use foreground microphone. No audio is persisted. */
final class Microphone {
    interface Listener { void audio(byte[] pcm,int level); void failed(String message); void stopped(); }
    private final Object lock=new Object();
    private volatile boolean running,draining;
    private AudioRecord record;
    void start(int targetRate,int chunkMillis,Listener listener) {
        running=true;
        new Thread(() -> capture(targetRate,chunkMillis,listener),"babel-microphone").start();
    }
    private void capture(int targetRate,int chunkMillis,Listener listener) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        AudioRecord local=null;
        try {
            int chosen=0;
            captureFormat:
            for(int source:new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION,MediaRecorder.AudioSource.MIC}) {
              for(int rate:new int[]{targetRate,48000,44100,16000}) {
                if(!running) return;
                int minimum=AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(minimum<=0) continue;
                AudioRecord candidate;
                try { candidate=new AudioRecord(source,rate,
                    AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(minimum,rate)); }
                catch(IllegalArgumentException e) { continue; }
                boolean selected=false;
                try {
                    if(candidate.getState()==AudioRecord.STATE_INITIALIZED) {
                        synchronized(lock) {
                            if(!running) return;
                            candidate.startRecording();
                            if(candidate.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING) {
                                local=candidate; record=local; chosen=rate; selected=true;
                            }
                        }
                        if(selected) break captureFormat;
                    }
                } catch(IllegalStateException ignored) {
                    // Some firmware initializes an unsupported format but cannot start it.
                } finally { if(!selected) candidate.release(); }
              }
            }
            if(local==null) throw new IllegalStateException("此设备无法初始化单声道麦克风");
            if(local.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("麦克风被其他应用占用");
            PcmConverter converter=new PcmConverter(chosen,targetRate);
            short[] samples=new short[chosen*chunkMillis/1000]; // Preserve silence and wall-clock timing.
            while(running) {
                int read=local.read(samples,0,samples.length,AudioRecord.READ_BLOCKING);
                if(!running && !draining) break;
                if(read<0 && !running) break;
                if(read<0) throw new IllegalStateException("麦克风读取失败，请关闭其他录音应用后重试");
                if(read==0) continue;
                if(android.os.Build.VERSION.SDK_INT>=29) {
                    android.media.AudioRecordingConfiguration config=local.getActiveRecordingConfiguration();
                    if(config!=null && config.isClientSilenced()) {
                        if(running) listener.failed("系统已将麦克风静音，请检查麦克风开关、应用权限或其他录音应用");
                        return;
                    }
                }
                double energy=0; for(int i=0;i<read;i++) energy+=(double)samples[i]*samples[i];
                double rms=Math.sqrt(energy/read);
                int level=rms<1?0:(int)Math.max(0,Math.min(100,(20*Math.log10(rms/32768.0)+60)*2));
                byte[] pcm=converter.convert(samples,read);
                if((running || draining) && pcm.length>0) listener.audio(pcm,level);
            }
        } catch(SecurityException e) {
            if(running) listener.failed("麦克风权限不可用，请在系统设置中授权");
        } catch(Exception e) {
            if(running) listener.failed("麦克风不可用，请关闭其他录音应用并检查系统权限");
        } finally {
            synchronized(lock) {
                record=null;
                if(local!=null) { try { local.stop(); } catch(IllegalStateException ignored) {} local.release(); }
                running=false;
            }
            listener.stopped(); // FIFO after the final audio callback, even for a partial read.
        }
    }
    void stop(boolean drain) {
        draining=drain;
        running=false;
        synchronized(lock) { if(record!=null) try { record.stop(); } catch(IllegalStateException ignored) {} }
    }
}
