package app.openring.core.analysis;

/** When the bedtime reminder comes and what it says. The same rules as bedtime.py in Healthbase. */
public final class Bedtime {
    private Bedtime() {}

    /** Without nights to work a goal out from: 10 pm, in minutes from the midnight before the coming morning. */
    static final int NO_GOAL = -120;
    /** Percent, at or below which the ring should charge before the night. */
    static final int LOW = 30;

    /** Bedtime goal in minutes from the midnight before the coming morning. {@code times} are the sleep goal's, or null. */
    public static int goal(int[] times) {
        return times == null || times.length < 3 ? NO_GOAL : times[0];
    }

    public static String title(int[] times) {
        return times == null || times.length < 3 ? "Wear your ring to bed tonight" : "Be in bed by " + NorthStar.clock(times[0]);
    }

    /** {@code ringAge}: days since the last night with the ring, -1 when there is none in two weeks. {@code battery}: percent, -1 when not known. */
    public static String text(int[] times, int ringAge, int battery) {
        String s = battery >= 0 && battery <= LOW ? "Your ring has " + battery + "% left. Charge it now, then put it on for the night."
                : ringAge < 0 ? "Put your ring on now. It has no night from the last two weeks."
                : ringAge >= 2 ? "Put your ring on now. Its last night was " + ringAge + " days ago." : "Put your ring on now.";
        return times == null || times.length < 3 ? s : s + " Set your alarm for " + NorthStar.clock(times[2]) + ".";
    }
}
