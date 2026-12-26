import app.karfm.VolumeCurve;

public class VolumeCurveTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        int[] p = VolumeCurve.DEFAULTS.clone();
        check(VolumeCurve.boost(0, p) == 0, "stationary");
        check(VolumeCurve.boost(30, p) == 5, "control point");
        check(VolumeCurve.boost(45, p) == 8.5, "interpolation");
        check(VolumeCurve.boost(200, p) == 28, "upper bound");
        check(VolumeCurve.clampPoint(2, 40, p) == 20, "upper neighbor");
        check(VolumeCurve.clampPoint(2, 0, p) == 5, "lower neighbor");
        check(VolumeCurve.clampPoint(4, 100, p) == 40, "maximum boost");
        check(VolumeCurve.target(0, 15, 40, 85) == 0, "mute stays muted");
        check(VolumeCurve.target(10, 15, 40, 85) == 12, "automatic ceiling");
        check(VolumeCurve.target(14, 15, 40, 85) == 14, "manual base preserved");
        check(VolumeCurve.target(60, 100, 20, 85) == 80, "gain mode");
        check(VolumeCurve.target(95, 100, 40, 100) == 100, "device maximum");
        check(VolumeCurve.boost(Double.NaN, p) == 0, "invalid speed");
        check(VolumeCurve.target(50, 100, Double.POSITIVE_INFINITY, 100) == 50, "invalid boost");
        for (int max = 1; max <= 100; max++) {
            for (int base = 0; base <= max; base++) {
                for (int ceiling = 0; ceiling <= 100; ceiling += 5) {
                    int previous = base;
                    for (int boost = 0; boost <= 40; boost++) {
                        int target = VolumeCurve.target(base, max, boost, ceiling);
                        check(target >= base && target <= max, "volume bounds");
                        check(target >= previous, "monotonic boost");
                        check(target <= Math.max(base, (int)Math.floor(max * ceiling / 100.0)), "ceiling bound");
                        previous = target;
                    }
                }
            }
        }
        System.out.println("VolumeCurve tests passed");
    }
}
