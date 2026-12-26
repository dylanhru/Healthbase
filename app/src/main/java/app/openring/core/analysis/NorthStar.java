package app.openring.core.analysis;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * One goal for the next 24 hours and one suggestion for the next 7 days, for every page. Plain rules on
 * your own last days, no model and no medical advice; the numbers behind a goal are part of its text.
 * The same rules as Healthbase's northstar.py: change both together (the tests share examples).
 * Times are minutes from midnight, a bedtime before midnight is negative. Unknown numbers are NaN,
 * an unknown age is -1.
 */
public final class NorthStar {
    private NorthStar() {}

    public static final int SLEEP_NEED = 450, STEP_GOAL = 8000, CAFFEINE_HOURS = 9;
    /** The last meal ends three hours before bed; under 200 kcal it is a snack or a drink. */
    public static final int DINNER_BEFORE = 180, MEAL = 200;
    /** Sessions start between 6 and 7 am, 45 minutes after getting up. */
    public static final int TRAIN_FROM = 360, TRAIN_TO = 420, UP_BEFORE = 45;

    public static final class Star {
        public final String goal, why, week;
        /** 0 fine, 3 needs attention: the overview shows the highest. */
        public final int urgent;

        public Star(String goal, String why, String week, int urgent) {
            this.goal = goal;
            this.why = why;
            this.week = week;
            this.urgent = urgent;
        }
    }

    public static final class Night {
        /** Days since waking up from it: 0 is last night. */
        public final int age;
        public final int bed, wake;
        /** Minutes asleep at night, with going back to sleep after an early wake up, and in naps that day. */
        public final int total, extra;

        public Night(int age, int bed, int wake, int total) {
            this(age, bed, wake, total, 0);
        }

        public Night(int age, int bed, int wake, int total, int extra) {
            this.extra = extra;
            this.age = age;
            this.bed = bed;
            this.wake = wake;
            this.total = total;
        }

        public int slept() {
            return total + extra;
        }
    }

    public static final class Bed {
        public final int goal, ideal, usual, wake, settle;

        public Bed(int goal, int ideal, int usual, int wake, int settle) {
            this.goal = goal;
            this.ideal = ideal;
            this.usual = usual;
            this.wake = wake;
            this.settle = settle;
        }
    }

    public static String clock(int m) {
        m = Math.floorMod(m, 1440);
        int h = m / 60 % 12;
        return (h == 0 ? 12 : h) + String.format(Locale.US, ":%02d ", m % 60) + (m < 720 ? "am" : "pm");
    }

    public static String hm(double minutes) {
        int m = (int) (minutes + 0.5);
        return m >= 60 ? m / 60 + String.format(Locale.US, "h %02dm", m % 60) : m + " min";
    }

    private static String days(int n) {
        return n + (n == 1 ? " day" : " days");
    }

    private static String whole(double v) {
        return String.format(Locale.US, "%,.0f", v);
    }

    private static int mid(int[] v) {
        Arrays.sort(v);
        return v[(v.length - 1) / 2];
    }

    private static List<Night> week(List<Night> nights) {
        return nights.subList(0, Math.min(7, nights.size()));
    }

    /**
     * A bedtime for 7.5 hours of sleep before the usual wake-up, moved in steps that can be managed: 45
     * minutes earlier than usual at most, 90 after a night under 6 hours. Null without nights (newest first).
     */
    public static Bed bedtime(List<Night> nights) {
        return bedtime(nights, NEVER, 1);
    }

    /** No earlier start, for {@code wakeBy} and {@code train}. */
    public static final int NEVER = Integer.MAX_VALUE;

