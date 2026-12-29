package app.openring.core;

import java.util.Locale;

/** Questions asked in the car. A sentence is either a question about your own numbers, which is answered, or a note, which is saved. */
public final class CarAsk {
    private CarAsk() {}

    /** What can be asked. The names from SLEEP on are the names of the numbers the phone also sends to the watch. */
    public static final String SCORE = "score", GOAL = "goal", WORKOUT = "workout", UNKNOWN = "unknown";
    public static final String SLEEP = "Sleep", FIBRE = "Fibre", FOOD = "Food", CAFFEINE = "Caffeine", STEPS = "Steps", RESTING = "Resting HR", HRV = "HRV", WEIGHT = "Weight", PRESSURE = "Blood pressure";
    public static final String HELP = "You can ask about your score, sleep, steps, fibre, food, caffeine, weight, heart rate, blood pressure, workout or next goal. Nothing was saved.";

    private static final String[] STARTS = {"what", "whats", "how", "when", "which", "did i", "do i", "have i", "am i", "is my", "are my", "should i", "can i", "tell me", "show me", "read me", "give me"};
    /** The first word that fits decides, so the more exact ones come first. */
    private static final String[][] WORDS = {
        {PRESSURE, "blood pressure"}, {RESTING, "heart rate", "resting", "pulse"}, {HRV, "hrv", "variability"},
        {FIBRE, "fibre", "fiber"}, {CAFFEINE, "caffeine", "coffee", "espresso"}, {STEPS, "steps", "walk"}, {WEIGHT, "weigh", "weight", "kilo"},
        {WORKOUT, "workout", "training", "train", "exercise", "gym"}, {SLEEP, "sleep", "slept", "night", "bed"},
        {FOOD, "calorie", "kcal", "eaten", "eat", "ate", "food"}, {SCORE, "score", "doing", "my day", "today"}, {GOAL, "goal", "next", "should i do", "north star", "focus"}};

    private static String plain(String said) {
        return said == null ? "" : said.toLowerCase(Locale.US).replace("\u2019", "").replace("'", "").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** True when the sentence asks something. What was eaten or done starts differently and stays a note. */
    public static boolean question(String said) {
        String s = plain(said);
        for (String w : STARTS) if (s.equals(w) || s.startsWith(w + " ")) return true;
        return false;
    }

    /** What a question is about, {@link #UNKNOWN} for one that cannot be answered, or null for a note. */
    public static String topic(String said) {
        if (!question(said)) return null;
        String s = " " + plain(said) + " ";
        for (String[] w : WORDS) for (int i = 1; i < w.length; i++) if (s.contains(" " + w[i]) ) return w[0];
        return UNKNOWN;
    }

    /** One number as a sentence to read out. Nothing is made up when the number is missing. */
    public static String number(String name, String value, String sub) {
        String what = RESTING.equals(name) ? "Resting heart rate" : name;
        if (value == null || value.trim().isEmpty() || value.contains("--")) return "There is no number for " + what.toLowerCase(Locale.US) + " yet.";
        String tail = sub == null || sub.trim().isEmpty() ? "" : (FOOD.equals(name) || sub.startsWith("of ") || sub.startsWith("beats") ? " " : ", ") + sub.trim();
        return what + ": " + value.trim() + tail + ".";
    }

    /** True when a question is about the last days and not about today. */
    public static boolean week(String said) {
        String s = " " + plain(said) + " ";
        return s.contains(" week") || s.contains(" 7 days ") || s.contains(" seven days ") || s.contains(" lately ") || s.contains(" recently ") || s.contains(" average ") || s.contains(" on average ");
    }

    /** The numbers that are kept day by day, so a week of them can be told. */
    public static boolean byDay(String name) {
        return SLEEP.equals(name) || STEPS.equals(name) || CAFFEINE.equals(name) || RESTING.equals(name) || HRV.equals(name);
    }

    private static String amount(String name, double v) {
        if (SLEEP.equals(name)) return (int) (Math.round(v) / 60) + " h " + (int) (Math.round(v) % 60) + " min";
        if (STEPS.equals(name)) return String.format(Locale.US, "%,d steps", Math.round(v));
        if (CAFFEINE.equals(name)) return Math.round(v) + " mg";
        if (HRV.equals(name)) return Math.round(v) + " ms";
        return Math.round(v) + " beats per minute";
    }

    /**
     * The last seven days of one number: the average, the lowest and the highest, and how many days have a number.
     * {@code days} holds NaN where a day is missing, or is null when this number is not kept by the day.
     */
    public static String week(String name, double[] days) {
        String what = RESTING.equals(name) ? "Resting heart rate" : name;
        if (days == null) return "For the week I have sleep, steps, caffeine, resting heart rate and HRV. " + what + " is only there for today.";
        double sum = 0, low = Double.NaN, high = Double.NaN;
        int n = 0;
        for (double d : days) {
            if (Double.isNaN(d) || d <= 0 && !CAFFEINE.equals(name)) continue;
            sum += d;
            n++;
            if (Double.isNaN(low) || d < low) low = d;
            if (Double.isNaN(high) || d > high) high = d;
        }
        if (n == 0) return "There are no numbers for " + what.toLowerCase(Locale.US) + " in the last 7 days.";
        String per = SLEEP.equals(name) ? " a night" : STEPS.equals(name) || CAFFEINE.equals(name) ? " a day" : "";
        String days7 = n + (n == 1 ? " day" : " days");
        if (n == 1) return what + " in the last 7 days: " + amount(name, sum) + ", from 1 day only.";
        return what + " in the last 7 days: " + amount(name, sum / n) + per + " on average, from " + amount(name, low) + " to " + amount(name, high) + ", over " + days7 + ".";
    }

    /** The few sentences for the start of a morning drive. Parts that are not known are left out; null when nothing is known. */
    public static String brief(String sleep, String sleepSub, String goal, String workout) {
        StringBuilder b = new StringBuilder();
        if (sleep != null && !sleep.trim().isEmpty() && !sleep.contains("--")) b.append("You slept ").append(sleep.trim()).append(". ");
        if (goal != null && !goal.trim().isEmpty()) b.append("Today: ").append(goal.trim()).append(goal.trim().endsWith(".") ? " " : ". ");
        if (workout != null && !workout.trim().isEmpty()) b.append(workout.trim()).append(workout.trim().endsWith(".") ? " " : ". ");
        return b.length() == 0 ? null : "Good morning. " + b.toString().trim();
    }

    /** The score of the day, from 0 to 100, or that there is none yet. */
    public static String score(int score) {
        return score < 0 ? "There is no score yet today." : "Your score today is " + score + " of 100.";
    }

    /** A goal with its reason, as one sentence each. */
    public static String goal(String goal, String why) {
        if (goal == null || goal.trim().isEmpty()) return "There is no goal yet today.";
        String g = goal.trim(), w = why == null ? "" : why.trim();
        return g + (g.endsWith(".") ? "" : ".") + (w.isEmpty() ? "" : " " + w + (w.endsWith(".") ? "" : "."));
    }
}
