package app.karfm;

import android.media.*;

/** A short, locally synthesized noise accent. No audio assets are bundled. */
final class Percussion {
    private AudioTrack track;
    private boolean unavailable;
    void hit(float level) {
        if(unavailable || level<=0) return;
        try {
            if(track==null) {
                int rate=44100, length=2205;
                short[] pcm=new short[length]; long seed=731;
                double low=0;
                for(int i=0;i<length;i++) {
                    seed=(1664525*seed+1013904223)&0xffffffffL;
                    double noise=(seed/2147483648.0)-1;
                    low+=.18*(noise-low);
                    double env=Math.min(1,i/100.0)*Math.exp(-i/420.0)*Math.min(1,(length-i)/180.0);
                    pcm[i]=(short)(20000*(noise-low)*env);
                }
                track=new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(length*2).build();
                if(track.write(pcm,0,pcm.length)!=pcm.length) throw new IllegalStateException();
            }
            track.stop(); track.setPlaybackHeadPosition(0);
            track.setVolume(Math.max(0,Math.min(.04f,level))); track.play();
        } catch(RuntimeException ex) { close(); unavailable=true; }
    }
    void close() {
        if(track!=null) { try { track.release(); } catch(RuntimeException ignored) {} track=null; }
    }
}