    /** {@code wakeBy}: a day that starts earlier. {@code ahead}: 1 for tonight; each later night can be 15 minutes earlier. */
    public static Bed bedtime(List<Night> nights, int wakeBy, int ahead) {
        if (nights.isEmpty()) return null;
        List<Night> n = week(nights);
        int[] w = new int[n.size()], b = new int[n.size()], s = new int[n.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = n.get(i).wake;
            b[i] = n.get(i).bed;
            s[i] = w[i] - b[i] - n.get(i).total;
        }
        int wake = Math.min(mid(w), wakeBy), usual = mid(b), settle = Math.min(60, Math.max(10, mid(s))), ideal = wake - SLEEP_NEED - settle;
        int goal = usual <= ideal ? usual : Math.max(ideal, usual - (n.get(0).slept() < 360 ? 90 : 45) - 15 * (ahead - 1));
        return new Bed(Math.floorDiv(goal, 15) * 15, Math.floorDiv(ideal, 15) * 15, usual, wake, settle);
    }

    /** When to train, worked out from sleep. */
    public static final class Gym {
        /** Minutes from midnight; {@code finish} is the latest end of a session done later in the day, three hours before bed. */
        public final int start, finish;
        /** Last night was under 6 hours. */
        public final boolean tired;
        private final List<Night> nights;

        public Gym(int start, int finish, boolean tired, List<Night> nights) {
            this.start = start;
            this.finish = finish;
            this.tired = tired;
            this.nights = nights;
        }

        /** Bedtime on the evening before a session this many days from now, or {@link #NEVER}. */
        public int bedBefore(int ahead) {
            Bed bed = ahead > 0 ? bedtime(nights, start - UP_BEFORE, ahead) : null;
            return bed == null ? NEVER : bed.goal;
        }
    }

    /** Between 6 and 7 am, as early as tonight's bedtime still leaves 7.5 hours of sleep. */
    public static Gym gym(List<Night> nights) {
        Bed bed = bedtime(nights);
        if (bed == null) return new Gym(390, 1200, false, nights);
        boolean tired = nights.get(0).age == 0 && nights.get(0).slept() < 360;
        int fits = -Math.floorDiv(-(bed.goal + bed.settle + SLEEP_NEED + UP_BEFORE), 15) * 15;
        return new Gym(tired ? TRAIN_TO : Math.min(TRAIN_TO, Math.max(TRAIN_FROM, fits)), Math.min(1260, Math.max(1080, 1440 + bed.goal - 180)), tired, nights);
    }

    public static Star sleep(List<Night> nights) {
        return sleep(nights, NEVER);
    }

    public static Star sleep(List<Night> nights, int train) {
        return sleep(nights, train, 1440);
    }

    /** A nap that ends six hours before bed leaves you tired enough. */
    static final int NAP_BEFORE = 360;

