package app.openring.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.openring.core.analysis.AllScreens;
import app.openring.core.analysis.Combine;
import app.openring.core.analysis.Eating;
import app.openring.core.analysis.NorthStar;
import app.openring.core.analysis.Sleeps;
import app.openring.core.training.Training;

/** Turns the stored days into the numbers the North Star rules read. Always about today, whatever day a page shows. */
public final class Facts {
    /** Goals per page, null where there is none. Training is separate because it depends on the picked goal. */
    public NorthStar.Star sleep, screen, ready, activity, caffeine, body, live, coverage;
    /** The sleep goal to show: last night in the morning, tonight from noon. {@link #sleep} is always tonight. */
    public NorthStar.Star sleepNow;
    private boolean dinnerOver;
    /** Days since the last night with the ring, -1 without one in two weeks. */
    public int ringAge = -1;
    /** Last night showed strain: no hard session today. */
    public boolean tired;
    /** When to train, from the last nights. */
    public NorthStar.Gym gym;
    /** Tonight's bedtime goal, null without nights. */
    private NorthStar.Bed bed;
    /** What the meals are built around, and the session two days from now. */
    private NorthStar.Diet diet = new NorthStar.Diet();
    private int after = NorthStar.NEVER;

    /** Energy burned and weight, for the calorie balance. */
    private final Eating.Facts eating = new Eating.Facts();
    private final NorthStar.Signs signs = new NorthStar.Signs();

    /** This week in numbers, food read fresh so a meal just logged counts at once. */
    private NorthStar.Signs signs(Context c) {
        List<double[]> meals = meals(c);
        double[] kcal = new double[7], fibre = fibre(c);
        for (double[] m : meals) if (!Double.isNaN(m[2])) kcal[(int) m[0]] += m[2];
        signs.full = 0;
        double sum = 0, grams = 0;
        int known = 0;
        for (int i = 1; i < 7; i++) {
            if (kcal[i] < Eating.FULL_DAY) continue;
            signs.full++;
            sum += kcal[i];
            if (Double.isNaN(fibre[i])) continue;
            grams += fibre[i];
            known++;
        }
        signs.kcal = signs.full == 0 ? Double.NaN : sum / signs.full;
        signs.fibre = known == 0 ? Double.NaN : grams / known;
        signs.fibreGoal = diet.fibre;
        signs.late = NorthStar.lateDays(meals, bed);
        diet.fibreNow = fibre[0];
        return signs;
    }

    /** Grams per day, today first; NaN when nothing is known. */
    private static double[] fibre(Context c) {
        List<app.openring.core.analysis.FoodLog.Entry> all = Food.entries(c);
        double[] out = new double[7];
        for (int i = 0; i < 7; i++) out[i] = app.openring.core.analysis.FoodLog.fibre(all, Food.dayStart(i), i == 0 ? Long.MAX_VALUE : Food.dayStart(i - 1));
        return out;
    }

    /** Steps so far today and the target, NaN when unknown. */
    public double stepsNow = Double.NaN, stepGoal = Double.NaN;

    /** The last minute of the day for caffeine, -1 without a bedtime goal. */
    public int coffeeUntil() {
        return bed == null ? -1 : Math.floorMod(bed.goal - NorthStar.CAFFEINE_HOURS * 60, 1440);
    }

    /** {grams of fibre today, the target}, read fresh. */
    public double[] fibreToday(Context c) {
        signs(c);
        return new double[] {diet.fibreNow, diet.fibre};
    }

    /** {average of the complete days or NaN, the target}. */
    /** How an earlier day of eating went, from that day's meals only. */
    public List<String> foodDay(List<double[]> meals, double grams) {
        return NorthStar.foodDay(meals, grams, diet.fibre, bed);
    }

    public double[] fibreAverage(Context c) {
        return new double[] {signs(c).fibre, diet.fibre};
    }

    /** The three goals of the overview. */
    public List<NorthStar.Top> overview(Context c, NorthStar.Star train) {
        return NorthStar.overview(signs(c), stars(c, train));
    }

    /** What needs no thought now, by factor: "done today", "on track" or null. */
    public String[] settled(Context c, NorthStar.Star train) {
        return NorthStar.settled(signs(c), stars(c, train));
    }

