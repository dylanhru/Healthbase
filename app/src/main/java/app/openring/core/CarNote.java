package app.openring.core;

/** What Healthbase says in the car. Android Auto reads these aloud, so they are short and say what to do. */
public final class CarNote {
    private CarNote() {}

    /** The states Android Auto reports: nothing, a car that runs Android itself, a phone shown on the car's screen. */
    public static final int NONE = 0, BUILT_IN = 1, PROJECTED = 2;
    public static final String ASK = "Tell me what you ate, drank or did, or ask about your day.";
    /** Said when the app on the car's screen cannot listen by itself. */
    public static final String VIA_MESSAGE = "Tap the Healthbase message at the top of the screen, then speak.";
    private static final int LONGEST = 80;

    /** Only a phone shown on the car's screen counts. Anything unknown is not a car. */
    public static boolean driving(int state) {
        return state == PROJECTED;
    }

    /** A reminder as one message: what it is about, then what to do. */
    public static String reminder(String title, String text) {
        String t = title == null ? "" : title.trim(), x = text == null ? "" : text.trim();
        if (t.isEmpty()) return x;
        return t + (t.endsWith("?") || t.endsWith(".") || t.endsWith("!") ? "" : ".") + (x.isEmpty() ? "" : " " + x);
    }

    /** The answer to what was said. Nothing is claimed when nothing was heard. */
    public static String answer(String said) {
        String s = said == null ? "" : said.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return "Nothing was heard, so nothing is saved. Answer again.";
        if (s.length() > LONGEST) s = s.substring(0, LONGEST - 1).trim() + "\u2026";
        return "Saved: " + s + ". Answer again for another note.";
    }
}