    /** {@code train}: the start of tomorrow's session, or {@link #NEVER}. {@code minute}: the time now, for a nap that still fits today. */
    public static Star sleep(List<Night> nights, int train, int minute) {
        Bed bed = bedtime(nights);
        boolean early = bed != null && train != NEVER && train - UP_BEFORE < bed.wake;
        if (early) bed = bedtime(nights, train - UP_BEFORE, 1);
        if (bed == null) {
            return new Star("Wear your ring to bed tonight", "There is no night from the last 14 days, so there is nothing to work out a bedtime from yet.",
                    "Record five of the next seven nights. Then your bedtime comes from your own sleep.", 3);
        }
        List<Night> n = week(nights);
        Night last = n.get(0);
        double avg = 0;
        boolean naps = false;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (Night x : n) {
            avg += (double) x.slept() / n.size();
            naps |= x.extra > 0;
            lo = Math.min(lo, x.wake);
            hi = Math.max(hi, x.wake);
        }
        boolean stale = last.age >= 2;
        String seen = stale && n.size() > 1 ? "Your newest recorded night is " + days(last.age) + " old. The last " + n.size() + " on record average " + hm(avg) + "."
                : stale ? "Your newest recorded night is " + days(last.age) + " old, with " + hm(last.total) + " of sleep."
                : last.extra > 0 ? "You slept " + hm(last.total) + " last night and " + hm(last.extra) + " in naps, " + hm(last.slept()) + " together."
                : last.total < 360 || n.size() == 1 ? "You slept " + hm(last.total) + " last night."
                : "Your last " + n.size() + " nights average " + hm(avg) + (naps ? ", naps included" : "") + ".";
        int nap = bed.goal + 1440 - NAP_BEFORE;
        String why = seen + (early ? " You train at " + clock(train) + " tomorrow, so get up at " + clock(bed.wake) + ". This" : " You usually wake around " + clock(bed.wake) + ", so this") + " gives you about " + hm(bed.wake - bed.goal - bed.settle) + " of sleep.";
        if (last.age == 0 && last.slept() < 420 && last.extra == 0 && minute + 30 <= nap) why += " A nap today helps too. Finish it by " + clock(nap) + ", so you still fall asleep tonight.";
        String week = bed.ideal < bed.goal ? "Move bedtime 15 minutes earlier each night until you reach " + clock(bed.ideal) + ". That gives you 7h 30m."
                : avg < 420 ? "Keep this bedtime on five of the next seven nights and see your average climb above 7 hours."
                : hi - lo > 90 ? "Get up within 30 minutes of " + clock(bed.wake) + " every day. Your wake-up time moved by " + hm(hi - lo) + "."
                : "Keep this rhythm on five of the next seven nights. It works.";
        return new Star((stale ? "Wear your ring and be" : "Be") + " in bed by " + clock(bed.goal), why, week, avg < 360 ? 3 : avg < 420 || stale ? 2 : 0);
    }

    /** What stood out last night against the usual. */
    public static List<String> strain(double hrv, double hrvUsual, double rhr, double rhrUsual, double temp, double total) {
        List<String> out = new ArrayList<String>();
        if (hrv < 0.85 * hrvUsual) out.add("your HRV was " + whole(hrv) + " ms, usually " + whole(hrvUsual));
        if (rhr > rhrUsual + 4) out.add("your resting heart rate was " + whole(rhr) + ", usually " + whole(rhrUsual));
        if (temp > 0.5) out.add(String.format(Locale.US, "your skin was %.1f \u00b0C warmer than usual", temp));
        if (total < 360) out.add("you slept " + hm(total));
        return out;
    }

    public static Star ready(int age, List<String> signs) {
        if (age < 0 || age >= 2) {
            return new Star("Wear your ring tonight for a fresh reading",
                    (age < 0 ? "No night is recorded yet." : "Your newest night is " + days(age) + " old, so today's recovery is unknown.") + " Until then, go by how you feel.",
                    "Record five of the next seven nights, so your normal stays up to date.", 2);
        }
        if (signs.size() >= 2) {
            StringBuilder all = new StringBuilder();
            for (String s : signs) all.append(all.length() == 0 ? "" : " and ").append(s);
            return new Star("Take it easy today and go to bed early", "Last night " + all + ". Together these mean your body is working harder than usual. If you feel ill, rest.",
                    "Hold back until two of these are back to your usual, then train hard again.", 3);
        }
        if (signs.size() == 1) {
            return new Star("Train today, but stop two reps before your limit", "Last night " + signs.get(0) + ". One sign alone is common and no reason to skip.",
                    "Keep two easy days in the next seven, and put them after your hardest sessions.", 1);
        }
        return new Star("Use today for your hardest session", "HRV, resting heart rate, temperature and sleep are all close to your usual.",
                "Plan at most three hard days in the next seven, with an easy day after each.", 0);
    }

