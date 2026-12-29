package app.openring.core;

/** What Healthbase says in the car. Android Auto reads these aloud, so they are short and say what to do. */
public final class CarNote {
    private CarNote() {}

    /** The states Android Auto reports: nothing, a car that runs Android itself, a phone shown on the car's screen. */
    public static final int NONE = 0, BUILT_IN = 1, PROJECTED = 2;
    public static final String ASK = "What did you eat, drink or do? Answer and it is saved as a note.";
    private static final int LONGEST = 80;

    /** Only a phone shown on the car's screen counts. Anything unknown is not a car. */
    public static boolean driving(int state) {
        return state == PROJECTED;
    }

    /** The answer to what was said. Nothing is claimed when nothing was heard. */
    public static String answer(String said) {
        String s = said == null ? "" : said.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return "Nothing was heard, so nothing is saved. Answer again.";
        if (s.length() > LONGEST) s = s.substring(0, LONGEST - 1).trim() + "\u2026";
        return "Saved: " + s + ". Answer again for another note.";
    }
}
