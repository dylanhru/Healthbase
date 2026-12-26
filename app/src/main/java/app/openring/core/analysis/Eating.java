package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Calories in against calories out, and eating habits to keep an eye on. For the North Star of the Food page.
 * Food logs miss food and wearables are rough about energy, so a change in body weight over four weeks goes
 * before both. Never a calorie target, and never a reason to eat less for somebody who is light already.
 * The same rules as Healthbase's eating.py; both are tested with the same examples.
 */
public final class Eating {
    private Eating() {}

    /** kcal; a day with less logged is most likely missing meals. */
    public static final int FULL_DAY = 1000;
    /** kcal a day: less than CLOSE between two rough numbers says nothing, and from LARGE a deficit holds back muscle. */
    private static final int CLOSE = 300, LARGE = 500;
    /** kcal a day behind one kg in four weeks. */
    private static final double PER_KG = 7700 / 28.0;
    /** Percent of body weight in four weeks; less is water and chance. */
    private static final double TREND = 1.5;

    private static final Pattern NOT_ALCOHOL = Pattern.compile("\\b(ginger beer|root beer|wine vinegar|(alcohol free|non alcoholic|zero alcohol) \\w+)\\b"),
            ALCOHOL = Pattern.compile("\\b(beers?|wines?|ciders?|vodka|gin|whisky|whiskey|rum|tequila|cocktails?|champagne|prosecco|lager)\\b"),
            NOT_TREAT = Pattern.compile("\\b(rice cakes?|(stir|air) fried|(coke|cola|lemonade) zero|zero sugar \\w+|diet (coke|cola|lemonade))\\b"),
            TREAT = Pattern.compile("\\b(chips|fries|fried|burgers?|pizzas?|kebabs?|chocolates?|loll(y|ies)|cand(y|ies)|cakes?|dough?nuts?|donuts?|biscuits?|cookies?|ice cream|soft drinks?|coke|cola|lemonade|energy drinks?|pastr(y|ies))\\b");

    /** Something eaten: days ago, minute of the day, kcal or NaN while unknown, and its words. */
    public static final class Note {
        final int day, minute;
        final double kcal;
        final String text;

        public Note(int day, int minute, double kcal, String text) {
            this.day = day;
            this.minute = minute;
            this.kcal = kcal;
            this.text = text;
        }
    }

    public static final class Facts {
        /** kcal burned by moving, on the newest seven known days of the last four weeks, today left out. */
        public List<Double> active = new ArrayList<Double>();
        /** kcal a day at rest; kg; kg gained in four weeks; grams of fibre on a complete day. NaN when unknown. */
        public double rest = Double.NaN, kg = Double.NaN, change = Double.NaN, fibre = Double.NaN;
        /** A body mass index under 20. */
        public boolean light, lowBp;
        /** Days with a late meal. */
        public int late, fibreGoal = 30;
    }

    public static final class Summary {
        public String title, why, todo;
        public List<String> habits = new ArrayList<String>();
    }

    /**
     * kcal on a normal day. The ring counts only clear movement: digesting food adds about a tenth, and even a
     * day spent sitting takes 1.4 times the energy at rest (FAO/WHO).
     */
    public static double burned(double rest, List<Double> active) {
        double sum = 0;
        for (double a : active) sum += a;
        return Math.max(1.4 * rest, 1.1 * rest + sum / active.size());
    }

    private static String near(double v, int to) {
        return String.format(Locale.US, "%,d", (int) (v / to + 0.5) * to);
    }