    private NorthStar.Star[] stars(Context c, NorthStar.Star train) {
        NorthStar.Signs s = signs(c);
        return new NorthStar.Star[] {sleepNow, food(c), NorthStar.fibre(s.fibre, Double.isNaN(diet.fibreNow) ? 0 : diet.fibreNow, diet.fibre, dinnerOver), train, ready, caffeine, screen, activity, NorthStar.weight(diet.trend, dinnerOver)};
    }

    /** How each factor stands, by its number in {@link NorthStar}. */
    public NorthStar.Found[] found(Context c) {
        return NorthStar.judge(signs(c));
    }

    /** This week's numbers for the overview's tiles. */
    public NorthStar.Signs week(Context c) {
        return signs(c);
    }

    /** The training plan as a goal for its page and the overview. */
    public static NorthStar.Star train(Training.Plan p, List<Training.Entry> log, LocalDate today, ZoneId z) {
        long gap = 14;
        for (Training.Entry e : log) gap = Math.min(gap, ChronoUnit.DAYS.between(Training.day(e, z), today));
        return new NorthStar.Star(p.goal, p.why, p.week, p.state != Training.Plan.GO ? 0 : gap >= 4 ? 2 : 1)
                .done(p.state == Training.Plan.GO ? "" : p.state == Training.Plan.REST && !p.skipped ? "done today" : "rest day");
    }

    /** Deficit or excess, and the habits to watch. Worked out when it is shown, like {@link #food}. */
    public Eating.Summary eating(Context c) {
        NorthStar.Signs s = signs(c);
        eating.late = s.late;
        eating.fibre = s.fibre;
        eating.fibreGoal = diet.fibre;
        eating.lowBp = diet.lowBp;
        List<Eating.Note> notes = new ArrayList<Eating.Note>();
        meals(c, notes);
        return Eating.summary(notes, eating);
    }

    /** Food eaten in the last seven days as {days ago, minute, kcal}. */
    private static List<double[]> meals(Context c) {
        return meals(c, new ArrayList<Eating.Note>());
    }

    /** The same with its words added to {@code notes}. */
    private static List<double[]> meals(Context c, List<Eating.Note> notes) {
        ZoneId z = ZoneId.systemDefault();
        ZonedDateTime t = ZonedDateTime.now(z);
        LocalDate day = t.minusHours(Caffeine.DAY_STARTS).toLocalDate();
        List<double[]> meals = new ArrayList<double[]>();
        for (app.openring.core.analysis.FoodLog.Entry e : Food.eaten(c, Food.entries(c), false)) {
            ZonedDateTime at = Instant.ofEpochSecond(e.at).atZone(z);
            long ago = ChronoUnit.DAYS.between(at.minusHours(Caffeine.DAY_STARTS).toLocalDate(), day);
            if (ago < 0 || ago >= 7) continue;
            int m = at.getHour() * 60 + at.getMinute();
            meals.add(new double[] {ago, m, (e.low + e.high) / 2});
            notes.add(new Eating.Note((int) ago, m, (e.low + e.high) / 2, e.said + " " + e.foods));
        }
        return meals;
    }

    /** Today's nap is marked as taken. */
    public static boolean napped(Context c) {
        return Prefs.of(c).napped() == LocalDate.now().toEpochDay();
    }

    /** The sleep goal is about a nap, or today's is marked: its button belongs there. */
    public boolean aboutNap(Context c) {
        return napped(c) || sleepNow != null && (sleepNow.goal + sleepNow.missed).contains(" nap");
    }

    /** Today is marked as a day without training. */
    public static boolean rests(Context c) {
        return Prefs.of(c).restDay() == LocalDate.now().toEpochDay();
    }

    private static int minute() {
        ZonedDateTime t = ZonedDateTime.now(ZoneId.systemDefault());
        return t.getHour() * 60 + t.getMinute();
    }

    /** The goal of the Food page. Worked out when it is shown, so a meal just logged counts at once. */
    public NorthStar.Star food(Context c) {
        signs(c);
        return NorthStar.food(meals(c), bed, minute(), diet);
    }

    /** The meals that suit your sleep, training and weight: today's, or tomorrow's once dinner time has passed. */
    public List<NorthStar.Meal> menu(Context c) {
        return NorthStar.nextMenu(meals(c), bed, minute(), diet, after);
    }

    public boolean menuIsTomorrow() {
        return NorthStar.dinnerPassed(bed, minute());
    }

