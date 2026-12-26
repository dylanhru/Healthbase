package app.openring.core.analysis;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Caffeine logs as lines "epochSeconds|mg|note": reading Healthbase's file and putting two logs together. */
public final class CaffeineLog {
    private CaffeineLog() {}

    /** Marks drinks that were logged in Healthbase. */
    public static final String TAG = " (Mac)";

    /** Healthbase's file (ts,mg,note) as log lines; damaged rows are skipped. Null when it is not that file. */
    public static String fromCsv(String csv, ZoneId z) {
        if (csv == null || !csv.startsWith("ts,mg,note")) return null;
        StringBuilder sb = new StringBuilder();
        for (String row : csv.split("\\r?\\n")) {
            String[] p = row.split(",", 3);
            if (p.length < 2) continue;
            try {
                long at = LocalDateTime.parse(p[0]).atZone(z).toEpochSecond();
                int mg = (int) Math.round(Double.parseDouble(p[1]));
                if (mg <= 0 || mg > 1000) continue;
                String note = p.length > 2 ? p[2].replace('|', ' ').trim() : "";
                sb.append(sb.length() == 0 ? "" : "\n").append(at).append('|').append(mg).append('|').append(note.isEmpty() ? "Caffeine" : note).append(TAG);
            } catch (DateTimeException | NumberFormatException e) {
                // the heading or a damaged row
            }
        }
        return sb.toString();
    }

    /** Both logs as one, oldest first. */
    public static String merge(String a, String b) {
        List<String> lines = new ArrayList<String>();
        for (String line : (a + "\n" + b).split("\n")) if (line.matches("\\d{1,12}\\|\\d{1,6}(\\|.*)?")) lines.add(line);
        Collections.sort(lines, new Comparator<String>() {
            @Override
            public int compare(String x, String y) {
                return Long.compare(at(x), at(y));
            }
        });
        StringBuilder sb = new StringBuilder();
        for (String line : lines) sb.append(sb.length() == 0 ? "" : "\n").append(line);
        return sb.toString();
    }

    private static long at(String line) {
        return Long.parseLong(line.substring(0, line.indexOf('|')));
    }
}
