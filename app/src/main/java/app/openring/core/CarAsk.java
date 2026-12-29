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
