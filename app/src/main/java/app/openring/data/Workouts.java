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
import app.openring.core.training.WorkoutEdits;

/**
 * The workout log. What is logged here stays in a private preferences file and goes to the sync
 * folder as open-ring-workouts.csv; workouts logged in Healthbase on the Mac are read from
 * healthbase-workouts.csv and stay the
 * Mac's: a change made here goes to the Mac as a {@link WorkoutEdits} file and shows here at once.
 */
public final class Workouts {
    private Workouts() {}

    public static final String CSV = "open-ring-workouts.csv", MAC = "healthbase-workouts.csv", WARM = "open-ring-warmup.csv", MAC_WARM = "healthbase-warmup.csv",
            EDITS = "open-ring-workout-edits.csv", MAC_EDITS = "healthbase-workout-edits.csv";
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

    public static synchronized void add(Context c, String session, String exercise, int[] sets, double kg, double[] kgs) {
        List<Training.Entry> log = own(c);
        Training.add(log, System.currentTimeMillis() / 1000, session, exercise, sets, kg, kgs, ZoneId.systemDefault());
        store(c, log);
    }

    /** Adds an exercise to a day that is over, at the time of that day's workout. */
    public static synchronized void addOn(Context c, long at, String session, String exercise, int[] sets, double kg, double[] kgs) {
        List<Training.Entry> log = own(c);
        Training.add(log, at, session, exercise, sets, kg, kgs, ZoneId.systemDefault());
        store(c, log);
    }

    /** The sets of one exercise done so far, as the watch counts them; none takes the exercise out of that day again. */
    static synchronized void put(Context c, long at, String session, String exercise, int[] sets, double kg) {
        ZoneId z = ZoneId.systemDefault();
        LocalDate day = java.time.Instant.ofEpochSecond(at).atZone(z).toLocalDate();
        for (Training.Entry e : load(c)) {
            if (!e.mac || !e.session.equals(session) || !e.exercise.equals(exercise) || !Training.day(e, z).equals(day)) continue;
            change(c, e, sets, kg, sets == null ? null : Training.weigh(e, sets.length, kg)); // logged on the Mac first
            return;
        }
        List<Training.Entry> log = own(c);
        Training.Entry was = null;
        for (Training.Entry e : log) if (e.session.equals(session) && e.exercise.equals(exercise) && Training.day(e, z).equals(day)) was = e;
        if (sets == null) Training.remove(log, session, exercise, day, z);
        else Training.add(log, at, session, exercise, sets, kg, Training.exercise(exercise).min ? null : Training.weigh(was, sets.length, kg), z);
        store(c, log);
    }

    /** Changes a logged exercise of any day, or deletes it when {@code sets} is null. One from the Mac is changed there too. */
    public static synchronized void change(Context c, Training.Entry e, int[] sets, double kg, double[] kgs) {
        ZoneId z = ZoneId.systemDefault();
        if (e.mac) {
            WorkoutEdits mine = edits(c);
            mine.put(e, sets, kg, kgs, System.currentTimeMillis(), sp(c).getLong("edits_theirs", 0), z);
            keep(c, mine);
            return;
        }
        List<Training.Entry> log = own(c);
        WorkoutEdits.apply(log, Collections.singletonList(new WorkoutEdits.Edit(Training.day(e, z).toString(), e.session, e.exercise, sets, kg, kgs, 1)), 0, z);
        store(c, log);
    }

    /** Puts what is stored on this phone into a log that is on screen, without reading the sync folder again. */
    public static synchronized void refresh(Context c, List<Training.Entry> log) {
        List<Training.Entry> mac = new ArrayList<Training.Entry>();
        for (Training.Entry e : log) if (e.mac) mac.add(e);
        WorkoutEdits.apply(mac, edits(c).edits, 0, ZoneId.systemDefault());
        log.clear();
        log.addAll(own(c));
        log.addAll(mac);
        sort(log);
    }

    private static WorkoutEdits edits(Context c) {
        return WorkoutEdits.parse(sp(c).getString("edits", ""));
    }

    private static void keep(Context c, WorkoutEdits e) {
        sp(c).edit().putString("edits", e.toCsv()).apply();
    }

    /** Takes over what was changed on the Mac. Reads the sync folder, so call it from a worker thread. */
    public static void takeEdits(Context c) {
        if (Prefs.of(c).demo()) return;
        WorkoutEdits theirs = WorkoutEdits.parse(AutoExport.read(c, MAC_EDITS));
        boolean changed;
        synchronized (Workouts.class) {
            WorkoutEdits mine = edits(c);
            mine.prune(theirs.applied);
            List<Training.Entry> log = own(c);
            changed = mine.take(log, theirs, ZoneId.systemDefault());
            if (changed) store(c, log);
            keep(c, mine);
            sp(c).edit().putLong("edits_theirs", theirs.applied).apply();
        }
        if (changed) AutoExport.logsSoon(c); // the answer, so the Mac can drop them
    }

    public static void editsCsv(Context c, OutputStream os) throws IOException {
        os.write(edits(c).toCsv().getBytes(StandardCharsets.UTF_8));
    }

    /** The version of an exercise picked for a row of a session, see {@link Training#rows}. */
    public static synchronized java.util.Map<String, String> picks(Context c) {
        java.util.Map<String, String> out = new java.util.HashMap<String, String>();
        for (String line : sp(c).getString("versions", "").split("\n")) {
            int at = line.indexOf('=');
            if (at > 0) out.put(line.substring(0, at), line.substring(at + 1));
        }
        return out;
    }

    public static synchronized void pick(Context c, String session, String planned, String version) {
        java.util.Map<String, String> all = picks(c);
        all.put(session + "." + planned, version + " " + LocalDate.now());
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : all.entrySet()) sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        sp(c).edit().putString("versions", sb.toString()).apply();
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
        List<Training.Entry> mac = Training.fromCsv(AutoExport.read(c, MAC), ZoneId.systemDefault(), true);
        WorkoutEdits.apply(mac, edits(c).edits, 0, ZoneId.systemDefault());
        log.addAll(mac);
        sort(log);
        return log;
    }

    private static void sort(List<Training.Entry> log) {
        Collections.sort(log, new Comparator<Training.Entry>() {
            @Override
            public int compare(Training.Entry a, Training.Entry b) {
                return a.at < b.at ? -1 : a.at > b.at ? 1 : 0;
            }
        });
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