    public static Star body(int age, double rhr7, double rhr30, double hrv7, double hrv30) {
        if (age < 0 || age >= 2) {
            return new Star("Wear your ring from tonight", (age < 0 ? "No body signals are recorded yet." : "Your newest recorded night is " + days(age) + " old.")
                    + " HRV and skin temperature are read while you sleep.", "Record five of the next seven nights to see a trend again.", 1);
        }
        if (rhr7 >= rhr30 + 2) {
            return new Star("Take a 30 minute easy walk", "Your resting heart rate averages " + whole(rhr7) + " this week against " + whole(rhr30)
                    + " over the month. Easy movement and enough sleep bring it down.", "Do two easy cardio sessions of 30 minutes, slow enough to talk.", 1);
        }
        if (hrv7 <= 0.9 * hrv30) {
            return new Star("Have dinner three hours before bed, without alcohol", "Your HRV averages " + whole(hrv7) + " ms this week against " + whole(hrv30)
                    + " over the month. Late meals and alcohol are common causes.", "Keep the same bedtime for seven nights. A steady rhythm helps HRV more than any single night.", 1);
        }
        return new Star("Keep today like yesterday", "Your resting heart rate and HRV this week are at or better than your month.",
                "Add one easy cardio session of 30 minutes, slow enough to talk. Over months it lowers your resting heart rate.", 0);
    }

    /** About a tenth more than the average, at least 500, up to the goal. */
    public static int stepTarget(double avg) {
        return Math.min(STEP_GOAL, (int) Math.floor((Math.max(avg * 1.1, avg + 500) + 499) / 500) * 500);
    }

    /** {@code recent}: steps of the last seven full days with data. */
    public static Star activity(int have, List<Integer> recent, int minute) {
        if (recent.isEmpty()) return new Star("Wear your watch or ring today", "No full day of steps is recorded in the last week.", "Wear one of them on all seven days.", 1);
        double avg = 0;
        for (int v : recent) avg += (double) v / recent.size();
        int goal = stepTarget(avg), left = goal - have;
        String said = "Your last " + recent.size() + " full days average " + whole(avg) + " steps.", text, why;
        if (left <= 0) {
            text = "Add a 10 minute walk after dinner";
            why = "You already have " + whole(have) + " steps today, past your next target of " + whole(goal) + ". " + said;
        } else if (minute >= 20 * 60) {
            text = "Reach " + whole(goal) + " steps tomorrow";
            why = said + " This is one step up, not a leap. Today stands at " + whole(have) + ".";
        } else {
            text = "Reach " + whole(goal) + " steps today";
            why = said + " You have " + whole(have) + " so far, so about " + Math.max(5, (left / 100 + 4) / 5 * 5) + " minutes of walking gets you there.";
        }
        String week = avg < STEP_GOAL - 500 ? "Bring your average to " + whole(stepTarget(avg + 500)) + " a day. A 10 minute walk is about 1,000 steps."
                : "Keep your average above 8,000 and make one of the walks brisk.";
        return new Star(text, why, week, avg < 4000 ? 2 : avg < 7000 ? 1 : 0);
    }

    /** {@code drinks}: {days ago, minute of the day, mg} of the last seven days. */
    public static Star caffeine(int todayMg, List<int[]> drinks, Bed bed, int minute) {
        int target = bed == null ? -60 : bed.goal, cut = Math.floorMod(target - CAFFEINE_HOURS * 60, 1440), late = 0;
        boolean strong = false;
        for (int[] d : drinks) {
            if (d[1] > cut) late++;
            strong |= d[2] >= 200;
        }
        String rule = "Caffeine can cut into sleep for about " + CAFFEINE_HOURS + " hours, counted back from "
                + (bed == null ? "a bedtime around 11 pm" : "your bedtime goal of " + clock(target)) + ".", goal, why;
        int urgent;
        if (todayMg >= 400) {
            goal = "No more caffeine today";
            why = "You are at " + todayMg + " mg. Up to 400 mg a day is considered safe for most adults.";
            urgent = 3;
        } else if (minute > cut) {
            goal = "No more caffeine until tomorrow morning";
            why = "It is past " + clock(cut) + ". " + rule + " Today stands at " + todayMg + " mg.";
            urgent = 1;
        } else {
            goal = "Have your last coffee by " + clock(cut);
            why = rule + " Today stands at " + todayMg + " mg.";
            urgent = late > 0 ? 1 : 0;
        }
        String week = late > 0 ? late + " of your " + drinks.size() + " drinks in the last 7 days came after " + clock(cut) + ". Move those to the morning."
                : strong ? "Keep pre-workout for morning sessions. A serve that strong needs about 13 hours before bed."
                : drinks.size() < 4 ? "Log every drink for seven days. Only then can late caffeine be compared with your sleep."
                : "Stay under 400 mg a day, and try one day without.";
        return new Star(goal, why, week, urgent);
    }

