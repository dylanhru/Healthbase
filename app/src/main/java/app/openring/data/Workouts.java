package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import app.openring.core.training.Ticks;
import app.openring.core.training.Training;

/**
 * The workout log. What is logged here stays in a private preferences file and goes to the sync
 * folder as open-ring-workouts.csv; workouts logged in Healthbase on the Mac are read from
 * healthbase-workouts.csv and only shown, never written back.
 */
public final class Workouts {
    private Workouts() {}

    public static final String CSV = "open-ring-workouts.csv", MAC = "healthbase-workouts.csv", WARM = "open-ring-warmup.csv", MAC_WARM = "healthbase-warmup.csv";
    private static final String KEY = "log";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_workouts", Context.MODE_PRIVATE);
    }

    /** Stored with the phone's own wall clock times, the same rows as the CSV. */
    private static List<Training.Entry> own(Context c) {
        return Training.fromCsv(sp(c).getString(KEY, ""), ZoneId.systemDefault(), false);
    }

    private static void store(Context c, List<Training.Entry> log) {
        sp(c).edit().putString(KEY, Training.toCsv(log, ZoneId.systemDefault())).apply();
    }

    public static synchronized void add(Context c, String session, String exercise, int[] sets, double kg) {
        List<Training.Entry> log = own(c);
        Training.add(log, System.currentTimeMillis() / 1000, session, exercise, sets, kg, ZoneId.systemDefault());
        store(c, log);
    }

    /** Takes back an exercise ticked off on this phone today. */
    public static synchronized void remove(Context c, String session, String exercise) {
        List<Training.Entry> log = own(c);
        if (Training.remove(log, session, exercise, LocalDate.now(), ZoneId.systemDefault())) store(c, log);
    }

    /** The goal picked on the Train page. */
    public static Training.Goal goal(Context c) {
        return Training.goal(sp(c).getString("goal", ""));
    }

    public static void setGoal(Context c, String id) {
        sp(c).edit().putString("goal", id).apply();
    }

    /** The warm-up drills ticked off today, here or in Healthbase. */
    public static java.util.Set<String> warmed(Context c) {
        java.util.Set<String> out = new java.util.HashSet<String>();
        for (java.util.Map.Entry<String, long[]> e : ticks(c).entrySet()) if (e.getValue()[0] == 1) out.add(e.getKey());
        return out;
    }

    private static java.util.Map<String, long[]> ticks(Context c) {
        return Ticks.parse(sp(c).getString("ticks", ""), LocalDate.now().toString());
    }

    private static void keep(Context c, java.util.Map<String, long[]> ticks) {
        sp(c).edit().putString("ticks", Ticks.toCsv(ticks, LocalDate.now().toString())).apply();
    }

    /** Ticks warm-up drills off for today, or takes the ticks back. */
    public static synchronized void warm(Context c, List<Training.Drill> drills, boolean done) {
        java.util.Map<String, long[]> t = ticks(c);
        for (Training.Drill d : drills) t.put(d.id, new long[] {done ? 1 : 0, System.currentTimeMillis() / 1000});
        keep(c, t);
    }

    /** Takes over newer ticks from Healthbase. Reads the sync folder, so call it from a worker thread. */
    public static void takeWarm(Context c) {
        if (Prefs.of(c).demo()) return;
        java.util.Map<String, long[]> theirs = Ticks.parse(AutoExport.read(c, MAC_WARM), LocalDate.now().toString());
        synchronized (Workouts.class) {
            java.util.Map<String, long[]> t = ticks(c);
            if (Ticks.merge(t, theirs, System.currentTimeMillis() / 1000)) keep(c, t);
        }
    }

    public static void warmCsv(Context c, OutputStream os) throws IOException {
        os.write(Ticks.toCsv(ticks(c), LocalDate.now().toString()).getBytes(StandardCharsets.UTF_8));
    }

    /** Phone and Mac together, oldest first. Reads the sync folder, so call it from a worker thread. */
    public static List<Training.Entry> load(Context c) {
        if (Prefs.of(c).demo()) return demo(LocalDate.now(), ZoneId.systemDefault());
        List<Training.Entry> log = own(c);
        log.addAll(Training.fromCsv(AutoExport.read(c, MAC), ZoneId.systemDefault(), true));
        Collections.sort(log, new Comparator<Training.Entry>() {
            @Override
            public int compare(Training.Entry a, Training.Entry b) {
                return a.at < b.at ? -1 : a.at > b.at ? 1 : 0;
            }
        });
        return log;
    }

    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(Training.toCsv(own(c), ZoneId.systemDefault()).getBytes(StandardCharsets.UTF_8));
    }

    /** Seven made up weeks on the way to the tuck planche. */
    static List<Training.Entry> demo(LocalDate today, ZoneId z) {
        List<Training.Entry> log = new ArrayList<Training.Entry>();
        String[] order = {"a", "b", "c"};
        for (int i = 0; i < 17; i++) {
            long at = today.minusDays(49 - i * 3L).atTime(18, 10).atZone(z).toEpochSecond();
            String s = order[i % 3];
            String hold = i < 5 ? "lean" : i < 11 ? "frog" : "tuck";
            int best = i < 5 ? 18 + i * 3 : i < 11 ? 12 + (i - 5) * 4 : 4 + (i - 11);
            log.add(new Training.Entry(at, s, hold, new int[] {best, best - 1, best - 2}, 0, false));
            if (i % 3 == 0) {
                log.add(new Training.Entry(at, s, "pullup", new int[] {6 + i / 4, 6 + i / 5, 5 + i / 5}, 0, false));
                log.add(new Training.Entry(at, s, "dip", new int[] {8 + i / 4, 8 + i / 5, 7 + i / 5}, 0, false));
            } else if (i % 3 == 1) {
                log.add(new Training.Entry(at, s, "squat", new int[] {8, 8, 7}, 50 + i * 1.25, false));
                log.add(new Training.Entry(at, s, "pike", new int[] {6 + i / 4, 6 + i / 5, 5}, 0, false));
            } else {
                log.add(new Training.Entry(at, s, "rdl", new int[] {10, 9, 8}, 60 + i * 1.25, false));
                log.add(new Training.Entry(at, s, "lsit", new int[] {10 + i / 2, 9 + i / 2, 8 + i / 2}, 0, false));
            }
        }
        return log;
    }
}