    /** {grams of protein a day, kg}, or null without a weight. */
    public int[] protein() {
        return Double.isNaN(diet.kg) ? null : new int[] {NorthStar.protein(diet), (int) Math.round(diet.kg)};
    }

    /** Reads the database and the caffeine log, so call it from a worker thread. */
    public static Facts load(Context c, JSONObject watch, JSONObject watchLive, RightNow now, Screens.Info screens, List<Training.Entry> log, List<double[]> weights) {
        Facts f = new Facts();
        ZoneId z = ZoneId.systemDefault();
        ZonedDateTime t = ZonedDateTime.now(z);
        LocalDate today = t.toLocalDate();
        int minute = t.getHour() * 60 + t.getMinute();
        Db db = Db.get(c);

        List<NorthStar.Night> nights = new ArrayList<NorthStar.Night>();
        for (int age = 0; age < 14; age++) {
            LocalDate day = today.minusDays(age);
            double[] first = null;
            List<double[]> others = new ArrayList<double[]>();
            for (String row : db.nightsJson(day.toString(), day.toString(), false)) {
                JSONObject o = Json.parse(row);
                double[] p = o == null ? null : piece(o, day, z);
                if (p == null) continue;
                if (o.optBoolean("main")) first = p;
                else others.add(p);
            }
            if (first != null && f.ringAge < 0) f.ringAge = age;
            JSONObject w = watch == null || first != null ? null : watch.optJSONObject(day.toString());
            if (w != null) first = piece(w, day, z); // only the watch was worn
            org.json.JSONArray more = first == null || w == null || !others.isEmpty() ? null : w.optJSONArray("naps");
            for (int i = 0; more != null && i < more.length(); i++) {
                double[] p = more.optJSONObject(i) == null ? null : piece(more.optJSONObject(i), day, z);
                if (p != null) others.add(p);
            }
            NorthStar.Night n = first == null ? null : Sleeps.night(age, first, others);
            if (n != null) nights.add(n);
        }
        java.util.Collections.sort(nights, new java.util.Comparator<NorthStar.Night>() {
            @Override
            public int compare(NorthStar.Night a, NorthStar.Night b) {
                return a.age - b.age;
            }
        });
        NorthStar.Bed bed = NorthStar.bedtime(nights);
        int age = nights.isEmpty() ? -1 : nights.get(0).age;
        f.gym = NorthStar.gym(nights);

        Map<String, JSONObject> days = new HashMap<String, JSONObject>();
        for (String[] r : db.daysJson(today.minusDays(29).toString(), today.toString())) {
            JSONObject o = Json.parse(r[1]);
            if (o != null) days.put(r[0], o);
        }
        List<String> signs = new ArrayList<String>();
        if (age == 0 || age == 1) {
            LocalDate d = today.minusDays(age);
            signs = NorthStar.strain(both(days, watch, d, "hrv"), mean(days, watch, today, 30, "hrv"), both(days, watch, d, "rhr"), mean(days, watch, today, 30, "rhr"),
                    both(days, watch, d, "temp_dev"), nights.get(0).slept());
        }
        // one night under 5 hours is reason enough to move a hard session
        f.tired = signs.size() >= 2 || (age == 0 && nights.get(0).slept() < 300);
        // before 4 am, "tomorrow" is the day that has just begun
        List<LocalDate> planned = Training.recommend(log, today, Workouts.goal(c), f.tired, f.gym, minute, z, rests(c)).days;
        LocalDate first = t.minusHours(4).toLocalDate();
        boolean train = planned.contains(first.plusDays(1)), did = false;
        for (Training.Entry e : log) did |= Training.day(e, z).equals(first) && Training.isMain(e.session);
        NorthStar.Diet diet = f.diet;
        // a missed morning session changes nothing about breakfast
        if (did || (minute <= NorthStar.TRAIN_TO + 60 && planned.contains(first))) diet.train = f.gym.start;
        if (train) diet.then = f.gym.start;
        if (planned.contains(first.plusDays(2))) f.after = f.gym.start;
        diet.day = first.toEpochDay();
        for (int i = 1; i < 29 && f.eating.active.size() < 7; i++) {
            double burned = Json.d(days.get(first.minusDays(i).toString()), "active_kcal");
            if (burned > 0) f.eating.active.add(burned);
        }
        diet.fibre = Prefs.of(c).sex() == 1 ? 25 : 30; // Australian advice: 30 g for men, 25 g for women
        diet.lowBp = Prefs.of(c).lowBp();
        NorthStar.Signs s = f.signs;
        s.rest = rests(c);
        s.sessions = 0;
        s.gap = 14;
        List<LocalDate> trained = new ArrayList<LocalDate>();
        for (Training.Entry e : log) {
            LocalDate on = Training.day(e, z);
            s.gap = Math.min(s.gap, ChronoUnit.DAYS.between(on, today));
            if (Training.isMain(e.session) && on.isAfter(today.minusDays(7)) && !trained.contains(on)) trained.add(on);
        }
        s.sessions = trained.size();
        for (NorthStar.Night n : nights) {
            if (n.age >= 7) continue;
            s.slept.add(n.slept());
            s.wakes.add(n.wake);
        }
        s.last = age == 0 ? nights.get(0).slept() : -1;
        if (age == 0 || age == 1) {
            s.strained = 0;
            for (String x : signs) if (!x.startsWith("you slept")) s.strained++;
        }
        if (weights != null && !weights.isEmpty()) {
            double mean = app.openring.core.analysis.BodyWeight.average(weights, today, z), change = app.openring.core.analysis.BodyWeight.change(weights, today, 28, z);
            diet.kg = Double.isNaN(mean) ? weights.get(weights.size() - 1)[1] : mean;
            diet.trend = Double.isNaN(change) ? 0 : change / diet.kg * 100;
            double tall = Prefs.of(c).heightCm() / 100.0;
            f.eating.kg = diet.kg;
            f.eating.light = diet.kg / (tall * tall) < 20;
            f.eating.rest = app.openring.core.analysis.Wellness.bmr(Prefs.of(c).age(), Prefs.of(c).sex(), diet.kg);
            if (f.eating.light) diet.trend = Math.min(diet.trend, 0); // light already: never a reason to eat less
            s.kg = diet.kg;
            if (System.currentTimeMillis() / 1000.0 - weights.get(weights.size() - 1)[0] < 15 * 86400) {
                s.trend = diet.trend;
                f.eating.change = change;
            }
        }
        NorthStar.Morning early = Prefs.of(c).demo() ? new NorthStar.Morning(450, 390, "Team breakfast") : Mornings.first(c, first.plusDays(1));
        int by = NorthStar.wakeBy(train ? f.gym.start : NorthStar.NEVER, early);
        if (bed != null && by < bed.wake) bed = NorthStar.bedtime(nights, by, 1);
        f.bed = bed;
        diet.wake = age == 0 ? nights.get(0).wake : bed == null ? 420 : bed.wake;
        diet.slept = age == 0 ? nights.get(0).slept() : -1;
        f.sleep = NorthStar.sleep(nights, train ? f.gym.start : NorthStar.NEVER, minute, early);
        f.sleepNow = NorthStar.sleepNow(nights, f.sleep, minute, napped(c));
        f.dinnerOver = NorthStar.afterDinner(minute, bed);
        f.ready = NorthStar.evening(NorthStar.ready(age, signs), true, minute, age);
        f.body = NorthStar.evening(NorthStar.body(age, mean(days, watch, today, 7, "rhr"), mean(days, watch, today, 30, "rhr"), mean(days, watch, today, 7, "hrv"), mean(days, watch, today, 30, "hrv")), false, minute, age);

        List<Integer> steps = new ArrayList<Integer>();
        int haveNights = 0, haveSteps = 0;
        for (int i = 0; i <= 7; i++) {
            double v = both(days, watch, today.minusDays(i), "steps");
            if (i > 0 && !Double.isNaN(v)) steps.add((int) v);
            if (i < 7 && !Double.isNaN(v)) haveSteps++;
            if (i < 7 && !Double.isNaN(both(days, watch, today.minusDays(i), "asleep_min"))) haveNights++;
        }
        double sofar = both(days, watch, today, "steps");
        if (!steps.isEmpty()) {
            s.steps = 0;
            for (int v : steps) s.steps += v / (double) steps.size();
        }
        f.stepsNow = sofar;
        if (!steps.isEmpty()) f.stepGoal = NorthStar.stepTarget(s.steps);
        f.activity = NorthStar.activity(Double.isNaN(sofar) ? 0 : (int) sofar, steps, minute);
        f.coverage = NorthStar.coverage(haveNights, haveSteps);

        List<int[]> drinks = new ArrayList<int[]>();
        LocalDate caffeineDay = t.minusHours(Caffeine.DAY_STARTS).toLocalDate();
        for (String[] e : Caffeine.recent(c, 60)) {
            ZonedDateTime at = Instant.ofEpochSecond(Long.parseLong(e[0])).atZone(z);
            long ago = ChronoUnit.DAYS.between(at.minusHours(Caffeine.DAY_STARTS).toLocalDate(), caffeineDay);
            if (ago < 0 || ago >= 7 || !e[1].matches("\\d{1,6}")) continue;
            drinks.add(new int[] {(int) ago, at.getHour() * 60 + at.getMinute(), Integer.parseInt(e[1])});
        }
        int[] near = NorthStar.lateCaffeine(drinks, bed);
        s.mild = near[0];
        s.bad = near[1];
        s.over = near[2];
        f.caffeine = NorthStar.caffeine(Caffeine.todayMg(c), drinks, bed, minute, Caffeine.done(c));

        if (screens != null && screens.days.length >= 8) {
            int n = screens.days.length, full = 0;
            double[] total = new double[7], scroll = new double[7];
            double game = 0;
            for (int i = 0; i < 7; i++) {
                AllScreens.Day x = screens.days[n - 2 - i];
                total[i] = x.total;
                scroll[i] = x.scroll;
                if (!Double.isNaN(x.total)) full++;
                game += screens.days[n - 1 - i].game;
            }
            List<AllScreens.Night> late = new ArrayList<AllScreens.Night>();
            for (AllScreens.Night x : screens.nights) if (x.wake.isAfter(today.minusDays(14))) late.add(x);
            double[] before = new double[Math.min(7, late.size())];
            for (int i = 0; i < before.length; i++) before[i] = late.get(late.size() - 1 - i).bed;
            double now2 = screens.days[n - 1].scroll;
            s.beforeBed = AllScreens.mean(before);
            s.scroll = AllScreens.mean(scroll);
            s.lateNights = screens.lateNights;
            s.screens = full > 0;
            s.screen = AllScreens.mean(total);
            f.screen = NorthStar.screen(AllScreens.mean(total), AllScreens.mean(scroll), Double.isNaN(now2) ? 0 : now2, full, AllScreens.mean(before), bed, game, screens.lateNights, minute);
        }

        double unix = System.currentTimeMillis() / 1000.0, ring = now == null ? Double.NaN : now.hrAt;
        JSONArray last = watchLive == null ? null : watchLive.optJSONArray("last");
        f.live = NorthStar.live((unix - ring) / 3600, last == null ? Double.NaN : (unix - last.optDouble(0)) / 3600);
        return f;
    }

