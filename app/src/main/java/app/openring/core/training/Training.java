package app.openring.core.training;

import app.openring.core.analysis.NorthStar;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Skill goals: the plan, the log format, progress and what to train next.
 * The same rules as Healthbase's training.py, so phone and Mac show the same numbers.
 */
public final class Training {
    private Training() {}

    /** One exercise of the plan. */
    public static final class Exercise {
        public final String id, name, video, by, figure, photoBy, area;
        public final int photos;
        /** Where the exercise is shown in the video, in seconds. */
        public final int start;
        /** hold: seconds; min: minutes, with kilometres where others have a weight; done: only ticked; none of them: repetitions. */
        public final boolean hold, load, min, done;
        public final String[] cues;

        Exercise(String[] r) {
            id = r[0];
            name = r[1];
            hold = "hold".equals(r[2]);
            min = "min".equals(r[2]);
            done = "done".equals(r[2]);
            load = !r[3].isEmpty();
            video = r[4];
            by = r[5];
            cues = r[6].isEmpty() ? new String[0] : new String[] {r[6], r[7], r[8]};
            figure = r[9];
            photos = Integer.parseInt(r[10]);
            photoBy = r[11];
            start = Integer.parseInt(r[12]);
            area = r[13];
        }

        public boolean reps() {
            return !hold && !min && !done;
        }
    }

    /** One warm-up drill. */
    public static final class Drill {
        public final String id, name, amount, video, by, cue, group, figure;
        public final int start;

        Drill(String[] r) {
            id = r[0];
            name = r[1];
            amount = r[2];
            video = r[3];
            start = Integer.parseInt(r[4]);
            by = r[5];
            cue = r[6];
            group = r[7];
            figure = r[8];
        }
    }

    /** One row of the warm-up: drills done together in one place. */
    public static final class Block {
        public final String id;
        public final List<Drill> drills = new ArrayList<Drill>();

        Block(String id) {
            this.id = id;
        }

        public String name() {
            if (drills.size() > 1) for (String[] g : TrainingPlan.GROUPS) if (g[0].equals(id)) return g[1];
            return drills.get(0).name;
        }

        /** Where in the gym it is done. */
        public String area() {
            for (String[] g : TrainingPlan.GROUPS) if (g[0].equals(id)) return areaName(g[2]);
            return "";
        }
    }

    /** What to do next: the session, why, and the days after. The same texts as in Healthbase. */
    public static final class Plan {
        /** Today is marked as a day without training. */
        public boolean skipped;
        /** Do a full session, only a light one, or rest because today's is complete. */
        public static final int GO = 0, LIGHT = 1, REST = 2;
        public String session, goal, why, week;
        public int state;
        /** Suggested days with their sessions, next first. */
        public List<LocalDate> days = new ArrayList<LocalDate>();
        public List<String> sessions = new ArrayList<String>();
    }

    /** One step of a goal. */
    public static final class Step {
        public final Exercise x;
        public final int target, weight;
        public final char line;

        Step(String[] r) {
            x = BY_ID.get(r[0]);
            target = Integer.parseInt(r[1]);
            weight = Integer.parseInt(r[2]);
            line = r[3].charAt(0);
        }
    }

    public static final class Goal {
        public final String id, name, reached, light;
        public final Exercise photo;
        public final Step[] steps;
        /** The main sessions, most useful for this goal first, with the exercises that help. */
        public final String[][] focus;

        Goal(String[] r, String[][] rows, String[][] focus) {
            this.focus = focus;
            id = r[0];
            name = r[1];
            photo = BY_ID.get(r[2]);
            reached = r[3];
            light = r[4];
            steps = new Step[rows.length];
            for (int i = 0; i < rows.length; i++) steps[i] = new Step(rows[i]);
        }

        boolean has(String exercise) {
            for (Step s : steps) if (s.x.id.equals(exercise)) return true;
            return false;
        }
    }

    /** What to aim for today. */
    public static final class Target {
        public final int[] sets;
        public final double kg;
        /** Every set is at the top of its range and no weight can be added. */
        public final boolean ready;
        /** The weight of every set, null when all have {@link #kg}. */
        public final double[] kgs;

        public Target(int[] sets, double kg, boolean ready) {
            this(sets, kg, null, ready);
        }

        Target(int[] sets, double kg, double[] kgs, boolean ready) {
            this.sets = sets;
            this.kgs = differ(kgs) ? kgs : null;
            this.kg = kgs == null || kgs.length == 0 ? kg : max(kgs);
            this.ready = ready;
        }

        public double kgAt(int i) {
            return kgs == null ? kg : kgs[Math.min(i, kgs.length - 1)];
        }
    }

    /** Totals of some days. */
    public static final class Sum {
        public int days, sets, hold, reps, cardio;
    }

    /** One logged exercise: its sets are repetitions, or seconds for a hold. */
    public static final class Entry {
        public final long at;
        public final String session, exercise;
        public final int[] sets;
        /** The weight of every set, or the heaviest one when they differ. */
        public final double kg;
        /** The weight of every set when they differ, else null. */
        public final double[] kgs;
        public final boolean mac;

        public Entry(long at, String session, String exercise, int[] sets, double kg, boolean mac) {
            this(at, session, exercise, sets, kg, null, mac);
        }

        public Entry(long at, String session, String exercise, int[] sets, double kg, double[] kgs, boolean mac) {
            this.at = at;
            this.session = session;
            this.exercise = exercise;
            this.sets = sets;
            this.kgs = differ(kgs) ? kgs : null;
            this.kg = kgs == null || kgs.length == 0 ? kg : max(kgs);
            this.mac = mac;
        }

