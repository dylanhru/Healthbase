package app.openring.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Short sentences from the car that the phone can log at once, without waiting for the Mac: a known drink, a weight, a blood
 * pressure, the same meal as usual, the last coffee, and taking the last one back. Anything longer or unclear stays a note,
 * so nothing is guessed here.
 */
public final class CarQuick {
    private CarQuick() {}

    public static final String CAFFEINE = "caffeine", WEIGHT = "weight", PRESSURE = "pressure", SAME = "food", LAST_COFFEE = "mark", BACK = "back";
    /** Meals by the clock, as minutes of the day: from, to. */
    public static final int[] BREAKFAST = {240, 660}, LUNCH = {660, 900}, DINNER = {1020, 1380};

    public static final class Log {
        public final String kind;
        /** Caffeine: mg. Weight: kg. Pressure: upper, lower and pulse (0 when not said). Same meal: from and to, or -1 for around now. */
        public final double a, b, c;
        /** The drink, or the meal that was named. */
        public final String name;

        Log(String kind, double a, double b, double c, String name) {
            this.kind = kind;
            this.a = a;
            this.b = b;
            this.c = c;
            this.name = name;
        }
    }

    private static final String FILL = " (i|ive|a|an|the|my|me|just|had|have|having|drank|log|add|one|another|please|is|was|at|of|it|for|today|now) ";
    private static final Pattern KG = Pattern.compile("^(?:weight|weigh|weighed)? ?(\\d{2,3}(?:\\.\\d)?) ?(?:kg|kilo|kilos|kilogram|kilograms)?$");
    private static final Pattern BP = Pattern.compile("^(?:blood pressure|bp) (\\d{2,3}) (?:over |on |slash )?(\\d{2,3})(?: (?:pulse|heart rate) (\\d{2,3}))?$");

    static String plain(String said) {
        String s = said == null ? "" : said.toLowerCase(Locale.US).replace("\u2019", "").replace("'", "").replace(",", ".").replace("/", " slash ");
        s = s.replaceAll("(\\d) point (\\d)", "$1.$2").replaceAll("[^a-z0-9. ]", " ").replaceAll("\\.(?!\\d)", " ").replaceAll("\\s+", " ").trim();
        return s;
    }

    private static String core(String plain) {
        String s = " " + plain + " ", was;
        do {
            was = s;
            s = s.replaceAll(FILL, " ");
        } while (!s.equals(was));
        return s.trim();
    }

    /** What to log at once, or null when the sentence is a note for the Mac. */
    public static Log read(String said) {
        String p = plain(said), s = core(p);
        if (s.isEmpty()) return null;
        if (p.matches("(please )?(take|took) (that|it|this) back|undo( that| it| this)?( please)?|scratch that|delete that|remove that|cancel that")) return new Log(BACK, 0, 0, 0, "");
        if (s.equals("double espresso")) return new Log(CAFFEINE, 126, 0, 0, "Double espresso");
        if (s.equals("pre workout") || s.equals("preworkout")) return new Log(CAFFEINE, 272, 0, 0, "Pre-workout");
        if (p.matches("(that was |this was |that is |thats )?(my |the )?last (coffee|caffeine|espresso)( today| for today)?|no more (coffee|caffeine)( today| for today)?")) return new Log(LAST_COFFEE, 0, 0, 0, "");
        if (s.matches("(same|usual)( (breakfast|lunch|dinner))?( again| as usual| as always)?")) {
            int[] w = s.contains("breakfast") ? BREAKFAST : s.contains("lunch") ? LUNCH : s.contains("dinner") ? DINNER : new int[] {-1, -1};
            return new Log(SAME, w[0], w[1], 0, s.contains("breakfast") ? "breakfast" : s.contains("lunch") ? "lunch" : s.contains("dinner") ? "dinner" : "meal");
        }
        Matcher m = BP.matcher(s);
        if (m.matches()) {
            int up = Integer.parseInt(m.group(1)), low = Integer.parseInt(m.group(2)), pulse = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
            if (up >= 60 && up <= 260 && low >= 30 && low <= 160 && up > low && (pulse == 0 || pulse >= 30 && pulse <= 220)) return new Log(PRESSURE, up, low, pulse, "");
            return null;
        }
        m = KG.matcher(s);
        if (m.matches() && (s.contains("weigh") || s.contains("k"))) { // a bare number could be anything
            double kg = Double.parseDouble(m.group(1));
            if (kg >= 25 && kg <= 300) return new Log(WEIGHT, kg, 0, 0, "");
        }
        return null;
    }

    /**
     * The meal eaten most often at this time of day. {@code said} and {@code minute} (of the day it was eaten) are the food
     * notes of the last weeks, newest first; with {@code from} below 0 the two hours around {@code now} count. Null when none fits.
     */
    public static String usual(String[] said, int[] minute, int from, int to, int now) {
        if (from < 0) {
            from = now - 120;
            to = now + 120;
        }
        java.util.Map<String, int[]> count = new java.util.LinkedHashMap<String, int[]>();
        java.util.Map<String, String> words = new java.util.HashMap<String, String>();
        for (int i = 0; i < said.length; i++) {
            if (minute[i] < from || minute[i] >= to || said[i] == null || said[i].length() > 90) continue;
            String key = said[i].toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
            if (key.isEmpty()) continue;
            if (!count.containsKey(key)) {
                count.put(key, new int[1]);
                words.put(key, said[i]);
            }
            count.get(key)[0]++;
        }
        String best = null;
        for (java.util.Map.Entry<String, int[]> e : count.entrySet()) if (best == null || e.getValue()[0] > count.get(best)[0]) best = e.getKey();
        return best == null ? null : words.get(best);
    }

    /** What is read out after a quick log. {@code what} is the meal that was found, for the same meal. */
    public static String done(Log l, String what) {
        String undo = " Say take that back to undo.";
        if (l.kind.equals(CAFFEINE)) return "Logged: " + l.name + ", " + Math.round(l.a) + " mg of caffeine." + undo;
        if (l.kind.equals(WEIGHT)) return "Logged: weight " + (l.a == Math.rint(l.a) ? String.valueOf((long) l.a) : String.valueOf(l.a)) + " kg." + undo;
        if (l.kind.equals(PRESSURE)) return "Logged: blood pressure " + Math.round(l.a) + " over " + Math.round(l.b) + (l.c > 0 ? ", pulse " + Math.round(l.c) : "") + "." + undo;
        if (l.kind.equals(LAST_COFFEE)) return "No more caffeine today. Say take that back to open it again.";
        if (l.kind.equals(SAME)) return what == null ? "No usual " + l.name + " found yet, so nothing is logged. Say what you had." : "Logged: " + what + "." + undo;
        return "";
    }

    /** What is read out after taking the last one back. {@code what}: what it was, or null when there was nothing. */
    public static String back(String what) {
        return what == null ? "There is nothing from this drive to take back." : "Taken back: " + what + ".";
    }
}
