package app.openring.ui;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.openring.core.WatchReminders;
import app.openring.core.WatchSettings;
import app.openring.core.analysis.FoodLog;
import app.openring.core.analysis.NorthStar;
import app.openring.core.analysis.Stress;
import app.openring.core.training.Training;
import app.openring.data.Caffeine;
import app.openring.data.Facts;
import app.openring.data.Food;
import app.openring.data.Json;
import app.openring.data.Prefs;
import app.openring.data.WatchLink;
import app.openring.data.Workouts;

/** Today in one JSON object for the watch: numbers, goals, what can be logged with one tap, the workout, reminders and settings. */
public final class WatchDay {
    private WatchDay() {}

    private static final int USUAL = 12, DAYS = 30;

    /** Reads the database and the sync folder, so call it from a worker thread. */
    public static JSONObject json(Context c) {
        ZoneId z = ZoneId.systemDefault();
        ZonedDateTime now = ZonedDateTime.now(z);
        LocalDate today = now.toLocalDate();
        int minute = now.getHour() * 60 + now.getMinute();
        DayData d = DayData.load(c, today);
        JSONObject o = new JSONObject();
        put(o, "at", now.toEpochSecond());
        put(o, "demo", Prefs.of(c).demo());
        put(o, "app", version(c)); // the watch compares its own version with this one
        Facts f = d.facts;
        Training.Goal goal = Workouts.goal(c);
        Training.Plan plan = Training.recommend(d.workouts, today, goal, f != null && f.tired, f == null ? null : f.gym, minute, z, Facts.rests(c));

        JSONArray tiles = new JSONArray(), stars = new JSONArray();
        double[] kcal = FoodLog.sum(Food.eaten(c, d.notes, false), Food.dayStart(0), Long.MAX_VALUE);
        double asleep = d.both("asleep_min"), steps = f == null ? Double.NaN : f.stepsNow;
        tile(tiles, "Sleep", Double.isNaN(asleep) || asleep <= 0 ? "--" : NorthStar.hm(asleep), "last night", Ui.SLEEP, d.bothSeries("asleep_min", 7));
        if (f != null) {
            NorthStar.Star train = Facts.train(plan, d.workouts, today, z);
            put(o, "score", NorthStar.overall(NorthStar.scores(f.week(c))));
            for (NorthStar.Top t : f.overview(c, train)) star(stars, "", t.goal, (t.missed + " " + t.why).trim(), t.about[0]);
            star(stars, "Food", f.food(c), NorthStar.FOOD);
            star(stars, "Sleep", f.sleepNow, NorthStar.SLEEP);
            star(stars, "Caffeine", f.caffeine, NorthStar.CAFFEINE);
            star(stars, "Steps", f.activity, NorthStar.ACTIVITY);
            star(stars, "Recovery", f.ready, NorthStar.READY);
            star(stars, "Training", train, NorthStar.TRAIN);
            double[] fibre = f.fibreToday(c);
            tile(tiles, "Fibre", Math.round(Double.isNaN(fibre[0]) ? 0 : fibre[0]) + " g", "of " + Math.round(fibre[1]) + " g", FoodPage.COLOR, null);
            put(o, "fibre", Double.isNaN(fibre[0]) ? 0 : (int) Math.round(fibre[0]));
            put(o, "fibre_goal", (int) Math.round(fibre[1]));
        }
        tile(tiles, "Food", kcal == null || Double.isNaN(kcal[0]) ? "0" : String.format(Locale.US, "%,.0f", (kcal[0] + kcal[1]) / 2), "kcal so far", FoodPage.COLOR, null);
        tile(tiles, "Caffeine", Caffeine.todayMg(c) + " mg", Caffeine.done(c) ? "done for today" : "of " + Caffeine.LIMIT_MG + " mg", Pages.CAFFEINE_COLOR, Caffeine.perDay(c, 7));
        tile(tiles, "Steps", Double.isNaN(steps) ? "--" : String.format(Locale.US, "%,.0f", steps), f == null || Double.isNaN(f.stepGoal) ? "today" : String.format(Locale.US, "of %,.0f", f.stepGoal), Ui.ACTIVE, d.bothSeries("steps", 7));
        tile(tiles, "Resting HR", num(d.both("rhr"), "%.0f"), "beats per minute", Ui.HEART, d.bothSeries("rhr", 7));
        tile(tiles, "HRV", num(d.both("hrv"), "%.0f ms"), "last night", Ui.READY, d.bothSeries("hrv", 7));
        double kg = d.weights.isEmpty() ? Double.NaN : d.weights.get(d.weights.size() - 1)[1];
        if (!Double.isNaN(kg)) tile(tiles, "Weight", num(kg, "%.1f kg"), day(d.weights.get(d.weights.size() - 1)[0], z), Ui.GOOD, null);
        double[] bp = d.pressures.isEmpty() ? null : d.pressures.get(d.pressures.size() - 1);
        if (bp != null) tile(tiles, "Blood pressure", (int) bp[1] + "/" + (int) bp[2], day(bp[0], z), Ui.HEART, null);
        put(o, "tiles", tiles);
        put(o, "stars", stars);
        put(o, "kg", Double.isNaN(kg) ? Prefs.of(c).weightKg() : kg);
        if (bp != null) put(o, "bp", (int) bp[1] + "/" + (int) bp[2]);
        put(o, "no_coffee", Caffeine.done(c));
        put(o, "rest_day", Facts.rests(c));
        JSONArray levels = new JSONArray();
        for (String l : Stress.LEVELS) levels.put(l);
        put(o, "levels", levels);

        JSONArray drinks = new JSONArray();
        for (int i = 0; i < Pages.DRINKS.length; i++) {
            JSONObject x = new JSONObject();
            put(x, "name", Pages.DRINKS[i]);
            put(x, "note", i == 1 ? Pages.PRE : Pages.DRINKS[i]);
            put(x, "mg", Pages.MG[i]);
            drinks.put(x);
        }
        put(o, "drinks", drinks);
        food(o, Food.eaten(c, d.notes, false), z);
        put(o, "notes", WatchLink.notes(c));
        put(o, "train", train(c, d.workouts, goal, plan, today, z));
        reminders(o, c, d, plan, now, minute);
        JSONObject set = new JSONObject();
        for (String[] s : WatchSettings.ALL) put(set, s[0], Prefs.of(c).watchSet(s[0]));
        put(o, "set", set);
        JSONObject out = new JSONObject();
        put(out, "day", o);
        return out;
    }