        public double kgAt(int i) {
            return kgs == null ? kg : kgs[Math.min(i, kgs.length - 1)];
        }

        /** The strongest set: with weight by estimated one rep strength, else the longest. */
        public int top() {
            int t = 0;
            for (int i = 1; i < sets.length; i++) if (power(i) > power(t)) t = i;
            return t;
        }

        /** Estimated one rep strength of a set with weight, else its count. */
        double power(int i) {
            return kg > 0 ? kgAt(i) * (1 + sets[i] / 30.0) : sets[i];
        }

        public int best() {
            int b = 0;
            for (int s : sets) b = Math.max(b, s);
            return b;
        }

        public String text() {
            return amount(exercise(exercise), sets, kg, kgs);
        }
    }

    public static String unit(Exercise x, int n) {
        return x.hold ? "s" : x.min ? "min" : x.done ? "" : n == 1 ? "rep" : "reps";
    }

    /** "8, 8, 7 with 5 kg", "20, 18 s", "30 min, 5 km" or "Done". */
    public static String amount(Exercise x, int[] sets, double kg) {
        if (x == null) return join(sets, ", ");
        if (x.done) return "Done";
        return join(sets, ", ") + (x.reps() ? "" : " " + unit(x, 2)) + (kg <= 0 ? "" : x.min ? ", " + kg(kg) + " km" : " with " + kg(kg) + " kg");
    }