    /** A sleep as {start, end, asleep} in minutes from midnight of its day, null when a time is missing. */
    public static double[] piece(JSONObject o, LocalDate day, ZoneId z) {
        double a = Json.d(o, "start"), b = Json.d(o, "end"), asleep = Json.d(o, "asleep_min");
        if (Double.isNaN(a) || !(b > a) || Double.isNaN(asleep)) return null;
        double midnight = day.atStartOfDay(Json.zone(o, z)).toEpochSecond();
        return new double[] {(a - midnight) / 60, (b - midnight) / 60, asleep};
    }

    private static double both(Map<String, JSONObject> days, JSONObject watch, LocalDate d, String field) {
        JSONObject w = watch == null ? null : watch.optJSONObject(d.toString());
        double r = Json.d(days.get(d.toString()), field), v = Json.d(w, field);
        if ("rhr".equals(field)) {
            boolean ring = false;
            for (JSONObject o : days.values()) ring |= !Double.isNaN(Json.d(o, field)); // the last 30 days
            return Combine.alone(r, v, ring);
        }
        return "steps".equals(field) ? Combine.steps(r, v, Json.d(w, "ring_only_steps")) : Combine.average(r, v);
    }

    private static double mean(Map<String, JSONObject> days, JSONObject watch, LocalDate today, int n, String field) {
        double[] v = new double[n];
        for (int i = 0; i < n; i++) v[i] = both(days, watch, today.minusDays(i), field);
        return AllScreens.mean(v);
    }
}
