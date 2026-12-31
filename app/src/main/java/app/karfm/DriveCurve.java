package app.karfm;

/** Continuous controls. The 5 km/h marks are display ticks only. */
public final class DriveCurve {
    public static final int[] SPEED = {0, 25, 55, 100, 120};
    public static final int[] DEFAULT = {0, 20, 50, 95, 100};
    private DriveCurve() {}
    public static double clamp(double n, double lo, double hi) {
        return Double.isFinite(n) ? Math.max(lo, Math.min(hi, n)) : lo;
    }
    public static double intensity(double speed, int[] points) {
        double s = clamp(speed, 0, 120);
        for (int i = 1; i < SPEED.length; i++) {
            if (s <= SPEED[i]) {
                double f = (s - SPEED[i-1]) / (SPEED[i] - SPEED[i-1]);
                return (points[i-1] + f * (points[i] - points[i-1])) / 100.0;
            }
        }
        return points[4] / 100.0;
    }
    public static int point(int index, int value, int[] points) {
        return Math.max(index == 0 ? 0 : points[index-1],
            Math.min(index == 4 ? 100 : points[index+1], value));
    }
    public static double volume(double speed) {
        double s = clamp(speed, 0, 120);
        return s <= 100 ? .85 + .05 * s / 100 : .90 + .10 * (s - 100) / 20;
    }
    public static double approach(double current, double target, double maxDelta) {
        return current + Math.max(-maxDelta, Math.min(maxDelta, target - current));
    }
    public static int zone(double intensity) {
        return intensity < .20 ? 0 : intensity < .50 ? 1 : intensity < .95 ? 2 : 3;
    }
}
