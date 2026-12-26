package app.openring.core.analysis;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Stress as two separate readings: how the day feels (one tap) and what the body shows at night. No wearable
 * measures stress itself, and in studies the two often disagree, so they are never mixed into one score. The
 * same rules as Healthbase's stress.py. Entries are {unix seconds, level 1 to 5}.
 */
public final class Stress {
    private Stress() {}

    public static final String[] LEVELS = {"Calm", "Fine", "Tense", "Stressed", "Overwhelmed"};
    /** Day summary fields, their names, and what a raised one is called. HRV means more load when it is lower. */
    public static final String[] FIELDS = {"hrv", "rhr", "breath", "temp_dev"};
    public static final String[] NAMES = {"Heart rate variability", "Resting heart rate", "Breathing rate", "Skin temperature"};
    public static final String[] RAISED = {"lower than usual", "higher than usual", "higher than usual", "warmer than usual"};
    /** Nights the usual is made of, nights it needs, and how far from it counts as raised (about one night in six). */
    public static final int WINDOW = 28, MIN_NIGHTS = 7;
    public static final double LIMIT = 1;
    public static final int HIGH = 4, NEED = 3;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** How far a night is from the median of the nights before it, in robust standard deviations; NaN below 7 nights. */
    public static double distance(double[] before, double value) {
        if (Double.isNaN(value) || Stats.countFinite(before) < MIN_NIGHTS) return Double.NaN;
        double usual = Stats.median(before);
        double[] off = new double[before.length];
        for (int i = 0; i < off.length; i++) off[i] = Math.abs(before[i] - usual);
        return Math.max(-4, Math.min(4, (value - usual) / (1.4826 * Math.max(1e-6, Stats.median(off)))));
    }

    /** Positive when it means more load on the body. */
    public static double load(int field, double distance) {
        return field == 0 ? -distance : distance;
    }

    /** Raised signals of a night, -1 when none is known. */
    public static int raised(double[] load) {
        int n = -1;
        for (double v : load) if (!Double.isNaN(v)) n = Math.max(n, 0) + (v >= LIMIT ? 1 : 0);
        return n;
    }

    /** {@code felt}: today's level, 0 without an answer. {@code signs}: raised signals last night, -1 without a night. */
    public static String advice(int felt, int signs) {
        if (felt == 0) return "Tap how today feels. One answer a day at about the same time, for example after dinner, is enough to see a pattern.";
        if (signs < 0) {
            return (felt >= HIGH ? "Take ten minutes for slow breathing, about six breaths a minute. " : "") + "Your body's side needs a night with the ring or the watch on.";
        }
        if (felt >= HIGH && signs >= 2) return "You feel it and your body shows it. Swap hard training for a walk today, stop caffeine at midday and protect tonight's bedtime.";
        if (felt >= HIGH) {
            return "You feel stressed, but your body still recovers at night. Take ten minutes for slow breathing, about six breaths a minute, and write down the one thing that weighs most.";
        }
        if (signs >= 2) {
            return "You do not feel stressed, but your body worked harder than usual last night. An illness on its way, alcohol, a late meal or hard training are common causes. Take it easier today.";
        }
        if (felt == 3 || signs == 1) return "Nothing big stands out. A tense day or one raised signal is normal, so watch the week instead of today.";
        return "Both sides are calm. This is a good day for something demanding.";
    }

    /** Mean of a daily value on stressful days and on the others; null below three of each. */
    public static double[] compare(Map<LocalDate, Integer> felt, Map<LocalDate, Double> values) {
        double[] sum = new double[2];
        int[] n = new int[2];
        for (Map.Entry<LocalDate, Integer> e : felt.entrySet()) {
            Double v = values.get(e.getKey());
            if (v == null || Double.isNaN(v)) continue;
            int i = e.getValue() >= HIGH ? 0 : 1;
            sum[i] += v;
            n[i]++;
        }
        return Math.min(n[0], n[1]) < NEED ? null : new double[] {sum[0] / n[0], sum[1] / n[1]};
    }

    /** Level per day; the last answer of a day counts. {@code log} is oldest first. */
    public static Map<LocalDate, Integer> daily(List<long[]> log, ZoneId z) {
        Map<LocalDate, Integer> out = new HashMap<LocalDate, Integer>();
        for (long[] e : log) out.put(Instant.ofEpochSecond(e[0]).atZone(z).toLocalDate(), (int) e[1]);
        return out;
    }

    public static String toCsv(List<long[]> log, ZoneId z) {
        StringBuilder sb = new StringBuilder("ts,level\n");
        for (long[] e : log) sb.append(STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochSecond(e[0]), z))).append(',').append(e[1]).append('\n');
        return sb.toString();
    }

    /** Damaged rows are left out. */
    public static List<long[]> fromCsv(String csv, ZoneId z) {
        List<long[]> out = new ArrayList<long[]>();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            if (p.length != 2 || !p[1].matches("[1-5]")) continue;
            try {
                out.add(new long[] {LocalDateTime.parse(p[0]).atZone(z).toEpochSecond(), Long.parseLong(p[1])});
            } catch (java.time.DateTimeException e) {
                // a damaged time: leave the row out
            }
        }
        return out;
    }

    /** The values before index {@code i}, at most {@link #WINDOW}. */
    public static double[] before(double[] series, int i) {
        return Arrays.copyOfRange(series, Math.max(0, i - WINDOW), i);
    }
}
