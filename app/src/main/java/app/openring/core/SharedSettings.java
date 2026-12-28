package app.openring.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Settings that are the same on the phone and in Healthbase on the Mac. Each value carries the time it was changed
 * (unix seconds) and the newest change wins. The file is JSON: {"age": [41, 1766700000], ...}. The
 * same rules as Healthbase's settings.py.
 */
public final class SharedSettings {
    private SharedSettings() {}

    /** Name, smallest and largest value. */
    private static final Map<String, int[]> KEYS = new LinkedHashMap<String, int[]>();
    static {
        KEYS.put("age", new int[] {10, 100});
        KEYS.put("sex", new int[] {0, 2});
        KEYS.put("height", new int[] {100, 230});
        KEYS.put("kcal", new int[] {0, 3000});
        KEYS.put("screen_goal", new int[] {0, 1440});
        KEYS.put("sleep_sounds", new int[] {0, 1});
        KEYS.put("screen_awake", new int[] {0, 1});
        KEYS.put("goal", new int[] {0, 4});
        KEYS.put("low_bp", new int[] {0, 1});
        KEYS.put("bed_lead", new int[] {0, 120}); // minutes from the bedtime reminder to the bedtime goal
        // the day marked as without training, without more caffeine, or with a nap, as days since 1970
        KEYS.put("rest_day", new int[] {0, 60000});
        KEYS.put("no_coffee", new int[] {0, 60000});
        KEYS.put("napped", new int[] {0, 60000});
        for (String[] s : WatchSettings.ALL) KEYS.put(s[0], new int[] {Integer.parseInt(s[4]), Integer.parseInt(s[5])});
    }
    private static final Pattern PAIR = Pattern.compile("\"(\\w+)\"\\s*:\\s*\\[\\s*(\\d{1,6})\\s*,\\s*(\\d{1,12})(?:\\.\\d+)?\\s*\\]");

    /** {value, changed at} by name; unknown names and values out of range are left out. */
    public static Map<String, long[]> parse(String json) {
        Map<String, long[]> out = new TreeMap<String, long[]>();
        if (json == null) return out;
        Matcher m = PAIR.matcher(json);
        while (m.find()) {
            int[] range = KEYS.get(m.group(1));
            long v = Long.parseLong(m.group(2));
            if (range != null && v >= range[0] && v <= range[1]) out.put(m.group(1), new long[] {v, Long.parseLong(m.group(3))});
        }
        return out;
    }

    public static String toJson(Map<String, long[]> state) {
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, long[]> e : new TreeMap<String, long[]>(state).entrySet()) {
            if (sb.length() > 1) sb.append(", ");
            sb.append('"').append(e.getKey()).append("\": [").append(e.getValue()[0]).append(", ").append(e.getValue()[1]).append(']');
        }
        return sb.append('}').toString();
    }

    /** What is set now with its times: a value that differs from the noted one was changed just now. */
    public static Map<String, long[]> note(Map<String, long[]> noted, Map<String, Integer> now, long at) {
        Map<String, long[]> out = new TreeMap<String, long[]>();
        for (Map.Entry<String, Integer> e : now.entrySet()) {
            long[] was = noted.get(e.getKey());
            out.put(e.getKey(), was == null ? new long[] {e.getValue(), 1} : was[0] == e.getValue() ? was : new long[] {e.getValue(), at});
        }
        return out;
    }

    /** The other side's newer values, never dated later than now; empty when there are none. */
    public static Map<String, long[]> newer(Map<String, long[]> mine, Map<String, long[]> theirs, long now) {
        Map<String, long[]> out = new TreeMap<String, long[]>();
        for (Map.Entry<String, long[]> e : theirs.entrySet()) {
            long[] was = mine.get(e.getKey()), v = {e.getValue()[0], Math.min(e.getValue()[1], now)};
            if (was == null || v[1] > was[1]) out.put(e.getKey(), v);
        }
        return out;
    }
}
