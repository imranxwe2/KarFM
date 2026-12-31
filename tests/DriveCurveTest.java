import app.karfm.DriveCurve;
import app.karfm.SignalMath;
import java.util.ArrayList;

public class DriveCurveTest {
    private static void check(boolean value,String message) {
        if(!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        double last=-1, lastVolume=0;
        for(int i=0;i<=20000;i++) {
            double speed=i/100.0;
            double intensity=DriveCurve.intensity(speed,DriveCurve.DEFAULT);
            double volume=DriveCurve.volume(speed);
            check(intensity>=last && intensity<=1,"intensity monotonic");
            check(volume>=lastVolume && volume<=1,"volume monotonic");
            last=intensity; lastVolume=volume;
        }
        check(Math.abs(DriveCurve.volume(0)-.85)<1e-9,"start");
        check(Math.abs(DriveCurve.volume(100)-.9)<1e-9,"100 km/h");
        check(DriveCurve.volume(120)==1 && DriveCurve.volume(200)==1,"cap");
        check(DriveCurve.intensity(100,DriveCurve.DEFAULT)==.95,"drop");
        check(DriveCurve.point(2,99,DriveCurve.DEFAULT)==95,"monotonic edit");
        check(DriveCurve.approach(0,1,.01)==.01,"slew");
        ArrayList<Double> clicks=new ArrayList<>();
        for(int i=0;i<2000;i++) clicks.add(i%10==0 ? 1.0 : 0.0);
        check(Math.abs(SignalMath.tempo(clicks)-120)<3,"tempo");
        System.out.println("Drive curve and tempo checks passed.");
    }
}
