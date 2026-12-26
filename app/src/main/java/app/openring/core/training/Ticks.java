package app.openring.core.training;

import java.util.Map;
import java.util.TreeMap;

/**
 * Warm-up drills ticked off on one day, the same on the phone and in Healthbase. For each drill the newest
 * tick or untick wins. The same rules as Healthbase's ticks.py. File: day,drill,done,at (at in unix seconds).
 */
public final class Ticks {
    private Ticks() {}

    /** {done, at} by drill for this day; other days and damaged rows are left out. */
    public static Map<String, long[]> parse(String csv, String day) {
        Map<String, long[]> out = new TreeMap<String, long[]>();
        if (csv == null) return out;
        for (String line : csv.split("\\r?\\n")) {
            if (!line.matches("[0-9-]{10},[a-z0-9-]{1,30},[01],\\d{1,12}")) continue;
            String[] p = line.split(",");
            if (p[0].equals(day)) out.put(p[1], new long[] {Long.parseLong(p[2]), Long.parseLong(p[3])});
        }
        return out;
    }

    public static String toCsv(Map<String, long[]> ticks, String day) {
        StringBuilder sb = new StringBuilder("day,drill,done,at\n");
        for (Map.Entry<String, long[]> e : new TreeMap<String, long[]>(ticks).entrySet()) {
            sb.append(day).append(',').append(e.getKey()).append(',').append(e.getValue()[0]).append(',').append(e.getValue()[1]).append('\n');
        }
        return sb.toString();
    }

    /** Takes over what is newer, never dated later than now. True when something changed. */
    public static boolean merge(Map<String, long[]> mine, Map<String, long[]> theirs, long now) {
        boolean changed = false;
        for (Map.Entry<String, long[]> e : theirs.entrySet()) {
            long[] was = mine.get(e.getKey()), v = {e.getValue()[0], Math.min(e.getValue()[1], now)};
            if (was != null && v[1] <= was[1]) continue;
            mine.put(e.getKey(), v);
            changed = true;
        }
        return changed;
    }
}