    /** Sets with different weights: "8 x 50, 6 x 55 kg". */
    public static String amount(Exercise x, int[] sets, double kg, double[] kgs) {
        if (kgs == null || x == null || !x.load) return amount(x, sets, kg);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sets.length; i++) sb.append(i == 0 ? "" : ", ").append(sets[i]).append(x.reps() ? "" : " s").append(" x ").append(kg(kgs[i]));
        return sb.append(" kg").toString();
    }

    static boolean differ(double[] kgs) {
        if (kgs != null) for (double k : kgs) if (k != kgs[0]) return true;
        return false;
    }

    static double max(double[] v) {
        double m = v[0];
        for (double x : v) m = Math.max(m, x);
        return m;
    }

    public static final String CSV_HEAD = "ts,session,exercise,sets,kg\n";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final Map<String, Exercise> BY_ID = new HashMap<String, Exercise>();
    private static final List<Exercise> ALL = new ArrayList<Exercise>();
    private static final List<Goal> GOALS = new ArrayList<Goal>();

    private static final Map<String, Drill> DRILLS = new HashMap<String, Drill>();
    private static final List<Drill> ALL_DRILLS = new ArrayList<Drill>();

    static {
        for (String[] r : TrainingPlan.DRILLS) {
            Drill d = new Drill(r);
            ALL_DRILLS.add(d);
            DRILLS.put(d.id, d);
        }
        for (String[] r : TrainingPlan.EXERCISES) {
            Exercise x = new Exercise(r);
            ALL.add(x);
            BY_ID.put(x.id, x);
        }
        for (int i = 0; i < TrainingPlan.GOALS.length; i++) GOALS.add(new Goal(TrainingPlan.GOALS[i], TrainingPlan.STEPS[i], TrainingPlan.FOCUS[i]));
    }

    public static List<Exercise> all() {
        return ALL;
    }

    public static List<Drill> drills() {
        return ALL_DRILLS;
    }

    /** The warm-up of a session: wrists first, then what the session needs. */
    public static List<Drill> warmup(String session) {
        List<Drill> out = new ArrayList<Drill>();
        for (int i = 0; i < TrainingPlan.SESSIONS.length; i++) {
            if (TrainingPlan.SESSIONS[i][0].equals(session)) for (String id : TrainingPlan.WARMUP[i]) out.add(DRILLS.get(id));
        }
        return out;
    }

    /** The warm-up as rows: drills done together in one place share a row. */
    public static List<Block> warmupBlocks(String session) {
        Map<String, Block> out = new java.util.LinkedHashMap<String, Block>();
        for (Drill d : warmup(session)) {
            Block b = out.get(d.group);
            if (b == null) out.put(d.group, b = new Block(d.group));
            b.drills.add(d);
        }
        return new ArrayList<Block>(out.values());
    }

    /** Opens the video at the moment the movement is shown; empty without a video. */
    public static String videoUrl(String video, int start) {
        return video.isEmpty() ? "" : "https://www.youtube.com/watch?v=" + video + (start > 0 ? "&t=" + start + "s" : "");
    }

    /** Null for an unknown id. */
    public static Exercise exercise(String id) {
        return BY_ID.get(id);
    }

    public static List<Goal> goals() {
        return GOALS;
    }

    /** The goal with this id, else the first one. */
    public static Goal goal(String id) {
        for (Goal g : GOALS) if (g.id.equals(id)) return g;
        return GOALS.get(0);
    }

    // ---- sessions: id, name, note
    public static String[][] sessions() {
        return TrainingPlan.SESSIONS;
    }

    public static String sessionName(String id) {
        for (String[] s : TrainingPlan.SESSIONS) if (s[0].equals(id)) return s[1];
        return "Skill test";
    }

    private static String areaName(String id) {
        for (String[] a : TrainingPlan.AREAS) if (a[0].equals(id)) return a[1];
        return "";
    }

    /** Where in the gym an exercise of a session is done. A session without a gym has one place for all. */
    public static String area(String session, Exercise x) {
        for (String[] s : TrainingPlan.SESSIONS) if (s[0].equals(session) && !s[3].isEmpty()) return areaName(s[3]);
        return areaName(x.area);
    }

    /** Places in the gym: id, name. */
    public static String[][] areas() {
        return TrainingPlan.AREAS;
    }

    /** Where the goal's step is practised: the ring sessions start on the rings. */
    public static String skillArea(String session) {
        return area(session, exercise(session.startsWith("r") ? "fgrow" : "lean"));
    }

    /** Cardio and the free workout are done on top of the plan, so they never replace the suggested session. */
    private static boolean any(String session) {
        return "cardio".equals(session) || "free".equals(session);
    }

    private static boolean known(String session) {
        for (String[] s : TrainingPlan.SESSIONS) if (s[0].equals(session)) return true;
        return false;
    }

    /** How many rows of a session are done. What was added on top of the plan does not count. */
    public static int doneItems(String session, Goal g, java.util.Set<String> logged) {
        int n = 0;
        String[][] items = items(session);
        java.util.Set<String> used = new java.util.HashSet<String>();
        for (int k = 0; k < items.length; k++) {
            boolean done = false;
            if ("skill".equals(items[k][0])) for (Step s : g.steps) done |= logged.contains(s.x.id);
            else for (String id : options(items, k, used)) {
                if (done || !logged.contains(id)) continue;
                done = true;
                used.add(id);
            }
            if (done) n++;
        }
        return n;
    }

    /** Rows of a session: exercise id, sets, lowest, highest; "skill" stands for the current step of the goal. */
    public static String[][] items(String session) {
        for (int i = 0; i < TrainingPlan.SESSIONS.length; i++) if (TrainingPlan.SESSIONS[i][0].equals(session)) return TrainingPlan.ITEMS[i];
        return new String[0][];
    }

    // ---- easier and harder versions

    /** The versions of an exercise, easier first; null when it has no others. */
    public static List<Exercise> ladder(String exercise) {
        for (String[] l : TrainingPlan.LADDERS) {
            if (!java.util.Arrays.asList(l).contains(exercise)) continue;
            List<Exercise> out = new ArrayList<Exercise>();
            for (String id : l) out.add(exercise(id));
            return out;
        }
        return null;
    }

    /** The versions that can stand in row {@code k} of a session: what its other rows show is left out. */
    private static List<String> options(String[][] items, int k, java.util.Set<String> used) {
        List<String> out = new ArrayList<String>();
        List<Exercise> l = ladder(items[k][0]);
        if (l == null) out.add(items[k][0]);
        else for (Exercise x : l) {
            boolean other = used.contains(x.id);
            for (int i = 0; i < items.length; i++) other |= i != k && items[i][0].equals(x.id);
            if (!other) out.add(x.id);
        }
        return out;
    }

    /** The versions to choose from for a row of a session, easier first. */
    public static List<Exercise> versions(String session, int k, String[] rows) {
        java.util.Set<String> used = new java.util.HashSet<String>();
        for (int i = 0; i < rows.length; i++) if (i != k && rows[i] != null) used.add(rows[i]);
        List<Exercise> out = new ArrayList<Exercise>();
        for (String id : options(items(session), k, used)) out.add(exercise(id));
        return out;
    }

    /**
     * The exercise of every row of a session: the version picked for it, else the one done last in this session, else
     * the plan's. "skill" stays as it is. {@code picks}: "session.row exercise" to "version yyyy-mm-dd"; what was logged after a pick counts more.
     */
    public static String[] rows(List<Entry> log, String session, Map<String, String> picks, ZoneId z) {
        String[][] items = items(session);
        String[] out = new String[items.length];
        java.util.Set<String> used = new java.util.HashSet<String>();
        for (int k = 0; k < items.length; k++) {
            out[k] = items[k][0];
            if (out[k].equals("skill")) continue;
            List<String> can = options(items, k, used);
            LocalDate newest = null;
            for (Entry e : log) {
                if (!e.session.equals(session) || !can.contains(e.exercise)) continue;
                LocalDate d = day(e, z);
                if (newest != null && !d.isAfter(newest)) continue;
                newest = d;
                out[k] = e.exercise;
            }
            String[] p = picks == null || !picks.containsKey(session + "." + items[k][0]) ? new String[0] : picks.get(session + "." + items[k][0]).split(" ");
            if (p.length == 2 && can.contains(p[0]) && (newest == null || p[1].compareTo(newest.toString()) >= 0)) out[k] = p[0];
            used.add(out[k]);
        }
        return out;
    }

    /** Whether a session needs gymnastic rings, with the versions of today. */
    public static boolean rings(String session, String[] rows) {
        if (session.startsWith("r")) return true;
        for (String id : rows) if (!id.equals("skill") && exercise(id).area.equals("rings")) return true;
        return false;
    }

    // ---- entering and storing

    /** The weights in "8@50 8 6@55", where a set without one has {@code kg}; null when no set has its own, or one is no weight. */
    public static double[] parseKgs(String text, double kg) {
        if (text == null || text.indexOf('@') < 0) return null;
        String[] p = text.trim().split("\\s+");
        double[] out = new double[p.length];
        for (int i = 0; i < p.length; i++) {
            int at = p[i].indexOf('@');
            out[i] = at < 0 ? kg : at == p[i].length() - 1 ? Double.NaN : parseKg(p[i].substring(at + 1));
            if (Double.isNaN(out[i])) return null;
        }
        return out;
    }

    /** "8 8 6@55": how sets are stored; a set with another weight than {@code kg} carries its own. */
    public static String setsText(int[] sets, double kg, double[] kgs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sets.length; i++) {
            sb.append(i == 0 ? "" : " ").append(sets[i]);
            if (kgs != null && kgs[i] != kg) sb.append('@').append(kg(kgs[i]));
        }
        return sb.toString();
    }

    /** The weights after the watch, which has one weight, counted {@code n} sets: what was done before keeps its own. */
    public static double[] weigh(Entry was, int n, double kg) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = was != null && i < was.sets.length ? was.kgAt(i) : kg;
        return out;
    }

    /** "8 8 7" or "8,8,7", each with its weight or not (8@50); null when it is not 1 to 12 numbers from 1 to 600. */
    public static int[] parseSets(String text) {
        String t = text == null ? "" : text.replace(',', ' ').trim();
        if (t.isEmpty()) return null;
        String[] p = t.split("\\s+");
        if (p.length > 12) return null;
        int[] out = new int[p.length];
        for (int i = 0; i < p.length; i++) {
            int own = p[i].indexOf('@');
            if (own >= 0 && (own == p[i].length() - 1 || Double.isNaN(parseKg(p[i].substring(own + 1))))) return null;
            try {
                out[i] = Integer.parseInt(own < 0 ? p[i] : p[i].substring(0, own));
            } catch (NumberFormatException e) {
                return null;
            }
            if (out[i] < 1 || out[i] > 600) return null;
        }
        return out;
    }

    /** Added weight: empty is 0; NaN when it is not a number from 0 to 500. */
    public static double parseKg(String text) {
        String t = text == null ? "" : text.trim().replace(',', '.');
        if (t.isEmpty()) return 0;
        try {
            double v = Double.parseDouble(t);
            return v >= 0 && v <= 500 ? v : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    public static String kg(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    public static String join(int[] sets, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int s : sets) sb.append(sb.length() == 0 ? "" : sep).append(s);
        return sb.toString();
    }

    public static String toCsv(List<Entry> log, ZoneId z) {
        StringBuilder sb = new StringBuilder(CSV_HEAD);
        for (Entry e : log) {
            if (e.mac) continue; // the Mac has its own rows
            sb.append(STAMP.format(LocalDateTime.ofInstant(Instant.ofEpochSecond(e.at), z))).append(',').append(e.session).append(',')
                    .append(e.exercise).append(',').append(setsText(e.sets, e.kg, e.kgs)).append(',').append(kg(e.kg)).append('\n');
        }
        return sb.toString();
    }

    /** Rows of a CSV written by {@link #toCsv} or by Healthbase; damaged and unknown rows are left out. */
    public static List<Entry> fromCsv(String csv, ZoneId z, boolean mac) {
        List<Entry> out = new ArrayList<Entry>();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            if (p.length != 5 || exercise(p[2]) == null) continue;
            int[] sets = parseSets(p[3]);
            double kg = parseKg(p[4]);
            if (sets == null || Double.isNaN(kg)) continue;
            try {
                out.add(new Entry(LocalDateTime.parse(p[0]).atZone(z).toEpochSecond(), p[1], p[2], sets, kg, parseKgs(p[3], kg), mac));
            } catch (java.time.DateTimeException e) {
                // a damaged time: leave the row out
            }
        }
        return out;
    }

    /** Adds an exercise. One session on one day shares one time, and ticking an exercise again replaces it. */
    public static void add(List<Entry> log, long now, String session, String exercise, int[] sets, double kg, ZoneId z) {
        add(log, now, session, exercise, sets, kg, null, z);
    }

    public static void add(List<Entry> log, long now, String session, String exercise, int[] sets, double kg, double[] kgs, ZoneId z) {
        LocalDate today = Instant.ofEpochSecond(now).atZone(z).toLocalDate();
        long at = now;
        for (Entry e : log) if (!e.mac && e.session.equals(session) && day(e, z).equals(today)) at = Math.min(at, e.at);
        remove(log, session, exercise, today, z);
        log.add(new Entry(at, session, exercise, sets, kg, kgs, false));
    }

    /** Takes back what this phone logged for an exercise of a session on a day; false when there is nothing. */
    public static boolean remove(List<Entry> log, String session, String exercise, LocalDate day, ZoneId z) {
        boolean any = false;
        for (int i = log.size() - 1; i >= 0; i--) {
            Entry e = log.get(i);
            if (e.mac || !e.session.equals(session) || !e.exercise.equals(exercise) || !day(e, z).equals(day)) continue;
            log.remove(i);
            any = true;
        }
        return any;
    }

    // ---- goals

    /** Best set of every exercise, from entries before {@code until}. */
    public static Map<String, Integer> bests(List<Entry> log, long until) {
        Map<String, Integer> best = new HashMap<String, Integer>();
        for (Entry e : log) if (e.at < until && e.best() > best(best, e.exercise)) best.put(e.exercise, e.best());
        return best;
    }

    public static int best(Map<String, Integer> best, String id) {
        Integer v = best.get(id);
        return v == null ? 0 : v;
    }

    /** The lines that a step of this line also proves. */
    private static String covers(char line) {
        return line == 'b' ? "phb" : line == 'm' ? "lstm" : line == 'z' ? "lstfmiz" : String.valueOf(line);
    }

    /** A step counts at its target, or when a harder step of the same line does (some lines cover others). */
    public static boolean[] stepsDone(Goal g, Map<String, Integer> best) {
        boolean[] done = new boolean[g.steps.length];
        String lines = "";
        for (int i = g.steps.length - 1; i >= 0; i--) {
            Step s = g.steps[i];
            if (best(best, s.x.id) >= s.target) lines += covers(s.line);
            done[i] = lines.indexOf(s.line) >= 0;
        }
        return done;
    }

    /** Index of the first step still to do; the number of steps once the goal is reached. */
    public static int currentStep(Goal g, Map<String, Integer> best) {
        boolean[] done = stepsDone(g, best);
        for (int i = 0; i < done.length; i++) if (!done[i]) return i;
        return done.length;
    }

    /** Estimated way to the goal, 0 to 100: each step counts by roughly how long it takes to reach,
     * unfinished ones in part. Only best holds count; finishing a workout does not raise it. */
    public static double progress(Goal g, Map<String, Integer> best) {
        boolean[] done = stepsDone(g, best);
        double sum = 0;
        for (int i = 0; i < done.length; i++) {
            Step s = g.steps[i];
            sum += s.weight * (done[i] ? 1 : Math.min(1, (double) best(best, s.x.id) / s.target));
        }
        return Math.round(10 * sum) / 10.0;
    }

    // ---- what to do today

    /** The newest entry of an exercise before {@code until}, or null. */
    public static Entry last(List<Entry> log, String exercise, long until) {
        Entry found = null;
        for (Entry e : log) if (e.at < until && e.exercise.equals(exercise) && (found == null || e.at >= found.at)) found = e;
        return found;
    }

    /** The goal's step to practise today; what was ticked off today stays, also when it unlocked the next step. */
    public static Step today(Goal g, List<Entry> log, String session, LocalDate today, ZoneId z) {
        Step now = g.steps[Math.min(currentStep(g, bests(log, Long.MAX_VALUE)), g.steps.length - 1)], ticked = null;
        for (Entry e : log) {
            if (!e.session.equals(session) || !day(e, z).equals(today) || !g.has(e.exercise)) continue;
            if (e.exercise.equals(now.x.id)) return now;
            for (int i = g.steps.length - 1; i >= 0; i--) if (g.steps[i].x.id.equals(e.exercise)) ticked = g.steps[i];
        }
        return ticked != null ? ticked : now;
    }

    private static int min(int[] v) {
        int m = Integer.MAX_VALUE;
        for (int x : v) m = Math.min(m, x);
        return m;
    }

    /**
     * Practice well below the best (about 60%), close to a minute of holding in total. When every set of
     * last time reached that, one more second or rep, up to the step's target.
     */
    public static int[] skillSets(Step s, int best, int[] last, boolean easy) {
        return skillSets(s, best, last, easy, 1);
    }

    public static int[] skillSets(Step s, int best, int[] last, boolean easy, int step) {
        int value, floor = s.x.hold ? 3 : 1;
        if (best <= 0) {
            value = s.x.hold ? (s.target + 1) / 2 : 1;
        } else {
            value = Math.max(floor, (int) (best * 0.6 + 0.5));
            if (last != null && min(last) >= value) value = min(last) + (easy ? 0 : Math.max(0, step));
        }
        value = Math.min(value, s.target);
        int n = s.x.hold ? Math.min(6, Math.max(3, (int) Math.ceil(60.0 / value))) : 4;
        int[] out = new int[easy ? (n + 1) / 2 : n];
        java.util.Arrays.fill(out, value);
        return out;
    }

    /**
     * The numbers to aim for: last time plus a little on the weakest sets; with every set at the top of
     * the range, more weight from the bottom of the range again.
     */
    public static Target targets(Exercise x, int sets, int lo, int hi, Entry last, boolean easy) {
        return targets(x, sets, lo, hi, last, easy, 1);
    }

    /** {@code step} comes from the weekly review: 2 more on every set, 1 as usual, 0 repeat, -1 about a tenth less. */
    public static Target targets(Exercise x, int sets, int lo, int hi, Entry last, boolean easy, int step) {
        int n = easy ? (sets + 1) / 2 : sets;
        int[] out = new int[n];
        java.util.Arrays.fill(out, lo);
        if (last == null) return new Target(out, 0, false);
        double kg = x.min ? 0 : last.kg; // kilometres are what came out, not what to aim for
        double[] own = null;
        if (last.kgs != null && !x.min) {
            own = new double[n];
            for (int i = 0; i < n; i++) own[i] = last.kgAt(i);
        }
        int low = min(last.sets);
        for (int i = 0; i < n; i++) out[i] = Math.max(lo, Math.min(hi, i < last.sets.length ? last.sets[i] : low));
        if (easy || lo == hi || step == 0) return new Target(out, kg, own, false);
        if (step < 0) {
            if (kg >= 5) {
                if (own != null) for (int i = 0; i < n; i++) own[i] = Math.floor(own[i] * 0.9 / 2.5) * 2.5;
                return new Target(out, Math.floor(kg * 0.9 / 2.5) * 2.5, own, false);
            }
            for (int i = 0; i < n; i++) out[i] = Math.max(lo, (int) (out[i] * 0.9));
            return new Target(out, kg, own, false);
        }
        if (low >= hi && last.sets.length >= n) {
            if (!x.load || x.min) return new Target(out, kg, true);
            java.util.Arrays.fill(out, lo);
            double plus = step > 1 && kg >= 50 ? 5 : 2.5;
            if (own != null) for (int i = 0; i < n; i++) own[i] += plus;
            return new Target(out, kg + plus, own, false);
        }
        int more = x.reps() ? 1 : hi <= 20 || x.min ? 2 : 5, weakest = min(out);
        for (int i = 0; i < n; i++) if (step > 1 || out[i] == weakest) out[i] = Math.min(hi, out[i] + more);
        return new Target(out, kg, own, false);
    }

    // ---- the weekly review

    /** One exercise of last week against the time before. */
    public static final class Change {
        public static final int NEW = 2;
        public final Exercise x;
        /** {@code before} is null for a new exercise. */
        public final Entry before, after;
        /** 1 stronger, 0 about the same, -1 weaker, or NEW. */
        public final int gain;
        /** What this week does with it, see {@link Training#stepText}. */
        public int step;

        Change(Exercise x, Entry before, Entry after) {
            this.x = x;
            this.before = before;
            this.after = after;
            gain = before == null ? NEW : gain(x, before, after);
        }
    }

    public static final class Review {
        /** first, more, same, lighter, easy or restart. */
        public String mode, goal, why;
        public int days;
        public final List<Change> rows = new ArrayList<Change>();
    }

    /** The mean of the {@code n} strongest sets. */
    private static double top(Entry e, int n) {
        double[] s = new double[e.sets.length];
        for (int i = 0; i < s.length; i++) s[i] = e.exercise != null && exercise(e.exercise).min ? e.sets[i] : e.power(i);
        java.util.Arrays.sort(s);
        double sum = 0;
        for (int i = s.length - n; i < s.length; i++) sum += s[i];
        return sum / n;
    }

    /** Compares the best sets both days have. */
    static int gain(Exercise x, Entry a, Entry b) {
        double ratio;
        if (x.min) {
            ratio = top(b, b.sets.length) * b.sets.length / (top(a, a.sets.length) * a.sets.length);
        } else {
            int n = Math.min(a.sets.length, b.sets.length);
            if (a.kg > 0 != b.kg > 0) return b.kg > a.kg ? 1 : 0;
            ratio = top(b, n) / top(a, n);
        }
        return ratio >= 1.02 ? 1 : ratio <= 0.95 ? -1 : 0;
    }

    /** Last week (Monday to Sunday) against the time before, and what this week does with it. */
    public static Review review(List<Entry> log, LocalDate today, ZoneId z) {
        Review r = new Review();
        LocalDate monday = monday(today);
        long start = monday.atStartOfDay(z).toEpochSecond(), from = monday.minusDays(7).atStartOfDay(z).toEpochSecond();
        java.util.Set<String> seen = new java.util.LinkedHashSet<String>();
        java.util.Set<LocalDate> days = new java.util.HashSet<LocalDate>();
        boolean old = false;
        for (Entry e : log) {
            if (e.at >= start) continue;
            old = true;
            if (e.at < from) continue;
            seen.add(e.exercise);
            if (isMain(e.session)) days.add(day(e, z));
        }
        if (!old) {
            r.mode = "first";
            r.goal = "Your first review comes on Monday";
            r.why = "It compares every exercise of a week with the time before, then sets the numbers for the next week.";
            return r;
        }
        int up = 0, same = 0, down = 0, fresh = 0;
        for (String id : seen) {
            Exercise x = exercise(id);
            if (x.done) continue;
            Change c = new Change(x, last(log, id, from), last(log, id, start));
            r.rows.add(c);
            if (c.gain == 1) up++;
            else if (c.gain == 0) same++;
            else if (c.gain == -1) down++;
            else fresh++;
        }
        r.days = days.size();
        String then;
        if (easyWeek(log, today, z)) {
            r.mode = "easy";
            r.goal = "Easy week: half the sets";
            then = "Every sixth week is easy, so your body can catch up.";
        } else if (seen.isEmpty()) {
            r.mode = "restart";
            r.goal = "Pick up where you left off";
            then = "Repeat your last numbers first. Strength comes back quickly.";
        } else if (down >= 2 && down > up) {
            r.mode = "lighter";
            r.goal = "Take this week a little lighter";
            then = "What went down drops by about a tenth, the rest repeats.";
        } else if (r.days >= 3 && up >= Math.max(1, down)) {
            r.mode = "more";
            r.goal = "Do a little more this week";
            then = "What went up now goes up on every set.";
        } else {
            r.mode = "same";
            r.goal = "Keep building at the same pace";
            then = "Your numbers go up a little where you are ready.";
        }
        for (Change c : r.rows) {
            c.step = "easy".equals(r.mode) || "restart".equals(r.mode) ? 0 : c.gain == -1 ? -1 : "lighter".equals(r.mode) ? 0 : c.gain == 1 && "more".equals(r.mode) ? 2 : 1;
        }
        String parts = "";
        int[] counts = {up, same, down, fresh};
        String[] words = {"went up", "stayed the same", "went down", "new"};
        for (int i = 0; i < 4; i++) if (counts[i] > 0) parts += (parts.isEmpty() ? "" : ", ") + counts[i] + " " + words[i];
        r.why = "You did " + (r.days == 0 ? "no full session" : r.days == 1 ? "one full session" : r.days == 2 ? "two full sessions" : r.days + " full sessions") + " last week. "
                + (parts.isEmpty() ? "" : "Exercises: " + parts + ". ") + then;
        return r;
    }

    /** How this week's first numbers of an exercise change. After it was done once this week it grows as usual. */
    public static int stepOf(List<Entry> log, LocalDate today, Review r, String exercise, ZoneId z) {
        if ("first".equals(r.mode)) return 1;
        LocalDate monday = monday(today);
        for (Entry e : log) if (e.exercise.equals(exercise) && !day(e, z).isBefore(monday) && day(e, z).isBefore(today)) return 1;
        for (Change c : r.rows) if (c.x.id.equals(exercise)) return c.step;
        return "easy".equals(r.mode) || "restart".equals(r.mode) || "lighter".equals(r.mode) ? 0 : 1;
    }

    public static String stepText(int step) {
        return step > 1 ? "More on every set" : step == 1 ? "A little more" : step == 0 ? "Repeat these numbers" : "About a tenth less";
    }

    /** Totals from one day up to, not including, another. */
    public static Sum sum(List<Entry> log, LocalDate from, LocalDate to, ZoneId z) {
        Sum s = new Sum();
        java.util.Set<LocalDate> days = new java.util.HashSet<LocalDate>();
        for (Entry e : log) {
            LocalDate d = day(e, z);
            if (d.isBefore(from) || !d.isBefore(to)) continue;
            days.add(d);
            s.sets += e.sets.length;
            for (int v : e.sets) {
                Exercise x = exercise(e.exercise);
                if (x.hold) s.hold += v;
                else if (x.min) s.cardio += v;
                else if (x.reps()) s.reps += v;
            }
        }
        s.days = days.size();
        return s;
    }

    // ---- weeks

    public static LocalDate day(Entry e, ZoneId z) {
        return Instant.ofEpochSecond(e.at).atZone(z).toLocalDate();
    }

    public static LocalDate monday(LocalDate d) {
        return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** A hard session: a day of rest belongs between two of them. */
    public static boolean isMain(String session) {
        for (String[] s : TrainingPlan.SESSIONS) if (s[0].equals(session)) return !s[4].isEmpty();
        return false;
    }

    /** Three weeks of training without a higher percentage. */
    public static boolean stuck(List<Entry> log, Goal g, LocalDate today, ZoneId z) {
        long until = today.minusDays(21).atStartOfDay(z).toEpochSecond();
        boolean old = false;
        for (Entry e : log) old |= e.at < until;
        double now = progress(g, bests(log, Long.MAX_VALUE));
        return old && now < 100 && progress(g, bests(log, until)) == now;
    }

    /** Weekends stay free. */
    private static final java.util.Set<DayOfWeek> TRAIN_DAYS = java.util.EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);

    /** The coming seven days: Mondays, Wednesdays and Fridays, a day between two main sessions, three in any seven days, the one that waited longest first. */
    private static void upcoming(Plan p, List<Entry> log, LocalDate today, Goal g, boolean skipToday, ZoneId z) {
        List<LocalDate> days = new ArrayList<LocalDate>();
        List<String> done = new ArrayList<String>();
        for (Entry e : log) {
            if (!isMain(e.session)) continue;
            days.add(day(e, z));
            done.add(e.session);
        }
        int boost = stuck(log, g, today, z) ? 2 : 1;
        for (int i = 0; i < 7; i++) {
            LocalDate d = today.plusDays(i);
            if (!TRAIN_DAYS.contains(d.getDayOfWeek())) continue;
            java.util.Set<LocalDate> week = new java.util.HashSet<LocalDate>();
            for (LocalDate x : days) if (!x.isAfter(d) && x.isAfter(d.minusDays(7))) week.add(x);
            if (week.contains(d) || week.contains(d.minusDays(1)) || week.size() >= 3 || (i == 0 && skipToday)) continue;
            String best = null;
            long top = Long.MIN_VALUE;
            for (int r = 0; r < g.focus.length; r++) {
                long ago = 14;
                for (int k = 0; k < done.size(); k++) if (done.get(k).equals(g.focus[r][0])) ago = Math.min(ago, ChronoUnit.DAYS.between(days.get(k), d));
                long score = ago + (3 - r) * boost;
                if (score <= top) continue;
                top = score;
                best = g.focus[r][0];
            }
            p.days.add(d);
            p.sessions.add(best);
            days.add(d);
            done.add(best);
        }
    }

    /** What to do in the next 24 hours, why, and the days after. {@code tired}: last night showed strain.
     * {@code gym}: start times from sleep, or null. {@code minute}: the time now, so a missed morning is not suggested at bedtime. */
    public static Plan recommend(List<Entry> log, LocalDate today, Goal g, boolean tired, NorthStar.Gym gym, int minute, ZoneId z) {
        return recommend(log, today, g, tired, gym, minute, z, false);
    }

    /** {@code skipped}: you marked today as a day without training. */
    public static Plan recommend(List<Entry> log, LocalDate today, Goal g, boolean tired, NorthStar.Gym gym, int minute, ZoneId z, boolean skipped) {
        Plan p = new Plan();
        p.skipped = skipped;
        boolean late = gym != null && minute > gym.finish - 60;
        upcoming(p, log, today, g, tired || late || skipped, z);
        Map<String, Integer> best = bests(log, Long.MAX_VALUE);
        int step = currentStep(g, best);
        String pct = "Your long term " + g.name.toLowerCase(java.util.Locale.US) + " goal is " + Math.round(progress(g, best)) + "% there.";
        List<String> then = new ArrayList<String>();
        for (int i = 0; i < p.days.size(); i++) {
            LocalDate d = p.days.get(i);
            if (!d.isAfter(today)) continue;
            then.add(sessionName(p.sessions.get(i)) + (d.equals(today.plusDays(1)) ? " tomorrow"
                    : " on " + d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US)) + (gym != null && then.isEmpty() ? " at " + NorthStar.clock(gym.start) : ""));
        }
        String two = then.isEmpty() ? null : then.get(0) + (then.size() > 1 ? " and " + then.get(1) : "");
        String started = null;
        boolean yesterday = false;
        for (Entry e : log) {
            if (day(e, z).equals(today) && known(e.session) && !any(e.session)) started = e.session;
            yesterday |= isMain(e.session) && day(e, z).equals(today.minusDays(1));
        }
        if (started != null) {
            java.util.Set<String> ticked = new java.util.HashSet<String>();
            for (Entry e : log) if (day(e, z).equals(today) && e.session.equals(started)) ticked.add(e.exercise);
            int left = items(started).length - doneItems(started, g, ticked);
            p.session = started;
            p.skipped = skipped && left > 0;
            if (left > 0 && !skipped) {
                p.goal = "Finish " + sessionName(started) + " today";
                p.why = "This workout has " + left + " exercise" + (left == 1 ? "" : "s") + " left. " + pct;
                p.week = two == null ? "Then rest." : "Then " + two + ".";
                return p;
            }
            p.state = Plan.REST;
            p.goal = "Rest now, then " + (then.isEmpty() ? "rest" : then.remove(0));
            p.why = (left > 0 ? "You marked today as done with " + left + " exercise" + (left == 1 ? "" : "s") + " left, and what you logged counts. "
                    : sessionName(started) + " is complete. Strength grows in the day or two after a session. ") + pct;
            p.week = then.isEmpty() ? "After that, keep a day between two sessions." : "After that, " + then.get(0) + ".";
            return p;
        }
        if (!p.days.isEmpty() && p.days.get(0).equals(today)) {
            p.session = p.sessions.get(0);
            LocalDate last = null;
            for (Entry e : log) if (e.session.equals(p.session) && (last == null || day(e, z).isAfter(last))) last = day(e, z);
            String at = "", when = "";
            if (gym != null && minute <= gym.start) {
                at = " at " + NorthStar.clock(gym.start);
                if (gym.tired) when = " You slept under 6 hours, so start late and stop two reps before your limit.";
            } else if (gym != null && minute > NorthStar.TRAIN_TO + 60) {
                when = " Your usual 6 to 7 am has passed, so be done by " + NorthStar.clock(gym.finish) + " to protect tonight's sleep.";
            }
            p.goal = "Do " + sessionName(p.session) + " today" + at;
            p.why = (last == null ? "You have not logged it yet. " : "You last did it " + ChronoUnit.DAYS.between(last, today) + " days ago. ")
                    + (step < g.steps.length ? "Its " + helps(g, p.session) + " build towards your next step, " + g.steps[step].x.name.toLowerCase(java.util.Locale.US) + ". " : "") + pct
                    + (stuck(log, g, today, z) ? " Your best holds have not moved for three weeks, so the most useful session comes round sooner." : "") + when;
            p.week = two == null ? "Then a day of rest." : "Then " + two + ", with a day of rest between.";
            return p;
        }
        p.session = g.light;
        p.state = Plan.LIGHT;
        p.goal = "Rest today, then " + (then.isEmpty() ? "a full session next week" : then.remove(0));
        p.why = (skipped ? "You marked today as a day without training. One missed day does not cost strength."
                : tired ? "Your last night shows more strain than usual, so a hard session would cost more than it gives."
                : yesterday ? "You trained yesterday. Your muscles need about 48 hours before the next hard session."
                : today.getDayOfWeek().getValue() >= 6 ? "Weekends stay free. Your training days are Monday, Wednesday and Friday."
                : !TRAIN_DAYS.contains(today.getDayOfWeek()) ? "Your training days are Monday, Wednesday and Friday."
                : late ? "It is too late for a hard session today. It would cost you sleep."
                : "You did three full sessions in the last seven days. That is enough.") + (skipped ? " " : " " + sessionName(g.light) + " is fine if you feel fresh. ") + pct;
        p.week = then.isEmpty() ? "Keep a day of rest between two sessions." : "After that, " + then.get(0) + ".";
        return p;
    }

    /** What to say about a session in a list: what it does for the goal, else its size. */
    public static String about(Goal g, String session) {
        int n = items(session).length;
        String help = helps(g, session);
        return !help.isEmpty() ? help : n == 0 ? "Add what you do as you go" : n + " exercises";
    }

    /** The exercises of a main session that help this goal. */
    public static String helps(Goal g, String session) {
        for (String[] f : g.focus) if (f[0].equals(session)) return f[1];
        return "";
    }

    /** Every sixth week since the first workout has half the sets. */
    public static boolean easyWeek(List<Entry> log, LocalDate today, ZoneId z) {
        if (log.isEmpty()) return false;
        LocalDate first = day(log.get(0), z);
        for (Entry e : log) if (day(e, z).isBefore(first)) first = day(e, z);
        return Math.floorMod(ChronoUnit.WEEKS.between(monday(first), monday(today)), 6L) == 5;
    }

    /** Training days per week for the {@code n} weeks ending with this one. */
    public static double[] daysPerWeek(List<Entry> log, LocalDate today, ZoneId z, int n) {
        double[] out = new double[n];
        java.util.Set<LocalDate> days = new java.util.HashSet<LocalDate>();
        for (Entry e : log) days.add(day(e, z));
        for (LocalDate d : days) {
            long ago = ChronoUnit.WEEKS.between(monday(d), monday(today));
            if (ago >= 0 && ago < n) out[n - 1 - (int) ago]++;
        }
        return out;
    }
}
