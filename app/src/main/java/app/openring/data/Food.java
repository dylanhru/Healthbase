package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import app.openring.core.analysis.FoodLog;
import app.openring.core.analysis.Receipts;

/**
 * Food notes in the person's own words. They go to the sync folder as open-ring-food.csv; Healthbase on the Mac
 * adds the calories and answers in healthbase-food.txt. The app itself never contacts anything.
 */
public final class Food {
    private Food() {}

    public static final String CSV = "open-ring-food.csv", FROM_MAC = "healthbase-food.txt";
    private static final String KEY = "log", MAC_KEY = "mac", RECEIPT = "received";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_food", Context.MODE_PRIVATE);
    }

    /** Takes over Healthbase's answer. Reads the sync folder, so call it from a worker thread. */
    public static void take(Context c) {
        if (Prefs.of(c).demo()) return;
        String mac = AutoExport.read(c, FROM_MAC), got = AutoExport.read(c, Receipts.FILE);
        if (mac != null && mac.startsWith(FoodLog.HEAD)) sp(c).edit().putString(MAC_KEY, mac).apply();
        if (got != null) sp(c).edit().putString(RECEIPT, got).apply();
    }

    /** Which notes the computer has confirmed, from what was read last. */
    public static Receipts.Food received(Context c) {
        if (Prefs.of(c).demo()) {
            Receipts.Food f = new Receipts.Food();
            f.at = System.currentTimeMillis() / 1000 - 60;
            return f;
        }
        return Receipts.food(sp(c).getString(KEY, ""), sp(c).getString(MAC_KEY, null), sp(c).getString(RECEIPT, null), CSV);
    }

    public static List<FoodLog.Entry> entries(Context c) {
        if (Prefs.of(c).demo()) return FoodLog.entries("", demo());
        return FoodLog.entries(sp(c).getString(KEY, ""), sp(c).getString(MAC_KEY, null));
    }

    /** The notes and the milk of the coffees, for totals and averages. {@code every}: also of days without a food note, to show that day. */
    public static List<FoodLog.Entry> eaten(Context c, List<FoodLog.Entry> notes, boolean every) {
        List<FoodLog.Entry> out = new java.util.ArrayList<FoodLog.Entry>(notes);
        out.addAll(Caffeine.milk(c, notes, every));
        return out;
    }

    /** Groups of notes that look like one meal logged more than once. */
    public static List<List<FoodLog.Entry>> repeats(Context c, List<FoodLog.Entry> all) {
        if (Prefs.of(c).demo()) return FoodLog.repeats("", demo(), all);
        return FoodLog.repeats(sp(c).getString(KEY, ""), sp(c).getString(MAC_KEY, null), all);
    }

    /** These notes are different meals after all. */
    public static synchronized void apart(Context c, List<FoodLog.Entry> notes) {
        sp(c).edit().putString(KEY, FoodLog.apart(sp(c).getString(KEY, ""), notes, System.currentTimeMillis() / 1000)).apply();
    }

    /** Adds a note eaten at this time and returns its id, or null when there was nothing in it. */
    static synchronized String addAt(Context c, long millis, String said) {
        if (FoodLog.clean(said).isEmpty()) return null;
        if (Caffeine.today(millis / 1000) && !app.openring.core.analysis.CaffeineLog.inWords(said).isEmpty()) Prefs.of(c).setNoCoffee(0);
        String own = FoodLog.add(sp(c).getString(KEY, ""), millis, said);
        sp(c).edit().putString(KEY, own).commit();
        return FoodLog.newest(own);
    }

    public static synchronized void add(Context c, String said) {
        if (!app.openring.core.analysis.CaffeineLog.inWords(said).isEmpty()) Prefs.of(c).setNoCoffee(0);
        sp(c).edit().putString(KEY, FoodLog.add(sp(c).getString(KEY, ""), System.currentTimeMillis(), said)).apply();
    }

    /** Adds a note with a photo and returns its id. {@code said} may be empty: the photo then speaks for itself. */
    static synchronized String addPhoto(Context c, String said) {
        if (!app.openring.core.analysis.CaffeineLog.inWords(said).isEmpty()) Prefs.of(c).setNoCoffee(0);
        String own = FoodLog.add(sp(c).getString(KEY, ""), System.currentTimeMillis(), said.isEmpty() ? FoodLog.PHOTO : said);
        sp(c).edit().putString(KEY, own).commit(); // on disk before the photo gets this name
        return FoodLog.newest(own);
    }

    /** The note logged last on this phone, or null. */
    public static FoodLog.Entry last(Context c) {
        String own = sp(c).getString(KEY, "");
        if (!own.isEmpty()) for (FoodLog.Entry e : entries(c)) if (e.id.equals(FoodLog.newest(own))) return e;
        return null;
    }

    public static synchronized void restore(Context c, FoodLog.Entry e) {
        sp(c).edit().putString(KEY, FoodLog.restore(sp(c).getString(KEY, ""), e, System.currentTimeMillis())).apply();
    }

    public static void forget(Context c, String id) {
        for (FoodLog.Entry e : entries(c)) if (e.id.equals(id)) change(c, e, null);
    }

    /** A total typed in by hand, or null to delete the note. */
    public static synchronized void change(Context c, FoodLog.Entry e, Integer kcal) {
        sp(c).edit().putString(KEY, FoodLog.change(sp(c).getString(KEY, ""), e, kcal, System.currentTimeMillis() / 1000)).apply();
    }

    /** Moves a note to the time it was eaten, in epoch seconds. */
    public static synchronized void move(Context c, FoodLog.Entry e, long eaten) {
        sp(c).edit().putString(KEY, FoodLog.move(sp(c).getString(KEY, ""), e, eaten, System.currentTimeMillis() / 1000)).apply();
    }

    static void csv(Context c, OutputStream os) throws IOException {
        os.write(FoodLog.toCsv(sp(c).getString(KEY, "")).getBytes(StandardCharsets.UTF_8));
    }

    /** Start of the day {@code back} days ago in epoch seconds; like caffeine, a day starts at 4 am. */
    public static long dayStart(int back) {
        return ZonedDateTime.ofInstant(Instant.ofEpochSecond(Caffeine.dayStart(Instant.now(), ZoneId.systemDefault())), ZoneId.systemDefault()).minusDays(back).toEpochSecond();
    }

    private static String demo() {
        StringBuilder sb = new StringBuilder(FoodLog.HEAD);
        String[][] meals = {{"Porridge with a banana", "350", "450"}, {"Chicken burger and chips", "800", "1100"}, {"Pasta with tomato sauce", "550", "750"}};
        long now = System.currentTimeMillis() / 1000;
        for (int day = 0; day < 14; day++) {
            for (int i = 0; i < 3; i++) {
                long at = dayStart(day) + (4 + i * 5) * 3600;
                if (at <= now && (day * 7 + i) % 9 != 5) {
                    sb.append("\ne|m").append(day * 10 + i).append('|').append(at).append('|').append(meals[i][1]).append('|').append(meals[i][2]).append("|0|").append(meals[i][0]).append("||").append(meals[i][0]);
                }
            }
        }
        // yesterday's lunch again a few minutes later, for the question about it
        long at = dayStart(1) + 9 * 3600 + 600;
        sb.append("\ne|m900|").append(at).append("|700|900|0|Chicken burger||Chicken burger\ns|m11|m900");
        return sb.toString();
    }
}
