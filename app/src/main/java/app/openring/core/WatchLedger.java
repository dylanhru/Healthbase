package app.openring.core;

import java.util.ArrayList;
import java.util.List;

/**
 * What came from the watch app, so an entry that is sent again (the answer got lost on the way) is never logged twice, and one
 * can be taken back later. Lines are "id|kind|key"; the key says which entry of that log it became.
 */
public final class WatchLedger {
    private WatchLedger() {}

    /** The service both apps know, for the encrypted Bluetooth connection between a paired watch and phone. */
    public static final String SERVICE = "7b1f6d3e-2c0a-4b57-9a41-6f0d5e8c1a27";
    /** Entries that are remembered; the watch keeps far fewer waiting. */
    static final int KEEP = 600;

    /** {kind, key} of an entry, or null when it never came. */
    public static String[] find(String log, String id) {
        for (String line : log.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length == 3 && p[0].equals(id)) return new String[] {p[1], p[2]};
        }
        return null;
    }

    public static String add(String log, String id, String kind, String key) {
        List<String> lines = new ArrayList<String>();
        for (String line : log.split("\n")) if (!line.isEmpty() && !line.startsWith(id + "|")) lines.add(line);
        lines.add(id + "|" + kind + "|" + key.replace('\n', ' '));
        return String.join("\n", lines.subList(Math.max(0, lines.size() - KEEP), lines.size()));
    }

    /** An id as the watch makes them; anything else is refused. */
    public static boolean valid(String id) {
        return id != null && id.matches("w[0-9]{10,17}");
    }

    /** Heart rates as "minute|bpm" lines: the new ones win, older than a day goes. {@code samples}: {epoch seconds, bpm}. */
    public static String heart(String log, List<long[]> samples, long now) {
        java.util.TreeMap<Long, Long> all = new java.util.TreeMap<Long, Long>();
        for (long[] s : heart(log)) all.put(s[0], s[1]);
        for (long[] s : samples) if (s[1] >= 25 && s[1] <= 240 && s[0] <= now + 120) all.put(s[0] / 60 * 60, s[1]);
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<Long, Long> e : all.tailMap(now - 86400).entrySet()) sb.append(sb.length() == 0 ? "" : "\n").append(e.getKey()).append('|').append(e.getValue());
        return sb.toString();
    }

    public static List<long[]> heart(String log) {
        List<long[]> out = new ArrayList<long[]>();
        for (String line : log.split("\n")) if (line.matches("\\d{1,12}\\|\\d{1,3}")) out.add(new long[] {Long.parseLong(line.substring(0, line.indexOf('|'))), Long.parseLong(line.substring(line.indexOf('|') + 1))});
        return out;
    }
}
