package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Sleep outside the main night: going back to sleep after an early wake up, and naps. The same rules as
 * Healthbase's naps.py: change both together. A piece is {start, end, asleep} in minutes, start and end
 * counted from midnight of the day it ends on, so a start before midnight is negative.
 */
public final class Sleeps {
    private Sleeps() {}

    /** Begun before 5 am and at least an hour asleep: a night, however long a nap was. */
    static final int NIGHT_BEFORE = 300, NIGHT_MIN = 60;
    /** A main sleep begun at 9 am or later is no night: the night was not recorded. */
    static final int DAYTIME = 540;
    /** Up for 3 hours at most and asleep again before 11 am: still the same night's rest. */
    static final int AGAIN_WITHIN = 180, AGAIN_BEFORE = 660;

    /** Which piece of a day is its night: the longest, but a nap never beats a short night. */
    public static int main(List<double[]> pieces) {
        int best = -1;
        boolean found = false;
        for (int i = 0; i < pieces.size(); i++) {
            double[] p = pieces.get(i);
            boolean night = p[0] < NIGHT_BEFORE && p[2] >= NIGHT_MIN;
            if (best < 0 || night && !found || night == found && p[2] > pieces.get(best)[2]) best = i;
            found |= night;
        }
        return best;
    }

    static boolean again(double end, double start) {
        return start >= end && start - end <= AGAIN_WITHIN && start < AGAIN_BEFORE;
    }

    /** What to call a sleep next to its night (null: no night that day). */
    public static String kind(double[] night, double[] piece) {
        if (night == null) return "Nap";
        return again(night[1], piece[0]) ? "Back to sleep" : piece[0] < night[0] ? "Earlier sleep" : "Nap";
    }

    /** What a nap of this length does; {@code end} is the minute of the day it ended. */
    public static String verdict(double asleep, double end) {
        return (asleep <= 35 ? "Short naps like this make you more alert without leaving you groggy."
                : asleep < 75 ? "Naps of this length can leave you groggy for half an hour. Then you are more alert than before."
                : "Long enough for a whole sleep cycle, so it makes up for lost sleep too.")
                + (end >= 960 ? " It ended after 4 pm, so falling asleep tonight can take longer." : "");
    }

    /** The night as the goals see it: a second sleep moves the wake up time and adds to the night, naps count apart. Null when it was no night. */
    public static NorthStar.Night night(int age, double[] first, List<double[]> others) {
        if (first[0] >= DAYTIME) return null;
        double wake = first[1], asleep = first[2], extra = 0;
        List<double[]> rest = new ArrayList<double[]>(others);
        Collections.sort(rest, new Comparator<double[]>() {
            @Override
            public int compare(double[] a, double[] b) {
                return Double.compare(a[0], b[0]);
            }
        });
        for (double[] p : rest) {
            if (again(wake, p[0])) {
                wake = p[1];
                asleep += p[2];
            } else {
                extra += p[2];
            }
        }
        return new NorthStar.Night(age, (int) Math.floor(first[0]), (int) Math.floor(wake), (int) (asleep + 0.5), (int) (extra + 0.5));
    }
}