    private static String tens(double kcal) {
        return whole((int) (kcal / 10 + 0.5) * 10);
    }

    /** A time after midnight belongs to the evening before, because days start at 4 am. */
    private static int evening(int minute) {
        return minute < 240 ? minute + 1440 : minute;
    }

    /**
     * {@code meals}: {days ago, minute of the day, kcal or NaN while unknown} of the last seven days, today
     * included. No calorie target: that is for the person to set.
     */
    public static Star food(List<double[]> meals, Bed bed, int minute) {
        int target = bed == null ? -60 : bed.goal, cut = 1440 + target - DINNER_BEFORE, logged = 0, late = 0, full = 0;
        boolean[] any = new boolean[7], lateDay = new boolean[7], known = new boolean[7];
        double[] total = new double[7];
        for (double[] m : meals) {
            int d = (int) m[0];
            any[d] = true;
            if (Double.isNaN(m[2])) continue;
            known[d] = true;
            total[d] += m[2];
            lateDay[d] |= evening((int) m[1]) > cut && m[2] >= MEAL;
        }
        double avg = 0;
        for (int d = 0; d < 7; d++) {
            if (any[d]) logged++;
            if (lateDay[d]) late++;
            if (d > 0 && known[d]) {
                full++;
                avg += total[d];
            }
        }
        if (logged < 3) {
            return new Star(any[0] ? "Log your next meal too" : "Take a photo of your next meal",
                    logged + " of the last 7 days " + (logged == 1 ? "has" : "have") + " food logged. One photo or a few words are enough, the calories follow later.",
                    "Log food on five of the next seven days. Then the goals here come from your own meals.", 1);
        }
        String base = bed == null ? "a bedtime around 11 pm" : "your bedtime goal of " + clock(target), today = known[0] ? " Today stands at about " + tens(total[0]) + " kcal." : "", goal, why;
        if (evening(minute) > cut) {
            goal = "No more big meals tonight";
            why = "It is past " + clock(cut) + ", three hours before " + base + ". Eating late can make sleep lighter, so keep it small if you are hungry." + today;
        } else {
            goal = "Finish dinner by " + clock(cut);
            why = "That is three hours before " + base + ". Eating late can make sleep lighter." + today;
        }
        String week = late >= 2 ? "You had a meal after " + clock(cut) + " on " + late + " of the last 7 days. Move those earlier where you can."
                : logged < 5 || full < 3 ? "Log food on five of the next seven days, so your average means something."
                : "Your logged days average about " + tens(avg / full) + " kcal. Weigh yourself twice this week to see which way that takes you.";
        return new Star(goal, why, week, late >= 4 ? 2 : late > 0 ? 1 : 0);
    }

    /** About a fifth less, in quarter hours. */
    private static int less(double m) {
        return Math.max(15, (int) Math.floor(m * 0.8 / 15) * 15);
    }

