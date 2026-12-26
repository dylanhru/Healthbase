package app.openring.core.analysis;

/** Puts the ring's and the watch's value for one day together. NaN means that device has no value. */
public final class Combine {
    private Combine() {}

    /** The mean when both devices measured, else the one that did. */
    public static double average(double ring, double watch) {
        if (Double.isNaN(ring)) return watch;
        if (Double.isNaN(watch)) return ring;
        return (ring + watch) / 2;
    }

    /** Resting heart rate is never mixed: the ring's value, or the watch's while the ring has none within {@link #ALONE_DAYS} days. */
    public static double alone(double ring, double watch, boolean ringAround) {
        return ringAround || !Double.isNaN(ring) ? ring : watch;
    }

    public static final int ALONE_DAYS = 30;

    /** For counts such as steps: a device that was not worn counts too little, so the higher one is closer. */
    public static double highest(double ring, double watch) {
        if (Double.isNaN(ring)) return watch;
        if (Double.isNaN(watch)) return ring;
        return Math.max(ring, watch);
    }

    /**
     * Steps of a day. {@code ringOnly} are the ring's steps from quarter hours in which the watch recorded
     * nothing: they are added to the watch count, so time apart adds up and time together counts once.
     * NaN (times unknown): the higher count, never a sum.
     */
    public static double steps(double ring, double watch, double ringOnly) {
        if (Double.isNaN(watch) || Double.isNaN(ringOnly)) return highest(ring, watch);
        return watch + ringOnly;
    }

    /** True when both measured and they are further apart than the limit. */
    public static boolean differ(double ring, double watch, double limit) {
        return Math.abs(ring - watch) > limit;
    }

    /** Mean of the days that have a value, NaN when none has. */
    public static double mean(double[] days) {
        double sum = 0;
        int n = 0;
        for (double v : days) {
            if (Double.isNaN(v)) continue;
            sum += v;
            n++;
        }
        return n == 0 ? Double.NaN : sum / n;
    }
}
