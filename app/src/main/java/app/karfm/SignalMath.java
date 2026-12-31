package app.karfm;

import java.util.List;

/** Tempo estimation from 50 ms onset frames. */
public final class SignalMath {
    private SignalMath() {}
    private static double correlation(List<Double> x, int lag, double mean) {
        double cross=0, a=0, b=0;
        for(int i=lag;i<x.size();i++) {
            double u=x.get(i)-mean, v=x.get(i-lag)-mean;
            cross+=u*v; a+=u*u; b+=v*v;
        }
        return a*b<1e-16 ? 0 : cross/Math.sqrt(a*b);
    }
    public static double tempo(List<Double> onsets) {
        if(onsets.size()<100) return 120;
        double mean=0; for(double v:onsets) mean+=v; mean/=onsets.size();
        double[] scores=new double[22]; int best=7;
        for(int lag=7;lag<=20;lag++) {
            double bpm=1200.0/lag;
            scores[lag]=correlation(onsets,lag,mean)+.5*correlation(onsets,2*lag,mean)
                +.25*correlation(onsets,3*lag,mean)-.12*Math.abs(Math.log(bpm/115)/Math.log(2));
            if(scores[lag]>scores[best] || lag==7) best=lag;
        }
        double refined=best;
        if(best>7 && best<20) {
            double a=scores[best-1], b=scores[best], c=scores[best+1], den=a-2*b+c;
            if(Math.abs(den)>1e-9) refined+=Math.max(-.5,Math.min(.5,.5*(a-c)/den));
        }
        return 1200/refined;
    }
}
