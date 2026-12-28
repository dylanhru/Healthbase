package app.openring.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Which reminders the watch shows today and tomorrow. The phone knows what is logged, so it decides; the watch asks again
 * right before each one, and only shows what is still due. Times are minutes from today's midnight, tomorrow starts at 1440.
 */
public final class WatchReminders {
    private WatchReminders() {}

    static final int DAY = 1440, DAY_STARTS = 240, BEFORE_MEAL = 180;

    public static final class Reminder {
        /** What it is about, also the page the watch opens: food, fibre, coffee, train, steps, weight, pressure, stress. */
        public final String about, title, text;
        public final int at;

        Reminder(String about, int at, String title, String text) {
            this.about = about;
            this.at = at;
            this.title = title;
            this.text = text;
        }
    }

    /** What is known now. Unknown numbers are NaN, unknown times -1. */
    public static final class Now {
        /** The minute now, and 1 for Monday to 7 for Sunday. */
        public int minute, weekday;
        /** Minutes of today's food notes. */
        public List<Integer> meals = new ArrayList<Integer>();
        public boolean weighed, pressed, felt, trained, resting, noCoffee;
        public double fibre = Double.NaN, fibreGoal = Double.NaN, steps = Double.NaN, stepGoal = Double.NaN;
        /** What would cover the missing fibre. */
        public String fibreIdea = "";
        /** Last minute for caffeine, and the start of the planned session today and tomorrow. */
        public int coffeeUntil = -1, trainToday = -1, trainTomorrow = -1;
        public String session = "";
    }

    public static List<Reminder> due(Map<String, Integer> set, Now n) {
        List<Reminder> all = new ArrayList<Reminder>(), out = new ArrayList<Reminder>();
        if (set.get("w_on") == 0) return out;
        for (int d = 0; d < 2; d++) {
            boolean today = d == 0;
            int day = d * DAY;
            meal(all, set, n, day, "w_breakfast", "Breakfast?", DAY);
            meal(all, set, n, day, "w_lunch", "Lunch?", BEFORE_MEAL);
            meal(all, set, n, day, "w_dinner", "Dinner?", BEFORE_MEAL);
            int at = set.get("w_fibre");
            double left = n.fibreGoal - (Double.isNaN(n.fibre) ? 0 : n.fibre);
            if (at > 0 && !Double.isNaN(n.fibreGoal) && (!today || left >= 1)) {
                all.add(new Reminder("fibre", day + at, "Fibre", today ? "About " + Math.round(left) + " g to go. " + (n.fibreIdea.isEmpty() ? "" : "That is roughly " + n.fibreIdea + ".") : "How much is still to go today?"));
            }
            int lead = set.get("w_coffee");
            if (lead > 0 && n.coffeeUntil > 0 && !(today && n.noCoffee)) {
                all.add(new Reminder("coffee", day + n.coffeeUntil - lead, "Last coffee", "Caffeine after " + clock(n.coffeeUntil) + " can cut into your sleep."));
            }
            int start = today ? n.trainToday : n.trainTomorrow;
            lead = set.get("w_train");
            if (lead > 0 && start > 0 && !(today && (n.trained || n.resting))) {
                all.add(new Reminder("train", day + start - lead, today && !n.session.isEmpty() ? n.session : "Workout", "Planned for " + clock(start) + "."));
            }
            at = set.get("w_steps");
            double more = n.stepGoal - n.steps;
            if (at > 0 && !(today && (Double.isNaN(more) || more <= 0))) {
                all.add(new Reminder("steps", day + at, "Steps", today ? String.format(java.util.Locale.US, "%,d to go, about %d minutes of walking.", Math.round(more), Math.max(1, Math.round(more / 100))) : "How many are left today?"));
            }
            int on = set.get("w_weight_day"), weekday = (n.weekday - 1 + d) % 7 + 1;
            if (on == 0 || on == weekday) once(all, set, "w_weight", day, today && n.weighed, "weight", "Weigh yourself", "Before breakfast it compares best.");
            once(all, set, "w_pressure", day, today && n.pressed, "pressure", "Blood pressure", "Sit still for five minutes first.");
            once(all, set, "w_stress", day, today && n.felt, "stress", "How do you feel?", "One tap for your stress today.");
        }
        for (Reminder r : all) if (r.at > n.minute && r.at < n.minute + DAY && !quiet(set, r.at)) out.add(r);
        Collections.sort(out, new Comparator<Reminder>() {
            @Override
            public int compare(Reminder a, Reminder b) {
                return a.at - b.at;
            }
        });
        return out;
    }

    private static void once(List<Reminder> all, Map<String, Integer> set, String key, int day, boolean done, String about, String title, String text) {
        int at = set.get(key);
        if (at > 0 && !done) all.add(new Reminder(about, day + at, title, text));
    }

    /** @param window minutes before the reminder in which a food note answers it, never longer than since 4 am */
    private static void meal(List<Reminder> all, Map<String, Integer> set, Now n, int day, String key, String title, int window) {
        int at = set.get(key);
        if (at == 0) return;
        if (day == 0) for (int m : n.meals) if (m >= Math.max(DAY_STARTS, at - window) && m <= Math.max(at, n.minute)) return;
        all.add(new Reminder("food", day + at, title, "Say what you had, or tap Later."));
    }

    /** The quiet hours usually go over midnight. */
    static boolean quiet(Map<String, Integer> set, int at) {
        int from = set.get("w_quiet_from"), to = set.get("w_quiet_to"), m = at % DAY;
        if (from == 0 || from == to) return false;
        return from < to ? m >= from && m < to : m >= from || m < to;
    }

    private static String clock(int m) {
        return app.openring.core.analysis.NorthStar.clock(m);
    }
}