    /**
     * Averages per day over the last full days; {@code beforeBed}: minutes on a screen in the hour before
     * sleep; {@code lateNights}: nights of the last seven with the phone in use after midnight.
     */
    public static Star screen(double total, double scroll, double scrollToday, int days, double beforeBed, Bed bed, double gameWeek, int lateNights) {
        if (Double.isNaN(total)) {
            return new Star("Use your phone as usual today", "There is no full day of screen time yet.", "After seven days you see your habits here.", 0);
        }
        String said = "Your last " + days(days) + " average " + hm(total) + " on screens", off = clock((bed == null ? -60 : bed.goal) - 30), goal, why, week;
        boolean late = beforeBed >= 15;
        if (scroll >= 45) {
            int cap = less(scroll);
            if (scrollToday >= cap) {
                goal = "No more Instagram or Facebook today";
                why = "You are at " + hm(scrollToday) + " today, past your target of " + hm(cap) + ". " + said + ".";
            } else {
                goal = "Keep Instagram and Facebook under " + hm(cap) + " today";
                why = said + ", " + hm(scroll) + " of it scrolling while sitting still. This saves you " + hm(scroll - cap) + "."
                        + (scrollToday >= 1 ? " You are at " + hm(scrollToday) + " today." : "");
            }
            week = "Put every screen away by " + off + ", half an hour before bed." + (lateNights >= 2 ? " Your phone was in use after midnight on " + lateNights + " of the last 7 nights."
                    : late ? " You were on one for " + whole(beforeBed) + " of the last 60 minutes before sleep." : "");
        } else {
            goal = "Put every screen away by " + off;
            why = said + ". " + (late ? "In the last hour before sleep it was " + whole(beforeBed) + " minutes. " : "") + "Half an hour without a screen makes falling asleep easier.";
            week = "Bring your average down to " + hm(less(total)) + " a day.";
        }
        if (gameWeek >= 60) week += " You played games for " + hm(gameWeek) + " this week. Pick the days you play in advance.";
        return new Star(goal, why, week, scroll >= 120 || beforeBed >= 45 || lateNights >= 4 ? 3 : total >= 360 ? 2 : 1);
    }

    /** Hours since each device's newest reading. */
    public static Star live(double ringHours, double watchHours) {
        boolean ring = ringHours <= 12, watch = watchHours <= 12;
        String both = "Wear the ring at night and the watch at the gym, so no part of the day is missing.";
        if (!ring && !watch) {
            return new Star("Put on your watch or ring and sync it", "Neither has a reading from the last 12 hours.", "Open Healthbase on your phone once a day. The ring only hands over its data when it syncs.", 2);
        }
        if (!ring) return new Star("Sync your ring in Healthbase on your phone", "Your watch is up to date, your ring has nothing from the last 12 hours.", both, 1);
        if (!watch) {
            return new Star("Wear your watch to your next workout", "Your ring is up to date, your watch has nothing from the last 12 hours. The watch follows your heart rate better while you move.", both, 1);
        }
        return new Star("Measure your heart rate at rest today", "Both devices are up to date. Sit still for two minutes first, so the number can be compared with other days.",
                "Do it at the same time of day all week. One reading says little, seven say a lot.", 0);
    }

    /** How many of the last seven days have data. */
    public static Star coverage(int nights, int stepDays) {
        if (nights <= stepDays && nights < 6) {
            return new Star("Wear your ring tonight", "You recorded " + nights + " of the last 7 nights. Your normal, and with it readiness, needs nights without gaps.", "Record six of the next seven nights.", 1);
        }
        if (stepDays < 6) return new Star("Wear your watch all day", stepDays + " of the last 7 days have steps.", "Fill six of the next seven days.", 1);
        return new Star("Nothing to fix, keep wearing both", nights + " of 7 nights and " + stepDays + " of 7 days are recorded.", "Keep it up. After 28 days your normal is complete.", 0);
    }

    /** The two pages that matter most today, given in order of importance (null: no goal): the first gives the goal, the second the week. */
    public static int[] overview(Star[] stars) {
        int a = -1, b = -1;
        for (int i = 0; i < stars.length; i++) {
            if (stars[i] == null) continue;
            if (a < 0 || stars[i].urgent > stars[a].urgent) {
                b = a;
                a = i;
            } else if (b < 0 || stars[i].urgent > stars[b].urgent) {
                b = i;
            }
        }
        return new int[] {a, b < 0 ? a : b};
    }
}
