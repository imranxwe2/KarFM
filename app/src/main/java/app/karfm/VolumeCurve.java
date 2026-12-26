package app.karfm;

/** Percent of the device's media-volume range added at each speed. */
public final class VolumeCurve {
    public static final int[] SPEEDS = {0, 30, 60, 90, 120};
    public static final int MAX_BOOST = 40;
    public static final int[] DEFAULTS = {0, 5, 12, 20, 28};
    private VolumeCurve() {}
    public static double boost(double speed, int[] points) {
        if (!Double.isFinite(speed)) return 0;
        if (speed <= 0) return points[0];
        for (int i = 1; i < SPEEDS.length; i++) {
            if (speed <= SPEEDS[i]) {
                double fraction = (speed - SPEEDS[i - 1]) / (SPEEDS[i] - SPEEDS[i - 1]);
                return points[i - 1] + fraction * (points[i] - points[i - 1]);
            }
        }
        return points[points.length - 1];
    }
    public static int clampPoint(int index, int value, int[] points) {
        int low = index == 0 ? 0 : points[index - 1];
        int high = index == points.length - 1 ? MAX_BOOST : points[index + 1];
        return Math.max(low, Math.min(high, value));
    }
    /** The ceiling limits automatic boosts without lowering the user's manual base. */
    public static int target(int base, int maximum, double boostPercent, int ceilingPercent) {
        if (base <= 0 || maximum <= 0) return 0;
        if (!Double.isFinite(boostPercent)) boostPercent = 0;
        int ceiling = (int)Math.floor(maximum * Math.max(0, Math.min(100, ceilingPercent)) / 100.0);
        int limit = Math.max(base, ceiling);
        int boost = (int)Math.round(maximum * Math.max(0, Math.min(MAX_BOOST, boostPercent)) / 100.0);
        return Math.min(maximum, Math.min(limit, base + boost));
    }
}
