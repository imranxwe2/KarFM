package app.karfm;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import org.json.*;
import java.io.IOException;
import java.nio.*;
import java.util.ArrayList;

/** Local, approximate signal analysis. No audio is written or uploaded. */
public final class TrackAnalysis {
    public double bpm = 120, beatOffset, duration, calm, build, drop;
    public boolean flat;
    public double[] bands = new double[3], notes = new double[3];
    public double[] sections = new double[0];
    public double bar() { return 240.0 / bpm; }
    public JSONObject json() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("v", 1); o.put("bpm", bpm); o.put("offset", beatOffset); o.put("duration", duration);
        o.put("calm", calm); o.put("build", build); o.put("drop", drop); o.put("flat", flat);
        o.put("bands", array(bands)); o.put("notes", array(notes)); o.put("sections", array(sections));
        return o;
    }
    private static JSONArray array(double[] a) throws JSONException {
        JSONArray r = new JSONArray(); for (double v : a) r.put(v); return r;
    }
    private static double[] read(JSONArray a) throws JSONException {
        double[] v = new double[a.length()]; for (int i=0;i<v.length;i++) v[i]=a.getDouble(i); return v;
    }
    public static TrackAnalysis from(JSONObject o) throws JSONException {
        if (o.getInt("v") != 1) throw new JSONException("Version");
        TrackAnalysis a = new TrackAnalysis();
        a.bpm=o.getDouble("bpm"); a.beatOffset=o.getDouble("offset"); a.duration=o.getDouble("duration");
        a.calm=o.getDouble("calm"); a.build=o.getDouble("build"); a.drop=o.getDouble("drop");
        a.flat=o.getBoolean("flat"); a.bands=read(o.getJSONArray("bands"));
        a.notes=read(o.getJSONArray("notes")); a.sections=read(o.getJSONArray("sections")); return a;
    }
    private static final class Features {
        int rate, channels, encoding = AudioFormat.ENCODING_PCM_16BIT;
        double low, mid, prevLow, prevMid, prevHigh, lowAlpha, midAlpha;
        final double[] values = new double[3];
        final double[] energy = new double[3], crossings = new double[3], previous = new double[3];
        final double[] totalEnergy = new double[3], totalCross = new double[3];
        final ArrayList<Double> frames = new ArrayList<>(), onsets = new ArrayList<>();
        int count; long samples;
        void format(MediaFormat f) {
            rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            lowAlpha=1-Math.exp(-2*Math.PI*180/rate);
            midAlpha=1-Math.exp(-2*Math.PI*2200/rate);
            if (f.containsKey(MediaFormat.KEY_PCM_ENCODING))
                encoding=f.getInteger(MediaFormat.KEY_PCM_ENCODING);
            if(encoding!=AudioFormat.ENCODING_PCM_16BIT && encoding!=AudioFormat.ENCODING_PCM_FLOAT)
                throw new IllegalArgumentException("Unsupported PCM encoding");
        }
        void sample(double x) {
            // Two one-pole crossovers give approximate low, mid and high energy.
            low += lowAlpha*(x-low);
            mid += midAlpha*(x-mid);
            double[] b = values; b[0]=low; b[1]=mid-low; b[2]=x-mid;
            for (int i=0;i<3;i++) {
                energy[i]+=b[i]*b[i]; totalEnergy[i]+=b[i]*b[i];
                if ((b[i]>=0) != (previous[i]>=0)) { crossings[i]++; totalCross[i]++; }
                previous[i]=b[i];
            }
            samples++; count++;
            if (count >= Math.max(1, rate/20)) flush();
        }
        void flush() {
            if (count == 0) return;
            double l=Math.sqrt(energy[0]/count), m=Math.sqrt(energy[1]/count), h=Math.sqrt(energy[2]/count);
            frames.add(Math.sqrt(l*l+m*m+h*h));
            onsets.add(Math.max(0,l-prevLow)+Math.max(0,m-prevMid)+Math.max(0,h-prevHigh));
            prevLow=l; prevMid=m; prevHigh=h;
            for(int i=0;i<3;i++) { energy[i]=0; crossings[i]=0; } count=0;
        }
    }
    public static TrackAnalysis analyze(Context context, Uri uri) throws Exception {
        MediaExtractor ex=new MediaExtractor(); MediaCodec codec=null;
        try {
            ex.setDataSource(context, uri, null);
            MediaFormat format=null;
            for(int i=0;i<ex.getTrackCount();i++) {
                MediaFormat f=ex.getTrackFormat(i);
                if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    ex.selectTrack(i); format=f; break;
                }
            }
            if(format==null) throw new IOException("No audio track");
            codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format,null,null,0); codec.start();
            Features f=new Features(); f.format(format);
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo(); boolean inputDone=false, outputDone=false;
            int idle=0;
            while(!outputDone) {
                if(Thread.currentThread().isInterrupted()) throw new InterruptedException();
                boolean work=false;
                if(!inputDone) {
                    int n=codec.dequeueInputBuffer(10000);
                    if(n>=0) {
                        ByteBuffer b=codec.getInputBuffer(n); int size=ex.readSampleData(b,0);
                        if(size<0) { codec.queueInputBuffer(n,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone=true; }
                        else { codec.queueInputBuffer(n,0,size,ex.getSampleTime(),0); ex.advance(); }
                        work=true;
                    }
                }
                int n=codec.dequeueOutputBuffer(info,10000);
                if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { f.format(codec.getOutputFormat()); work=true; }
                else if(n>=0) {
                    ByteBuffer b=codec.getOutputBuffer(n);
                    if(b!=null && info.size>0) {
                        b.position(info.offset); b.limit(info.offset+info.size); b.order(ByteOrder.LITTLE_ENDIAN);
                        int bytes=f.encoding==AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2;
                        while(b.remaining()>=bytes*f.channels) {
                            double x=0;
                            for(int ch=0;ch<f.channels;ch++)
                                x+=bytes==4 ? b.getFloat() : b.getShort()/32768.0;
                            f.sample(x/f.channels);
                        }
                    }
                    outputDone=(info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    codec.releaseOutputBuffer(n,false); work=true;
                }
                if(work) idle=0; else if(++idle>1000) throw new IOException("Decoder stalled");
            }
            f.flush();
            if(f.frames.size()<100 || f.rate<=0) throw new IOException("Audio too short");
            return summarize(f);
        } finally {
            if(codec!=null) { try { codec.stop(); } catch(Exception ignored) {} codec.release(); }
            ex.release();
        }
    }
    private static TrackAnalysis summarize(Features f) {
        TrackAnalysis a=new TrackAnalysis(); int size=f.frames.size();
        a.duration=size*.05;
        a.bpm=SignalMath.tempo(f.onsets);
        double period=60/a.bpm, bestPhase=-1;
        for(int k=0;k<40;k++) {
            double phase=period*k/40, sum=0;
            for(int i=0;i<size;i++) {
                double angle=2*Math.PI*(i*.05-phase)/period;
                sum+=f.onsets.get(i)*Math.cos(angle);
            }
            if(sum>bestPhase) { bestPhase=sum; a.beatOffset=phase; }
        }
        for(int i=0;i<3;i++) {
            a.bands[i]=Math.sqrt(f.totalEnergy[i]/Math.max(1,f.samples));
            double hz=f.totalCross[i]*f.rate/(2.0*Math.max(1,f.samples));
            // Zero-crossing pitch proxy, expressed as a MIDI note number.
            a.notes[i]=hz>0 ? 69+12*Math.log(hz/440)/Math.log(2) : 0;
        }
        double bar=a.bar(), section=4*bar;
        int count=Math.max(1,(int)Math.ceil(a.duration/section));
        a.sections=new double[count];
        double max=0,min=Double.MAX_VALUE;
        for(int s=0;s<count;s++) {
            int from=(int)(s*section*20), end=Math.min(size,(int)((s+1)*section*20));
            double sum=0; for(int i=from;i<end;i++) sum+=f.frames.get(i);
            double e=sum/Math.max(1,end-from); a.sections[s]=e;
            if(end-from>20) { max=Math.max(max,e); min=Math.min(min,e); }
        }
        int hi=0,lo=0,build=0; double rise=-Double.MAX_VALUE;
        for(int i=0;i<count;i++) {
            if(a.sections[i]>a.sections[hi]) hi=i;
            if(a.sections[i]<a.sections[lo] && a.sections[i]>max*.08) lo=i;
            if(i>0 && a.sections[i]-a.sections[i-1]>rise) {
                rise=a.sections[i]-a.sections[i-1]; build=i-1;
            }
        }
        a.flat=count<2 || max<.0001 || (max-min)/max<.18;
        a.calm=align(lo*section,a.beatOffset,bar);
        a.build=align(build*section,a.beatOffset,bar);
        a.drop=align(hi*section,a.beatOffset,bar);
        return a;
    }
    private static double align(double t,double offset,double bar) {
        return Math.max(0,offset+Math.ceil((t-offset)/bar)*bar);
    }
}