    private static String plain(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    public static boolean alcohol(String text) {
        return ALCOHOL.matcher(NOT_ALCOHOL.matcher(plain(text)).replaceAll(" ")).find();
    }

    public static boolean treat(String text) {
        return TREAT.matcher(NOT_TREAT.matcher(plain(text)).replaceAll(" ")).find();
    }

    /** How often something was eaten that day; what follows within an hour belongs to the same meal. */
    private static int times(List<Note> notes, int day) {
        List<Integer> at = new ArrayList<Integer>();
        for (Note x : notes) if (x.day == day && !(x.kcal < 100)) at.add(x.minute < 240 ? x.minute + 1440 : x.minute);
        Collections.sort(at);
        int n = 0, last = -999;
        for (int m : at) {
            if (m - last > 60) n++;
            last = m;
        }
        return n;
    }

    /** {@code notes}: the last seven days, today included as day 0. */
    public static Summary summary(List<Note> notes, Facts f) {
        double[] kcal = new double[7];
        boolean[] any = new boolean[7], drank = new boolean[7], treated = new boolean[7];
        for (Note x : notes) {
            drank[x.day] |= alcohol(x.text);
            treated[x.day] |= treat(x.text);
            if (Double.isNaN(x.kcal)) continue;
            any[x.day] = true;
            kcal[x.day] += x.kcal;
        }
        int full = 0, low = 0, few = 0, drinks = 0, treats = 0;
        double eaten = 0;
        for (int i = 0; i < 7; i++) {
            if (drank[i]) drinks++;
            if (treated[i]) treats++;
            if (i == 0 || !any[i]) continue;
            if (kcal[i] < FULL_DAY) {
                low++;
                continue;
            }
            full++;
            eaten += kcal[i];
            if (times(notes, i) < 3) few++;
        }
        eaten = full >= 3 ? eaten / full : Double.NaN;
        double burn = f.active.size() >= 3 ? burned(f.rest, f.active) : Double.NaN, diff = eaten - burn, gap = 0;
        boolean logged = !Double.isNaN(diff), weighed = !Double.isNaN(f.change) && !Double.isNaN(f.kg);
        int log = diff <= -CLOSE ? -1 : diff >= CLOSE ? 1 : 0, way = log;
        Summary s = new Summary();
        if (weighed) {
            double percent = f.change / f.kg * 100;
            way = percent <= -TREND ? -1 : percent >= TREND ? 1 : 0;
            gap = Math.abs(f.change) * PER_KG;
            s.title = way < 0 ? "You are in a calorie deficit" : way > 0 ? "You are in a calorie excess" : "Your calories are in balance";
            s.why = way == 0 ? "Your weight is steady over four weeks." : "Your weight " + (way < 0 ? "fell" : "rose") + " by " + String.format(Locale.US, "%.1f", Math.abs(f.change))
                    + " kg in four weeks. That is about " + near(gap, 50) + " kcal a day " + (way < 0 ? "less" : "more") + " than you burn.";
            if (logged && log < way) s.why += " Your food log adds up to less than that, so some food is probably missing from it.";
            else if (logged && log > way) s.why += " Your food log adds up to more than that, so its estimates are probably too high.";
        } else if (logged) {
            gap = Math.abs(diff);
            s.title = way < 0 ? "You are likely in a calorie deficit" : way > 0 ? "You are likely in a calorie excess" : "Your calories look balanced";
            s.why = "Your " + full + " complete days average about " + near(eaten, 50) + " kcal and you burn about " + near(burn, 50) + ". "
                    + (way == 0 ? "The two are close." : "That is about " + near(gap, 50) + " kcal a day " + (way < 0 ? "less" : "more") + " than you burn.")
                    + " Both are rough, and food logs often miss something.";
        } else {
            s.title = "Deficit or excess: not known yet";
            String need = full < 3 ? "three complete days of food" : "", more = Double.isNaN(f.rest) ? "your weight" : f.active.size() < 3 ? "three days with your ring on" : "";
            s.why = "This needs " + need + (need.isEmpty() || more.isEmpty() ? "" : " and ") + more + "." + (full < 3 ? " You have " + full + " complete " + (full == 1 ? "day" : "days") + " of food." : "");
        }
        if (!Double.isNaN(burn) && any[0]) s.why += " So far today you ate about " + near(kcal[0], 50) + " kcal. On a normal day you burn about " + near(burn, 50) + ".";

        if (!weighed && !logged) {
            s.todo = "Log every meal and drink today." + (Double.isNaN(f.rest) ? "" : " Weigh yourself twice this week as well. Your weight is the best check.");
        } else {
            if (way < 0 && (gap >= LARGE || f.light)) {
                s.todo = "Eat more. " + (f.light ? "You are light for your height already. " : "A deficit this large can hold back muscle growth. ")
                        + "Add a serve of rice, pasta or bread to two meals, and yoghurt with nuts as a snack.";
            } else if (way < 0) {
                s.todo = "A small deficit is fine if you want to lose some weight. If not, add a snack such as yoghurt with nuts and a banana.";
            } else if (way > 0) {
                s.todo = f.light ? "That suits you, because you are light for your height."
                        : "A small excess helps you build muscle. If you do not want to gain weight, have a smaller serve of grains at dinner and water in place of sweet drinks.";
            } else {
                s.todo = "Keep your meals as they are.";
            }
            if (!weighed) s.todo += " Weigh yourself twice this week to confirm it.";
        }

        List<String> h = new ArrayList<String>();
        if (low >= 2) h.add(low + " days show under 1,000 kcal. Add any meal you did not log. If that was all you ate, it is too little, so plan three proper meals.");
        if (few >= 3) h.add("You ate only once or twice on " + few + " days. Add a snack or a small breakfast." + (f.lowBp ? " Smaller meals more often also suit low blood pressure." : ""));
        if (f.late >= 2) h.add("You ate a meal close to bedtime on " + f.late + " of 7 days. Have dinner earlier, or keep it light.");
        if (full >= 3 && f.fibre < 0.8 * f.fibreGoal) h.add("Your fibre averages " + Math.round(f.fibre) + " of " + f.fibreGoal + " g. Add beans, oats or fruit with the skin on, a little more each week.");
        if (drinks >= 3) h.add("You had alcohol on " + drinks + " of 7 days. Keep at least four days without it.");
        if (treats >= 4) h.add("You had sweets, soft drinks or fried food on " + treats + " of 7 days. Swap one for fruit, nuts or yoghurt.");
        if (h.isEmpty()) h.add(full >= 3 ? "Nothing stands out this week." : "Too few complete days to judge your habits yet.");
        s.habits.addAll(h.subList(0, Math.min(3, h.size())));
        return s;
    }
}
