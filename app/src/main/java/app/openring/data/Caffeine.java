package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import app.openring.core.analysis.CaffeineLog;

/**
 * A caffeine log kept on the phone. Entries are lines "epochSeconds|mg|note" in a private
 * preferences file. After every change the log goes to the sync folder as open-ring-caffeine.csv,
 * where Healthbase on the Mac reads it. Drinks logged there come back in healthbase-caffeine.csv
 * and are kept apart, so undo never touches them. Nothing leaves the phone except through that folder.
 */
public final class Caffeine {
    private Caffeine() {}

    /** An intake before this hour belongs to the previous day, like in Healthbase. */
    public static final int DAY_STARTS = 4;
    public static final int LIMIT_MG = 400;
    public static final String CSV = "open-ring-caffeine.csv", FROM_MAC = "healthbase-caffeine.csv";
    /** Marks rows that came from the phone, so the Mac can replace them as a group. */
    public static final String TAG = " (phone)";

    private static final String KEY = "log", MAC_KEY = "mac";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_caffeine", Context.MODE_PRIVATE);
    }

    /** Takes over the drinks logged in Healthbase. Reads the sync folder, so call it from a worker thread. */
    public static void take(Context c) {
        if (Prefs.of(c).demo()) return;
        String log = CaffeineLog.fromCsv(AutoExport.read(c, FROM_MAC), ZoneId.systemDefault());
        if (log != null) sp(c).edit().putString(MAC_KEY, log).apply();
    }

    /** Phone, Mac and the drinks named in food notes together, oldest first. */
    private static String all(Context c) {
        String log = CaffeineLog.merge(sp(c).getString(KEY, ""), Prefs.of(c).demo() ? "" : sp(c).getString(MAC_KEY, ""));
        return CaffeineLog.merge(log, CaffeineLog.fromFood(Food.entries(c), log));
    }

    /** The milk of the double espressos, see {@link CaffeineLog#milk}. */
    static java.util.List<app.openring.core.analysis.FoodLog.Entry> milk(Context c, java.util.List<app.openring.core.analysis.FoodLog.Entry> notes, boolean every) {
        return CaffeineLog.milk(notes, all(c), every ? Long.MAX_VALUE : dayStart(Instant.now(), ZoneId.systemDefault()), ZoneId.systemDefault());
    }

    /** Appends an intake now. */
    public static synchronized void add(Context c, int mg, String note) {
        String line = (System.currentTimeMillis() / 1000) + "|" + mg + "|" + note.replace('|', ' ').replace('\n', ' ');
        String cur = sp(c).getString(KEY, "");
        sp(c).edit().putString(KEY, cur.isEmpty() ? line : cur + "\n" + line).apply();
        Prefs.of(c).setNoCoffee(0); // so it was not the last one after all
    }

    /** Adds a drink taken at this time, in its place in the log, and returns its line. */
    static synchronized String addAt(Context c, long at, int mg, String note) {
        String line = at + "|" + mg + "|" + note.replace('|', ' ').replace('\n', ' ');
        java.util.List<String> log = new java.util.ArrayList<String>();
        for (String l : sp(c).getString(KEY, "").split("\n")) if (!l.isEmpty()) log.add(l);
        int i = log.size();
        while (i > 0 && time(log.get(i - 1)) > at) i--;
        log.add(i, line);
        sp(c).edit().putString(KEY, String.join("\n", log)).commit();
        if (today(at)) Prefs.of(c).setNoCoffee(0);
        return line;
    }

    /** Takes one drink of this phone's log out again. */
    static synchronized boolean remove(Context c, String line) {
        java.util.List<String> log = new java.util.ArrayList<String>(java.util.Arrays.asList(sp(c).getString(KEY, "").split("\n")));
        if (!log.remove(line)) return false;
        sp(c).edit().putString(KEY, String.join("\n", log)).commit();
        return true;
    }

    private static long time(String line) {
        try {
            return Long.parseLong(line.split("\\|", 2)[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static boolean today(long at) {
        return at >= dayStart(Instant.now(), ZoneId.systemDefault());
    }

    /** Removes the newest entry; returns false when there is none. */
    public static synchronized boolean undo(Context c) {
        String cur = sp(c).getString(KEY, "");
        if (cur.isEmpty()) return false;
        int i = cur.lastIndexOf('\n');
        sp(c).edit().putString(KEY, i < 0 ? "" : cur.substring(0, i)).apply();
        return true;
    }

    /** Today as days since 1970; a day starts at 4 am. */
    public static int day() {
        return (int) java.time.ZonedDateTime.now(ZoneId.systemDefault()).minusHours(DAY_STARTS).toLocalDate().toEpochDay();
    }

    /** Today is marked as without more caffeine. */
    public static boolean done(Context c) {
        return Prefs.of(c).noCoffee() == day();
    }

    /** Milligrams logged since the day started (04:00 local). */
    public static int todayMg(Context c) {
        return mgSince(all(c), dayStart(Instant.now(), ZoneId.systemDefault()));
    }

    /** Milligrams per day for the {@code n} days ending today, oldest first. */
    public static double[] perDay(Context c, int n) {
        String log = all(c);
        long today = dayStart(Instant.now(), ZoneId.systemDefault());
        java.time.ZonedDateTime start = Instant.ofEpochSecond(today).atZone(ZoneId.systemDefault());
        double[] out = new double[n];
        int after = mgSince(log, start.plusDays(1).toEpochSecond());
        for (int i = 0; i < n; i++) {
            int from = mgSince(log, start.minusDays(i).toEpochSecond());
            out[n - 1 - i] = from - after;
            after = from;
        }
        return out;
    }

    /** The newest entries as {time in seconds, mg, note}, newest first. */
    public static java.util.List<String[]> recent(Context c, int n) {
        java.util.List<String[]> out = new java.util.ArrayList<String[]>();
        String[] lines = all(c).split("\n");
        for (int i = lines.length - 1; i >= 0 && out.size() < n; i--) {
            String[] p = lines[i].split("\\|", 3);
            if (p.length == 3 && p[0].matches("\\d{1,12}")) out.add(p);
        }
        return out;
    }

    static long dayStart(Instant now, ZoneId z) {
        java.time.ZonedDateTime t = now.atZone(z).minusHours(DAY_STARTS).toLocalDate().atStartOfDay(z).plusHours(DAY_STARTS);
        return t.toEpochSecond();
    }

    static int mgSince(String log, long startSec) {
        int sum = 0;
        for (String line : log.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length < 2) continue;
            try {
                if (Long.parseLong(p[0]) >= startSec) sum += Integer.parseInt(p[1]);
            } catch (NumberFormatException ignored) {
                // a damaged line is skipped
            }
        }
        return sum;
    }

    /** The log as CSV: ts (local, to the minute), mg, note. Same columns Healthbase stores. */
    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(toCsv(sp(c).getString(KEY, ""), ZoneId.systemDefault()).getBytes(StandardCharsets.UTF_8));
    }

    static String toCsv(String log, ZoneId z) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");
        StringBuilder sb = new StringBuilder("ts,mg,note\n");
        for (String line : log.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length < 2) continue;
            try {
                LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochSecond(Long.parseLong(p[0])), z);
                String note = (p.length > 2 ? p[2] : "").replace(',', ';').replace('"', ' ') + TAG;
                sb.append(f.format(t)).append(',').append(Integer.parseInt(p[1])).append(',').append(note.trim()).append('\n');
            } catch (NumberFormatException ignored) {
                // skip damaged line
            }
        }
        return sb.toString();
    }
}
