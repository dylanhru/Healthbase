package app.openring.core.analysis;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    // ------------------------------------------------- drinks named in food notes

    /** Marks drinks that were read from a food note. */
    public static final String FROM_FOOD = " (from Food)";
    /** Caffeine for one serve in mg, estimates. The first name that fits wins. The same list as in Healthbase's caffeine.py: change both together. */
    private static final String[] NAMES = {
            "pre workout", "preworkout", "coffee cake", "coffee bean", "hot chocolate", "long black", "cold brew", "americano", "flat white",
            "iced latte", "iced coffee", "instant coffee", "filter coffee", "cappuccino", "macchiato", "piccolo", "espresso", "latte",
            "mocha", "coffee", "peppermint tea", "chamomile tea", "ginger tea", "herbal tea", "rooibos tea", "fruit tea", "green tea",
            "iced tea", "matcha", "chai", "tea", "red bull", "monster energy", "energy drink", "coca cola", "coke",
            "cola", "pepsi"};
    private static final int[] MG = {272, 272, 0, 0, 5, 126, 126, 126, 126, 126, 126, 80, 120, 126, 63, 63, 63, 126, 126, 80, 0, 0, 0, 0, 0, 0, 30, 25, 60, 50, 50, 80, 160, 80, 35, 35, 35, 35};
    private static final Pattern DRINK = Pattern.compile("\\b(?:(no|without|decaf|two|three|four|[234]) )?(?:x )?(?:(double|large|triple) )?(?:shot )?(decaf )?(" + String.join("|", NAMES) + ")s?\\b( decaf)?");
    private static final Pattern PRE = Pattern.compile("\\bpre.?workout", Pattern.CASE_INSENSITIVE);

    /** {name, mg} of every drink with caffeine in a food note. */
    public static List<String[]> inWords(String said) {
        List<String[]> out = new ArrayList<String[]>();
        Matcher m = DRINK.matcher(said.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim());
        while (m.find()) {
            String n = m.group(1) == null ? "" : m.group(1), size = m.group(2) == null ? "" : m.group(2), name = m.group(4);
            int mg = 0;
            for (int i = NAMES.length - 1; i >= 0; i--) if (NAMES[i].equals(name)) mg = MG[i];
            if (mg == 0 || m.group(3) != null || m.group(5) != null || n.equals("no") || n.equals("without") || n.equals("decaf")) continue;
            int shots = !name.matches("espresso|macchiato|piccolo") ? 1 : size.equals("triple") ? 3 : size.equals("double") ? 2 : 1;
            int count = n.equals("two") || n.equals("2") ? 2 : n.equals("three") || n.equals("3") ? 3 : n.equals("four") || n.equals("4") ? 4 : 1;
            String full = (size.isEmpty() ? "" : size + " ") + name;
            out.add(new String[] {Character.toUpperCase(full.charAt(0)) + full.substring(1), String.valueOf(Math.min(1000, mg * shots * count))});
        }
        return out;
    }

    /** Log lines for drinks named in food notes. One logged by hand within half an hour is the same drink. */
    public static String fromFood(List<FoodLog.Entry> notes, String logged) {
        StringBuilder sb = new StringBuilder();
        for (FoodLog.Entry e : notes) {
            for (String[] d : inWords(e.said.equals(FoodLog.PHOTO) ? e.foods : e.said)) {
                boolean same = false;
                for (String line : logged.split("\n")) {
                    String[] p = line.split("\\|", 3);
                    if (p.length > 1 && p[0].matches("\\d{1,12}")) same |= Math.abs(Long.parseLong(p[0]) - e.at) <= 1800 && PRE.matcher(p.length > 2 ? p[2] : "").find() == PRE.matcher(d[0]).find();
                }
                if (!same) sb.append(sb.length() == 0 ? "" : "\n").append(e.at).append('|').append(d[1]).append('|').append(d[0]).append(FROM_FOOD);
            }
        }
        return sb.toString();
    }

    private static long at(String line) {
        return Long.parseLong(line.substring(0, line.indexOf('|')));
    }
}