    private static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static void put(JSONObject o, String k, Object v) {
        Json.put(o, k, v);
    }

    private static String num(double v, String format) {
        return Double.isNaN(v) ? "--" : String.format(Locale.US, format, v);
    }

    private static String day(double at, ZoneId z) {
        LocalDate d = Instant.ofEpochSecond((long) at).atZone(z).toLocalDate();
        return d.equals(LocalDate.now()) ? "today" : d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.US));
    }

    private static void tile(JSONArray to, String name, String value, String sub, int color, double[] week) {
        JSONObject t = new JSONObject();
        put(t, "name", name);
        put(t, "value", value);
        put(t, "sub", sub);
        put(t, "color", color);
        if (week != null) {
            JSONArray w = new JSONArray();
            boolean any = false;
            for (double v : week) {
                w.put((Object) (Double.isNaN(v) ? JSONObject.NULL : (Object) Math.round(v)));
                any |= !Double.isNaN(v) && v > 0;
            }
            if (any) put(t, "week", w);
        }
        to.put(t);
    }

    private static void star(JSONArray to, String name, NorthStar.Star s, int about) {
        if (s != null) star(to, name, s.goal, (s.missed + " " + s.why).trim(), about);
    }

    private static void star(JSONArray to, String name, String goal, String why, int about) {
        JSONObject s = new JSONObject();
        put(s, "name", name);
        put(s, "goal", goal);
        put(s, "why", why);
        put(s, "about", about);
        to.put(s);
    }

    /** Today's food, and what is eaten often, for one tap logging. */
    private static void food(JSONObject o, List<FoodLog.Entry> notes, ZoneId z) {
        JSONArray today = new JSONArray(), usual = new JSONArray();
        long start = Food.dayStart(0), from = Food.dayStart(DAYS);
        final Map<String, int[]> count = new LinkedHashMap<String, int[]>();
        Map<String, String> words = new HashMap<String, String>();
        List<FoodLog.Entry> all = new ArrayList<FoodLog.Entry>(notes);
        Collections.sort(all, new Comparator<FoodLog.Entry>() {
            @Override
            public int compare(FoodLog.Entry a, FoodLog.Entry b) {
                return Long.compare(b.at, a.at);
            }
        });
        for (FoodLog.Entry e : all) {
            if (e.at >= start) {
                JSONObject x = new JSONObject();
                put(x, "at", e.at);
                put(x, "said", e.said);
                if (e.known()) put(x, "kcal", (int) Math.round((e.low + e.high) / 2));
                if (!Double.isNaN(e.fibre)) put(x, "fibre", (int) Math.round(e.fibre));
                today.put(x);
            }
            if (e.id.isEmpty() || e.at < from || e.said.equals(FoodLog.PHOTO) || e.said.length() > 90) continue;
            String key = e.said.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            if (key.isEmpty()) continue;
            if (!count.containsKey(key)) {
                count.put(key, new int[1]);
                words.put(key, e.said);
            }
            count.get(key)[0]++;
        }
        List<String> keys = new ArrayList<String>(count.keySet()); // newest first, and the sort keeps that order among equals
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return count.get(b)[0] - count.get(a)[0];
            }
        });
        for (String k : keys.subList(0, Math.min(USUAL, keys.size()))) usual.put(words.get(k));
        put(o, "food", today);
        put(o, "usual", usual);
    }

    /** Every session with today's targets and what is done, the suggested one named. The same numbers as on the Train page. */
    private static JSONObject train(Context c, List<Training.Entry> log, Training.Goal g, Training.Plan plan, LocalDate today, ZoneId z) {
        JSONObject o = new JSONObject(), moves = new JSONObject();
        put(o, "session", plan.session);
        put(o, "state", plan.state);
        put(o, "goal", plan.goal);
        put(o, "why", plan.why);
        JSONArray sessions = new JSONArray();
        long midnight = today.atStartOfDay(z).toEpochSecond();
        boolean easy = Training.easyWeek(log, today, z);
        Training.Review rev = Training.review(log, today, z);
        for (String[] s : Training.sessions()) {
            JSONArray rows = new JSONArray();
            String[][] items = Training.items(s[0]);
            String[] ids = Training.rows(log, s[0], app.openring.data.Workouts.picks(c), z);
            for (int k = 0; k < items.length; k++) {
                String[] it = items[k];
                Training.Exercise x;
                Training.Target t;
                if ("skill".equals(it[0])) {
                    Training.Step step = Training.today(g, log, s[0], today, z);
                    x = step.x;
                    Training.Entry last = Training.last(log, x.id, midnight);
                    t = new Training.Target(Training.skillSets(step, Training.best(Training.bests(log, midnight), x.id), last == null ? null : last.sets, easy, Training.stepOf(log, today, rev, x.id, z)), 0, false);
                } else {
                    x = Training.exercise(ids[k]);
                    t = Training.targets(x, Integer.parseInt(it[1]), Integer.parseInt(it[2]), Integer.parseInt(it[3]), Training.last(log, x.id, midnight), easy, Training.stepOf(log, today, rev, x.id, z));
                }
                Training.Entry done = null;
                for (Training.Entry e : log) if (e.session.equals(s[0]) && e.exercise.equals(x.id) && Training.day(e, z).equals(today)) done = e;
                JSONObject row = new JSONObject();
                put(row, "x", x.id);
                put(row, "sets", ints(t.sets));
                put(row, "kg", done == null ? t.kgAt(0) : done.sets.length < t.sets.length && t.kgs != null ? t.kgAt(done.sets.length) : done.kgAt(done.sets.length - 1));
                put(row, "done", ints(done == null ? new int[0] : done.sets));
                rows.put(row);
                if (moves.has(x.id)) continue;
                JSONObject m = new JSONObject();
                put(m, "name", x.name);
                put(m, "kind", x.hold ? "hold" : x.min ? "min" : x.done ? "done" : "reps");
                put(m, "load", x.load);
                JSONArray cues = new JSONArray();
                for (String cue : x.cues) cues.put(cue);
                put(m, "cues", cues);
                put(moves, x.id, m);
            }
            if (rows.length() == 0) continue;
            JSONObject one = new JSONObject();
            put(one, "id", s[0]);
            put(one, "name", s[1]);
            put(one, "rows", rows);
            sessions.put(one);
        }
        put(o, "sessions", sessions);
        put(o, "moves", moves);
        return o;
    }

    private static JSONArray ints(int[] v) {
        JSONArray a = new JSONArray();
        for (int x : v) a.put(x);
        return a;
    }

    private static void reminders(JSONObject o, Context c, DayData d, Training.Plan plan, ZonedDateTime now, int minute) {
        WatchReminders.Now n = new WatchReminders.Now();
        ZoneId z = now.getZone();
        LocalDate today = now.toLocalDate();
        n.minute = minute;
        n.weekday = today.getDayOfWeek().getValue();
        for (FoodLog.Entry e : d.notes) {
            ZonedDateTime t = Instant.ofEpochSecond(e.at).atZone(z);
            if (t.toLocalDate().equals(today)) n.meals.add(t.getHour() * 60 + t.getMinute());
        }
        for (double[] w : d.weights) n.weighed |= Instant.ofEpochSecond((long) w[0]).atZone(z).toLocalDate().equals(today);
        for (double[] p : d.pressures) n.pressed |= Instant.ofEpochSecond((long) p[0]).atZone(z).toLocalDate().equals(today);
        n.felt = d.stress != null && d.stress.felt.containsKey(today);
        n.resting = Facts.rests(c);
        n.noCoffee = Caffeine.done(c);
        for (Training.Entry e : d.workouts) n.trained |= Training.isMain(e.session) && Training.day(e, z).equals(today);
        if (d.facts != null) {
            double[] fibre = d.facts.fibreToday(c);
            n.fibre = fibre[0];
            n.fibreGoal = fibre[1];
            double left = fibre[1] - (Double.isNaN(fibre[0]) ? 0 : fibre[0]);
            if (left >= 1) n.fibreIdea = NorthStar.fibreIdea(left);
            n.steps = Double.isNaN(d.facts.stepsNow) ? 0 : d.facts.stepsNow;
            n.stepGoal = d.facts.stepGoal;
            n.coffeeUntil = d.facts.coffeeUntil();
            if (d.facts.gym != null) {
                if (plan.days.contains(today) && plan.state == Training.Plan.GO) n.trainToday = d.facts.gym.start;
                if (plan.days.contains(today.plusDays(1))) n.trainTomorrow = d.facts.gym.start;
            }
        }
        if (plan.session != null) n.session = Training.sessionName(plan.session);
        Map<String, Integer> set = new HashMap<String, Integer>();
        for (String[] s : WatchSettings.ALL) set.put(s[0], Prefs.of(c).watchSet(s[0]));
        JSONArray out = new JSONArray();
        for (WatchReminders.Reminder r : WatchReminders.due(set, n)) {
            JSONObject x = new JSONObject();
            put(x, "about", r.about);
            put(x, "at", today.atStartOfDay().plusMinutes(r.at).atZone(z).toEpochSecond());
            put(x, "title", r.title);
            put(x, "text", r.text);
            out.put(x);
        }
        put(o, "reminders", out);
    }
}
