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
        /** What to eat or do. */
        public final String[] ways;
        /** {in bed, asleep, wake up} of the sleep goal, else null. */
        public int[] times;
        /** Today's part is behind you, in two words. The goal is then the next step, and the overview leaves it out. */
        public String done = "";
        /** What was missed or is overdue, in a sentence. The goal is then the next best thing. */
        public String missed = "";

        public Star(String goal, String why, String week, int urgent) {
            this(goal, why, week, urgent, null);
        }

        Star(String goal, String why, String week, int urgent, String[] ways) {
            this.ways = ways != null ? ways : Goals.ways(goal);
            this.goal = goal;
            this.why = why;
            this.week = week;
            this.urgent = urgent;
        }

        Star missed(String what) {
            missed = what;
            return this;
        }

        public Star done(String how) {
            done = how;
            return this;
        }
    }

    /** The first appointment of a morning: when it starts, when to get up for it, and its name. */
    public static final class Morning {
        public final int start, up;
        public final String title;

        public Morning(int start, int up, String title) {
            this.start = start;
            this.up = up;
            this.title = title;
        }
    }

    /** The time to get up for training or for an appointment, whichever is earlier; {@link #NEVER} without both. */
    public static int wakeBy(int train, Morning first) {
        return Math.min(train == NEVER ? NEVER : train - UP_BEFORE, first == null ? NEVER : first.up);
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

    /** {@code train}: the start of tomorrow's session, or {@link #NEVER}. {@code minute}: the time now. */
    public static Star sleep(List<Night> nights, int train, int minute) {
        return sleep(nights, train, minute, null);
    }

    /** {@code first}: tomorrow's first appointment, or null. */
    public static Star sleep(List<Night> nights, int train, int minute, Morning first) {
        Bed bed = bedtime(nights);
        int by = wakeBy(train, first);
        boolean early = bed != null && by < bed.wake, meet = early && first != null && by == first.up;
        if (early) bed = bedtime(nights, by, 1);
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
        int wake = Math.floorDiv(bed.wake, 5) * 5, asleep = Math.floorDiv(bed.goal + Math.min(20, bed.settle), 5) * 5;
        String day = minute < 240 ? "today" : "tomorrow", called = first == null ? "" : "\u201c" + first.title + "\u201d at " + clock(first.start);
        String why = seen + (meet ? " You have " + called + " " + day + ", so get up at " + clock(wake) + ". This" : early ? " You train at " + clock(train) + " " + day + ", so get up at " + clock(wake) + ". This"
                : " You usually wake around " + clock(wake) + ", so this") + " gives you about " + hm(bed.wake - bed.goal - bed.settle) + " of sleep.";
        if (first != null && !meet) why += " Your first appointment " + day + ", " + called + ", leaves you enough time.";
        String week = bed.ideal < bed.goal ? "Move bedtime 15 minutes earlier each night until you reach " + clock(bed.ideal) + ". That gives you 7h 30m."
                : avg < 420 ? "Keep this bedtime on five of the next seven nights and see your average climb above 7 hours."
                : hi - lo > 90 ? "Get up within 30 minutes of " + clock(bed.wake) + " every day. Your wake-up time moved by " + hm(hi - lo) + "."
                : "Keep this rhythm on five of the next seven nights. It works.";
        Star s = new Star((stale ? "Wear your ring and be" : "Be") + " in bed by " + clock(bed.goal), why, week, avg < 360 ? 3 : avg < 420 || stale ? 2 : 0,
                new String[] {"Set your alarm for " + clock(wake) + " and put your phone across the room.", "From " + clock(bed.goal - 60) + ", dim the lights and put every screen away.",
                        "Take a warm shower and keep the room cool."});
        s.times = new int[] {bed.goal, asleep, wake};
        return s;
    }

    /** 4 am, noon, and 8 pm, after which a day asks for nothing more. */
    static final int MORNING = 240, NOON = 720, DONE = 1200;

    public static boolean isMorning(int minute) {
        return minute >= MORNING && minute < NOON;
    }

    public static boolean isDone(int minute) {
        return minute >= DONE || minute < MORNING;
    }

    /** The minute by which a nap has to end after a short night, or 0: none is needed, or you had one. A nap too late in the day is never asked for. */
    public static int wantsNap(List<Night> nights, Star tonight, boolean napped) {
        if (nights.isEmpty() || napped) return 0;
        Night n = nights.get(0);
        int end = tonight.times == null ? 960 : tonight.times[0] + 1440 - NAP_BEFORE;
        return n.age == 0 && n.slept() < 420 && n.extra == 0 && end > NOON ? end : 0;
    }

    /** Last night's bedtime goal, when it was missed by half an hour and the sleep was too short. */
    static String lateToBed(List<Night> nights) {
        if (nights.size() < 2 || nights.get(0).age != 0 || nights.get(1).age != 1 || nights.get(0).slept() >= SLEEP_NEED) return "";
        int late = nights.get(0).bed - bedtime(nights.subList(1, nights.size())).goal;
        return late < 30 ? "" : "Missed: last night's bedtime. You went to bed at " + clock(nights.get(0).bed) + ", " + hm(late) + " after your goal.";
    }

    private static final String NAP_WAY = "Set an alarm for 25 minutes, so you do not sink into deep sleep.";

    /**
     * The sleep goal at this time of the day. What was missed is said, and the goal is the next best thing.
     * {@code napped}: you marked today's nap as taken, because the ring misses short ones.
     */
    public static Star sleepNow(List<Night> nights, Star tonight, int minute, boolean napped) {
        if (isMorning(minute)) return lastNight(nights, tonight, napped);
        if (nights.isEmpty() || tonight.times == null) return tonight;
        Night n = nights.get(0);
        int goal = tonight.times[0], wake = tonight.times[2], since = minute >= NOON ? minute - 1440 : minute, left = wake - since - (tonight.times[1] - goal);
        if (since >= goal + 10 && left >= 30 && (minute >= NOON || n.age > 0)) {
            return new Star(n.age >= 2 ? "Put your ring on and go to bed now" : "Go to bed now", "You can still get about " + hm(left) + " of sleep before " + clock(wake) + ". The sooner you go, the more of it you keep.",
                    tonight.week, Math.max(2, tonight.urgent), new String[] {"Leave what is not finished for tomorrow.", "Set your alarm for " + clock(wake) + " and put your phone across the room.", "Keep the lights low while you get ready."})
                    .missed("Overdue: your bedtime goal was " + clock(goal) + ", " + hm(since - goal) + " ago.");
        }
        int nap = wantsNap(nights, tonight, napped);
        if (nap == 0 || minute < NOON) return tonight;
        Star s;
        if (minute + 30 <= nap) {
            s = new Star("Take a 20 minute nap before " + clock(nap), "You slept " + hm(n.slept()) + " last night, " + hm(SLEEP_NEED - n.slept()) + " less than you need. Any later and you may not fall asleep tonight. Then be in bed by " + clock(goal) + ".",
                    tonight.week, tonight.urgent, new String[] {NAP_WAY, "Lie down somewhere dark and quiet.", "Have no more caffeine today."}).missed(lateToBed(nights));
        } else {
            List<String> ways = new ArrayList<String>(Arrays.asList(tonight.ways));
            if (minute < DONE) ways.add(0, "If you are tired now, rest for ten minutes with your eyes closed, without falling asleep.");
            s = new Star(tonight.goal, tonight.why + " The ring often misses naps under 45 minutes. If you had one, mark it here.", tonight.week, tonight.urgent, ways.toArray(new String[0]))
                    .missed("Missed: today's nap. It is too late for one now, so going to bed on time is the next best thing.");
        }
        s.times = tonight.times;
        return s;
    }

    public static Star lastNight(List<Night> nights, Star tonight) {
        return lastNight(nights, tonight, false);
    }

    /** The sleep goal of the morning is what last night asks for; from noon it is about tonight again. */
    public static Star lastNight(List<Night> nights, Star tonight, boolean napped) {
        if (nights.isEmpty()) return tonight;
        Night n = nights.get(0);
        if (n.age != 0) return new Star("Sync your ring to see last night", "Your newest recorded night is " + days(n.age) + " old. From noon this shows tonight's bedtime.", tonight.week, tonight.urgent);
        String light = "Get ten minutes of daylight soon. It sets your body clock for tonight.";
        boolean enough = n.slept() >= SLEEP_NEED;
        int nap = wantsNap(nights, tonight, napped);
        String why = "You were in bed from " + clock(n.bed) + " to " + clock(n.wake) + (n.extra > 0 ? " and slept " + hm(n.extra) + " more in naps" : "") + ". "
                + (enough ? "That covers the 7h 30m you need. " : "That is " + hm(SLEEP_NEED - n.slept()) + " less than you need.") + (nap > 0 ? "" : enough ? "From noon this shows tonight's bedtime." : " From noon this shows tonight's bedtime.");
        boolean rest = nap > 0;
        return new Star(rest ? "Take a 20 minute nap before " + clock(nap) : "Get ten minutes of daylight this morning", "You slept " + hm(n.slept()) + ". " + why, tonight.week, tonight.urgent,
                rest ? new String[] {NAP_WAY, light, "Have your caffeine in the morning only."}
                        : new String[] {"Walk outside for ten minutes, without sunglasses.", "Get up at the same time tomorrow."}).missed(lateToBed(nights));
    }

    /** After 8 pm readiness and body are about the wind down. A missing night still asks for the ring. */
    public static Star evening(Star s, boolean ready, int minute, int age) {
        if (!isDone(minute) || age < 0 || age >= 2) return s;
        return new Star(ready ? "Dim the lights and wind down now" : "Stretch for five minutes before bed", s.why + " Tomorrow's numbers come from tonight's sleep.", s.week, s.urgent,
                new String[] {"Put your phone away and leave one lamp on.", "Be in bed by your bedtime goal."});
    }

    /** Past the last meal of the day: goals about eating move to tomorrow. */
    public static boolean afterDinner(int minute, Bed bed) {
        return (minute < MORNING ? minute + 1440 : minute) > 1440 + (bed == null ? -60 : bed.goal) - DINNER_BEFORE;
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
        return new Star("Move easily for 30 minutes today", "Your resting heart rate and HRV this week are at or better than your month.",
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
        if (left <= 0 && isDone(minute)) {
            text = "Reach " + whole(goal) + " steps tomorrow";
            why = "Today is done with " + whole(have) + " steps, past your target of " + whole(goal) + ". " + said;
        } else if (left <= 0) {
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
        return new Star(text, why, week, avg < 4000 ? 2 : avg < 7000 ? 1 : 0).done(left <= 0 ? "done today" : "")
                .missed(left > 0 && have > 0 && minute >= DONE ? "Missed: today's goal of " + whole(goal) + " steps. You got to " + whole(have) + "." : "");
    }

    /** {@code drinks}: {days ago, minute of the day, mg} of the last seven days. */
    /** {@code done}: you marked today as without more caffeine, so the goal is the next thing that matters. */
    public static Star caffeine(int todayMg, List<int[]> drinks, Bed bed, int minute, boolean done) {
        int target = bed == null ? -60 : bed.goal, cut = Math.floorMod(target - CAFFEINE_HOURS * 60, 1440), late = 0;
        boolean strong = false;
        for (int[] d : drinks) {
            if (d[1] > cut) late++;
            strong |= d[2] >= 200;
        }
        String rule = "Caffeine can cut into sleep for about " + CAFFEINE_HOURS + " hours, counted back from "
                + (bed == null ? "a bedtime around 11 pm" : "your bedtime goal of " + clock(target)) + ".", goal, why;
        int urgent;
        if (done) {
            why = "You are done with caffeine for today, at " + todayMg + " mg.";
            urgent = 0;
            int[] sum = new int[7];
            int over = 0;
            for (int[] d : drinks) sum[d[0]] += d[2];
            for (int s : sum) if (s > 400) over++;
            if (late > 0) {
                goal = "Have tomorrow's last coffee by " + clock(cut);
                why += " " + rule;
            } else if (over > 0) {
                goal = "Keep tomorrow under 400 mg of caffeine";
                why += " You went above 400 mg on " + over + " of the last 7 days.";
            } else if (strong) {
                goal = "Keep pre-workout for morning sessions";
                why += " A serve that strong needs about 13 hours before bed.";
            } else if (drinks.size() < 4) {
                goal = "Log every coffee for seven days";
                why += " Only then can late caffeine be compared with your sleep.";
            } else {
                goal = "Try one day this week without caffeine";
                why += " Your timing is good, so this shows how much you need it.";
            }
        } else if (todayMg >= 400) {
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
        return new Star(goal, why, week, urgent).done(done ? "done today" : "");
    }

    private static String tens(double kcal) {
        return whole((int) (kcal / 10 + 0.5) * 10);
    }

    /** A time after midnight belongs to the evening before, because days start at 4 am. */
    private static int evening(int minute) {
        return minute < 240 ? minute + 1440 : minute;
    }

    /** What a day's meals are built around. {@code kg} and {@code trend} come from the weights logged by hand. */
    public static final class Diet {
        public int wake = 420;
        /** Start of this day's session and of the one the day after, {@link #NEVER} without. */
        public int train = NEVER, then = NEVER;
        public double kg = Double.NaN;
        /** Percent of body weight gained in the last 28 days, negative when lost. */
        public double trend = 0;
        /** Minutes asleep last night, -1 when unknown. */
        public int slept = -1;
        /** Days since 1970, so the ideas change from day to day. */
        public long day = 0;
        /** Grams of fibre a day to aim for, and so far today; NaN when nothing is logged. */
        public int fibre = 30;
        public double fibreNow = Double.NaN;
        /** Tends to have low blood pressure. */
        public boolean lowBp;
    }

    public static final class Meal {
        public String name, what, ideas;
        /** grams, 0 when there is no number for it. */
        public int at, protein, fibre;
        public boolean done;
    }

    /** Percent in four weeks; less is water and chance. */
    private static final double TREND = 1.5;
    private static final String[] BEFORE = {"a banana", "a slice of toast with honey", "a few dates"},
            AFTER = {"eggs on wholegrain toast and a pear", "Greek yoghurt with oats, berries and chia seeds", "a smoothie with milk, banana, oats and protein powder"},
            BREAKFAST = {"Greek yoghurt with berries, oats and nuts", "eggs with beans and wholegrain toast", "porridge with milk, chia seeds and fruit"},
            LUNCH = {"a chicken, salad and wholegrain wrap", "tuna, beans and rice with greens", "a tofu or beef bowl with vegetables and brown rice"},
            SNACK = {"yoghurt and a pear", "hummus with carrots and wholegrain crackers", "an apple and a handful of nuts"},
            FUEL = {"chicken, brown rice and greens", "wholemeal pasta with lean mince, lentils and vegetables", "salmon or beans with potatoes in their skin and salad"},
            REST = {"fish or tofu with roast vegetables and chickpeas", "a stir fry with lean meat, edamame and lots of vegetables", "an omelette with salad and wholegrain bread"},
            LIGHT = {"an omelette with spinach and a slice of wholegrain toast", "lentil or vegetable soup with wholegrain bread", "tuna and white beans with salad"};
    /** Minutes after dinner time in which a missed dinner is still worth having, if it is light. */
    private static final int STILL = 90;

    private static int round(double v, int to) {
        return (int) (v / to + 0.5) * to;
    }

    /** Grams a day: 1.6 per kg of body weight, 2 while weight is dropping. Sports nutrition advice for people who train is 1.4 to 2. */
    public static int protein(Diet d) {
        return Double.isNaN(d.kg) ? 0 : round(d.kg * (d.trend <= -TREND ? 2 : 1.6), 10);
    }

    private static void meal(List<Meal> to, String name, int at, String what, String[] ideas, int protein, int fibre, long day) {
        Meal m = new Meal();
        m.name = name;
        m.at = at / 15 * 15;
        m.what = what;
        m.ideas = ideas[(int) (day % 3)];
        m.protein = protein;
        m.fibre = fibre;
        to.add(m);
    }

    /**
     * The meals of one day: the first an hour after getting up or right after training, dinner ending three
     * hours before bed, the others between them. {@code eaten}: minutes of the meals already logged that day.
     */
    public static List<Meal> menu(Diet d, Bed bed, List<Integer> eaten) {
        boolean train = d.train != NEVER, more = d.trend <= -TREND, less = d.trend >= TREND;
        int end = 1440 + (bed == null ? -60 : bed.goal) - DINNER_BEFORE;
        int first = train ? d.train + 75 : Math.min(660, Math.max(300, d.wake)) + 60;
        int dinner = Math.max(first + 360, Math.min(end - 30, 1170)), lunch = Math.min(840, Math.max(690, (first + dinner) / 2));
        boolean snack = dinner - lunch >= 270;
        int grams = protein(d), main = grams == 0 ? 0 : Math.min(40, Math.max(20, round((grams - (snack ? 20 : 0)) / 3.0, 5)));
        int big = (int) ((d.fibre - (snack ? 4 : 0)) / 3.0 + 0.999); // grams of fibre: the three main meals share what the snack leaves
        List<Meal> out = new ArrayList<Meal>();
        if (train) {
            meal(out, "Before training", d.train - 30, d.lowBp ? "A glass or two of water first, then a small snack" : "A small snack, if you like something in your stomach", BEFORE, 0, 0, d.day);
            meal(out, "Breakfast after training", first, "Protein and carbs, so your muscles recover", AFTER, main, big, d.day);
        } else {
            meal(out, "Breakfast", first, "Protein and fibre, so you stay full", BREAKFAST, main, big, d.day);
        }
        meal(out, "Lunch", lunch, "Protein, vegetables and " + (more ? "a double serve of grains" : less ? "a small serve of grains" : "a serve of grains"), LUNCH, main, big, d.day);
        if (snack) meal(out, "Snack", (lunch + dinner) / 2, "Protein and fruit, so dinner can stay early", SNACK, grams == 0 ? 0 : 20, 4, d.day);
        meal(out, "Dinner", dinner, d.then != NEVER ? "Protein with rice, pasta or potatoes, fuel for training tomorrow" : more ? "Protein with a big serve of rice, pasta or potatoes"
                : "Protein and half a plate of vegetables", d.then != NEVER || more ? FUEL : REST, main, big, d.day);
        for (int e : eaten) {
            Meal near = out.get(0);
            for (Meal m : out) if (Math.abs(m.at - e) < Math.abs(near.at - e)) near = m;
            near.done = true;
        }
        return out;
    }

    /** Minutes of today's real meals; one without calories yet counts, a coffee does not. */
    private static List<Integer> eaten(List<double[]> meals) {
        List<Integer> out = new ArrayList<Integer>();
        for (double[] m : meals) if (m[0] == 0 && m[1] >= 240 && !(m[2] < MEAL)) out.add((int) m[1]);
        return out;
    }

    /** Dinner time has passed, so the meals to show are tomorrow's. */
    public static boolean dinnerPassed(Bed bed, int minute) {
        return evening(minute) > 1440 + (bed == null ? -60 : bed.goal) - DINNER_BEFORE;
    }

    /** The meals to show: today's, or tomorrow's once dinner time has passed. {@code after}: the session two days from now. */
    public static List<Meal> nextMenu(List<double[]> meals, Bed bed, int minute, Diet d, int after) {
        if (!dinnerPassed(bed, minute)) return menu(d, bed, eaten(meals));
        Diet t = new Diet();
        t.wake = bed == null ? 420 : bed.wake;
        t.train = d.then;
        t.then = after;
        t.kg = d.kg;
        t.trend = d.trend;
        t.day = d.day + 1;
        t.fibre = d.fibre;
        t.lowBp = d.lowBp;
        return menu(t, bed, new ArrayList<Integer>());
    }

    /**
     * {@code meals}: {days ago, minute of the day, kcal or NaN while unknown} of the last seven days, today
     * included. No calorie target: that is for the person to set.
     */
    /** Three meals to choose from, another one first every day, and what is missing in fibre when that is known. */
    private static String[] options(String[] ideas, Diet d, Meal m) {
        double gap = Double.isNaN(d.fibreNow) ? 0 : d.fibre - d.fibreNow;
        boolean more = m.name.equals("Dinner") && gap >= m.fibre + 3;
        String[] out = new String[more ? 4 : 3];
        for (int i = 0; i < 3; i++) {
            String x = ideas[(int) ((d.day + i) % 3)];
            out[i] = Character.toUpperCase(x.charAt(0)) + x.substring(1) + ".";
        }
        if (more) out[3] = "You are " + Math.round(gap) + " g short on fibre today, so add " + fibreIdea(Math.min(gap - m.fibre, 9)) + ".";
        return out;
    }

    private static final String[] TOMORROW = {"Oats, milk and berries, ready in five minutes.", "Two eggs on wholegrain toast with a piece of fruit.", "Put what you need in front of the fridge tonight."};

    public static Star food(List<double[]> meals, Bed bed, int minute, Diet d) {
        int target = bed == null ? -60 : bed.goal, cut = 1440 + target - DINNER_BEFORE, now = evening(minute), logged = 0, late = 0, full = 0;
        boolean[] any = new boolean[7], lateDay = new boolean[7], known = new boolean[7];
        double[] total = new double[7];
        for (double[] m : meals) {
            int day = (int) m[0];
            any[day] = true;
            if (Double.isNaN(m[2])) continue;
            known[day] = true;
            total[day] += m[2];
            lateDay[day] |= evening((int) m[1]) > cut && m[2] >= MEAL;
        }
        double avg = 0;
        for (int i = 0; i < 7; i++) {
            if (any[i]) logged++;
            if (lateDay[i]) late++;
            if (i > 0 && known[i]) {
                full++;
                avg += total[i];
            }
        }
        String base = bed == null ? "a bedtime around 11 pm" : "your bedtime goal of " + clock(target), today = known[0] ? " Today stands at about " + tens(total[0]) + " kcal" + (Double.isNaN(d.fibreNow) ? "" : " and " + Math.round(d.fibreNow) + " of " + d.fibre + " g of fibre") + "." : "", goal, why;
        String[] ways = null;
        Meal next = null;
        List<Meal> plan = menu(d, bed, eaten(meals));
        Meal dinner = plan.get(plan.size() - 1);
        for (Meal m : plan) if (next == null && !m.done && m.at + 60 > now && !m.name.equals("Before training")) next = m;
        if (now > cut && now <= cut + STILL && !dinner.done) {
            goal = "Have a light dinner by " + clock(Math.min((now + 14) / 15 * 15 + 30, cut + STILL));
            why = "No dinner is logged yet, and it is past " + clock(cut) + ", three hours before " + base + ". A big meal this late can make sleep lighter, so keep it light." + today;
            ways = options(LIGHT, d, dinner);
        } else if (now > cut) {
            goal = "No more big meals tonight";
            why = "It is past " + clock(cut) + ", three hours before " + base + ". Eating late can make sleep lighter, so keep it small if you are hungry." + today;
        } else if (next == null) {
            goal = "Choose tomorrow's breakfast now";
            ways = TOMORROW;
            why = "Your meals for today are logged. If you get hungry, eat before " + clock(cut) + ", three hours before " + base + "." + today;
        } else if (next.name.equals("Dinner")) {
            goal = "Finish dinner by " + clock(cut);
            ways = options(d.then != NEVER || d.trend <= -TREND ? FUEL : REST, d, next);
            why = "That is three hours before " + base + ". Eating late can make sleep lighter." + (d.then != NEVER ? " You train at " + clock(d.then) + " tomorrow, so include rice, pasta or potatoes."
                    : d.trend > -TREND ? " Tomorrow has no hard session, so fill half the plate with vegetables." : "") + today;
        } else {
            ways = options(next.name.equals("Breakfast after training") ? AFTER : next.name.equals("Breakfast") ? BREAKFAST : next.name.equals("Snack") ? SNACK : LUNCH, d, next);
            goal = "Have " + (next.name.startsWith("Breakfast") ? "breakfast" : next.name.equals("Snack") ? "a snack" : "lunch") + " around " + clock(Math.max(next.at, (now + 14) / 15 * 15))
                    + (next.protein > 0 ? ", with " + next.protein + " g of protein and " : ", with protein and ") + next.fibre + " g of fibre";
            why = (d.slept >= 0 && d.slept < 360 ? "You slept " + hm(d.slept) + ". Short nights make most people hungrier, and protein and fibre keep you full."
                    : next.name.equals("Breakfast after training") ? "It follows your training, when your muscles use protein and carbs well."
                    : "Protein every three to five hours helps your muscles recover between sessions.") + " Dinner is best finished by " + clock(cut) + ", three hours before " + base + "." + today;
        }
        String week = late >= 2 ? "You had a meal after " + clock(cut) + " on " + late + " of the last 7 days. Move those earlier where you can."
                : d.trend <= -TREND ? "Your weight is dropping. That can cost strength, so add a serve of rice, bread or potatoes to lunch and dinner."
                : d.trend >= TREND ? "Your weight is rising. If you do not want that, keep the protein, fill half your plate with vegetables and have sweets and alcohol less often."
                : logged < 5 || full < 3 ? "Log food on five of the next seven days, so your average means something."
                : "Your logged days average about " + tens(avg / full) + " kcal. Weigh yourself twice this week to see which way that takes you.";
        return new Star(goal, why, week, late >= 4 ? 2 : late > 0 || logged < 3 || Math.abs(d.trend) >= TREND ? 1 : 0, ways).done(next != null || now > cut && !dinner.done ? "" : "done today");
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
        return screen(total, scroll, scrollToday, days, beforeBed, bed, gameWeek, lateNights, -1);
    }

    /** {@code minute}: the time now, or -1. The morning is about the limit for the whole day, the rest of the day about the evening. */
    public static Star screen(double total, double scroll, double scrollToday, int days, double beforeBed, Bed bed, double gameWeek, int lateNights, int minute) {
        if (Double.isNaN(total)) {
            return new Star("Open Healthbase once today", "There is no full day of screen time yet.", "Open it once a day for seven days to see your habits.", 0);
        }
        String said = "Your last " + days(days) + " average " + hm(total) + " on screens", off = clock((bed == null ? -60 : bed.goal) - 30), goal, why, week;
        boolean late = beforeBed >= 15;
        String night = "Put every screen away by " + off + ", half an hour before bed." + (lateNights >= 2 ? " Your phone was in use after midnight on " + lateNights + " of the last 7 nights."
                : late ? " You were on one for " + whole(beforeBed) + " of the last 60 minutes before sleep." : "");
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
            week = night;
        } else {
            goal = "Put every screen away by " + off;
            why = said + ". " + (late ? "In the last hour before sleep it was " + whole(beforeBed) + " minutes. " : "") + "Half an hour without a screen makes falling asleep easier.";
            week = "Bring your average down to " + hm(less(total)) + " a day.";
        }
        if (isMorning(minute)) {
            if (!(scroll >= 45)) {
                goal = "Keep all screens under " + hm(less(total)) + " today";
                why = said + ". This is about a fifth less.";
                week = night;
            }
        } else if (minute >= 0 && scroll >= 45) {
            goal = "Put every screen away by " + off;
            why = said + ". " + (late ? "In the last hour before sleep it was " + whole(beforeBed) + " minutes. " : "") + "Half an hour without a screen makes falling asleep easier. Instagram and Facebook stand at "
                    + hm(scrollToday) + " today, and your limit is " + hm(less(scroll)) + ".";
            week = "Keep Instagram and Facebook under " + hm(less(scroll)) + " a day. You average " + hm(scroll) + ".";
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
        return new Star("Charge your ring and watch today", nights + " of 7 nights and " + stepDays + " of 7 days are recorded.", "Keep it up. After 28 days your normal is complete.", 0);
    }

    // ------------------------------------------------- the overview: three goals out of everything

    /** The factors, in the order that settles a tie. */
    public static final int SLEEP = 0, FOOD = 1, FIBRE = 2, TRAIN = 3, READY = 4, CAFFEINE = 5, SCREEN = 6, ACTIVITY = 7, WEIGHT = 8, COUNT = 9;
    /** How much each counts. The worst problem always leads; the weight only settles a tie, and sleep has the most effects. */
    private static final int[] SHARE = {10, 9, 9, 8, 8, 8, 8, 8, 8};
    /** Level of a factor with too little data. */
    public static final int UNKNOWN = -1;

    /** What the last seven days look like. NaN and -1 mean unknown. */
    public static final class Signs {
        /** Minutes per recorded night with naps, newest first, and the minute each ended. */
        public List<Integer> slept = new ArrayList<Integer>(), wakes = new ArrayList<Integer>();
        /** Last night in minutes, when it was recorded. */
        public int last = -1;
        /** Days with a meal close to bed; days before today with a complete food log. */
        public int late, full;
        public double kcal = Double.NaN, fibre = Double.NaN, kg = Double.NaN;
        public int fibreGoal = 30;
        /** Percent of body weight in 28 days; NaN when the newest weight is over two weeks old. */
        public double trend = Double.NaN;
        /** Sessions this week, -1 without any log, and days since the last one. */
        public int sessions = -1;
        public long gap;
        public double steps = Double.NaN;
        /** Days with a little caffeine close to bed, with a lot, and above 400 mg. */
        public int mild, bad, over;
        public double beforeBed = Double.NaN, scroll = Double.NaN;
        public int lateNights;
        /** Minutes on a screen a day, only shown. */
        public double screen = Double.NaN;
        /** There is a full day of screen time. */
        public boolean screens;
        /** Body signals away from normal last night, sleep not counted; -1 without a fresh night. */
        public int strained = -1;
        /** Today is marked as a day without training. */
        public boolean rest;
    }

    /** 0 fine to 3 needs attention, {@link #UNKNOWN} without data, and the finding in words. */
    public static final class Found {
        public final int level;
        public final String said;

        Found(int level, String said) {
            this.level = level;
            this.said = said;
        }
    }

    public static final class Top {
        /** The factors behind it, the leading one first. */
        public int[] about;
        public String goal, why, week;
        public int level;
        public String[] ways;
        public String missed = "";
    }

    /** Only links with studies behind them, worded as "can" and "may": cause, effect, weight, words. */
    private static final class Link {
        final int from, to;
        final double sure;
        final String said;

        Link(int from, int to, double sure, String said) {
            this.from = from;
            this.to = to;
            this.sure = sure;
            this.said = said;
        }
    }

    private static final Link[] LINKS = {
            new Link(CAFFEINE, SLEEP, 1.5, "Late caffeine can cut into your sleep."),
            new Link(SLEEP, TRAIN, 1.5, "Several short nights can cost strength and skill in training."),
            new Link(SLEEP, FOOD, 1.5, "Short nights make most people hungrier the next day."),
            new Link(SLEEP, READY, 1.5, "Short sleep can lower your HRV."),
            new Link(FOOD, WEIGHT, 1.5, "How you eat shows in your weight after a few weeks."),
            new Link(FOOD, TRAIN, 1.5, "Your training needs enough food and protein to build strength."),
            new Link(TRAIN, READY, 1.5, "Hard sessions pay off when easy days follow them."),
            new Link(SCREEN, SLEEP, 0.5, "Screens late in the evening may push your sleep back."),
            new Link(FOOD, SLEEP, 0.5, "Big meals late in the evening may make sleep lighter."),
            new Link(ACTIVITY, SLEEP, 0.5, "Moving more during the day can help you sleep."),
            new Link(ACTIVITY, READY, 0.5, "Easy walking helps you recover without costing strength."),
            new Link(FIBRE, FOOD, 0.5, "High fibre foods are mostly plants, so your meals improve with them.")};

    private static final Star[] RECORD = {
            new Star("Wear your ring to bed tonight", "Fewer than three nights are recorded this week, so your sleep cannot be judged yet.", "Record five of the next seven nights.", 0),
            new Star("Log every meal today", "Fewer than three days this week have a complete food log, so your food and fibre cannot be judged yet.", "Log everything on five of the next seven days.", 0),
            new Star("Log every meal today", "Fewer than three days this week have a complete food log, so your fibre cannot be judged yet.", "Log everything on five of the next seven days.", 0),
            new Star("Log your next workout", "There is no training on record yet.", "Log three sessions in the next seven days.", 0),
            new Star("Wear your ring tonight for a fresh reading", "There is no reading from last night, so your recovery is unknown.", "Record five of the next seven nights.", 0),
            null, // no caffeine logged is no caffeine
            new Star("Open Healthbase once today", "There is no full day of screen time yet.", "Open it once a day for seven days.", 0),
            new Star("Wear your watch or ring today", "There is no full day of steps this week.", "Wear one of them on all seven days.", 0),
            new Star("Weigh yourself tomorrow morning", "Your last weight is more than two weeks old, so its direction is unknown.", "Weigh yourself twice this week, before breakfast.", 0)};

    /** Days of the last seven with a real meal in the three hours before the bedtime goal. */
    public static int lateDays(List<double[]> meals, Bed bed) {
        boolean[] day = new boolean[7];
        int cut = 1440 + (bed == null ? -60 : bed.goal) - DINNER_BEFORE, n = 0;
        for (double[] m : meals) day[(int) m[0]] |= evening((int) m[1]) > cut && m[2] >= MEAL;
        for (boolean b : day) if (b) n++;
        return n;
    }

    /**
     * {days with a little caffeine close to bed, days with a lot, days above 400 mg}. A lot: more than 100 mg in
     * the nine hours before bed, or 200 mg in the thirteen.
     */
    public static int[] lateCaffeine(List<int[]> drinks, Bed bed) {
        int[][] days = new int[7][3];
        int target = 1440 + (bed == null ? -60 : bed.goal);
        for (int[] d : drinks) {
            int left = target - evening(d[1]);
            if (left < CAFFEINE_HOURS * 60) days[d[0]][0] += d[2];
            if (left < 13 * 60) days[d[0]][1] += d[2];
            days[d[0]][2] += d[2];
        }
        int[] out = new int[3];
        for (int[] d : days) {
            if (d[0] > 100 || d[1] >= 200) out[1]++;
            else if (d[0] > 0) out[0]++;
            if (d[2] > 400) out[2]++;
        }
        return out;
    }

    private static final Found NONE = new Found(UNKNOWN, "");

    /** Every factor's level and finding, by its number. */
    public static Found[] judge(Signs s) {
        Found[] out = new Found[COUNT];
        out[SLEEP] = NONE;
        if (s.slept.size() >= 3) {
            double avg = 0;
            int first = Integer.MAX_VALUE, end = Integer.MIN_VALUE;
            for (int v : s.slept) avg += v / (double) s.slept.size();
            for (int v : s.wakes) {
                first = Math.min(first, v);
                end = Math.max(end, v);
            }
            int level = avg < 360 ? 3 : avg < 390 || s.last > 0 && s.last < 300 ? 2 : avg < 420 || end - first > 90 ? 1 : 0;
            out[SLEEP] = new Found(s.slept.size() < 5 ? Math.min(level, 2) : level, avg < 420 || level == 0 ? "You sleep " + hm(avg) + " a night, naps included."
                    : level == 2 ? "You slept only " + hm(s.last) + " last night." : "Your wake-up time moved by " + hm(end - first) + " this week.");
        }
        boolean thin = s.trend <= -TREND && s.full >= 3 && s.kcal < 25 * s.kg;
        out[FOOD] = thin ? new Found(3, "Your weight is dropping and your logged days average only about " + tens(s.kcal) + " kcal.")
                : s.late >= 2 ? new Found(s.late >= 4 ? 2 : 1, "You ate late on " + s.late + " of the last 7 days.") : s.full < 3 ? NONE : new Found(0, "Your meals are well timed.");
        double share = s.fibre / s.fibreGoal;
        out[FIBRE] = s.full < 3 || Double.isNaN(share) ? NONE : new Found(share < 0.5 ? 3 : share < 0.75 ? 2 : share < 1 ? 1 : 0,
                "You average about " + Math.round(s.fibre) + " g of fibre a day" + (share < 1 ? ", and " + s.fibreGoal + " g is the target." : ", which reaches your target."));
        out[TRAIN] = s.sessions < 0 ? NONE : new Found(s.gap >= 10 ? 3 : s.sessions <= 1 ? 2 : s.sessions == 2 ? 1 : 0,
                "You trained " + (s.sessions == 0 ? "not at all" : s.sessions == 1 ? "once" : s.sessions == 2 ? "twice" : s.sessions + " times") + " in the last 7 days.");
        out[READY] = s.strained < 0 ? NONE : new Found(Math.min(3, s.strained), s.strained == 0 ? "Your body signals are close to your normal."
                : (s.strained == 1 ? "One" : s.strained == 2 ? "Two" : "Three") + " of your body signals " + (s.strained == 1 ? "is" : "are") + " away from your normal.");
        int close = s.mild + s.bad;
        out[CAFFEINE] = new Found(s.bad >= 4 || s.over >= 2 ? 3 : s.bad >= 2 ? 2 : s.bad > 0 || s.mild >= 2 ? 1 : 0, s.over >= 2 ? "You had more than 400 mg of caffeine on " + s.over + " of the last 7 days."
                : close > 0 ? "You had caffeine close to bedtime on " + close + " of the last 7 days." : "Your caffeine stays clear of your sleep.");
        out[SCREEN] = NONE;
        if (s.screens) {
            double bed = Double.isNaN(s.beforeBed) ? 0 : s.beforeBed, scroll = Double.isNaN(s.scroll) ? 0 : s.scroll;
            int n = s.lateNights, level = n >= 4 && out[SLEEP].level >= 2 ? 3 : bed >= 45 || n >= 4 || scroll >= 120 ? 2 : bed >= 15 || n >= 2 || scroll >= 45 ? 1 : 0;
            out[SCREEN] = new Found(level, level == 0 ? "Your screens stay clear of your sleep."
                    : n >= 4 || n >= 2 && level == 1 ? "Your phone was in use after midnight on " + n + " of the last 7 nights."
                    : bed >= 45 || bed >= 15 && level == 1 ? "You were on a screen for " + Math.round(bed) + " of the last 60 minutes before sleep." : "You scroll for " + hm(scroll) + " a day.");
        }
        out[ACTIVITY] = Double.isNaN(s.steps) ? NONE : new Found(s.steps < 3000 ? 3 : s.steps < 5000 ? 2 : s.steps < 7000 ? 1 : 0, "You average " + String.format(Locale.US, "%,d", Math.round(s.steps)) + " steps a day.");
        double t = s.trend;
        out[WEIGHT] = Double.isNaN(t) ? NONE : new Found(t <= -5 ? 3 : t <= -3 ? 2 : Math.abs(t) >= TREND ? 1 : 0,
                Math.abs(t) < TREND ? "Your weight is steady." : "Your weight is " + (t > 0 ? "up " : "down ") + String.format(Locale.US, "%.1f", Math.abs(t)) + " percent in four weeks.");
        return out;
    }

    public static List<int[]> rank(int[] levels) {
        return rank(levels, new boolean[COUNT]);
    }

    /**
     * Up to three groups of factors that matter most, each with its leading factor first. What is on track or behind
     * you for today ({@code done}) is no goal any more. With nothing left, tonight's sleep is the next thing.
     */
    public static List<int[]> rank(int[] levels, boolean[] done) {
        int[] v = new int[COUNT];
        for (int i = 0; i < COUNT; i++) v[i] = done[i] ? 0 : Math.max(0, levels[i]);
        if (v[READY] >= 2) v[TRAIN] = 0; // rest comes before a missed session
        final double[] score = new double[COUNT];
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < COUNT; i++) {
            double more = 0;
            for (Link l : LINKS) if (l.from == i && v[l.to] >= 2) more += l.sure;
            score[i] = levels[i] == UNKNOWN && !done[i] ? 5 : v[i] == 0 ? 0 : SHARE[i] * v[i] + Math.min(3, more);
            if (score[i] > 0) order.add(i);
        }
        java.util.Collections.sort(order, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return Double.compare(score[b], score[a]);
            }
        });
        List<int[]> families = new ArrayList<int[]>();
        families.add(new int[] {FOOD, FIBRE, WEIGHT});
        families.add(new int[] {TRAIN, READY});
        int cause = -1;
        for (int k : order) if (cause < 0 && (k == CAFFEINE || k == SCREEN) && v[k] >= 2) cause = k;
        if (v[SLEEP] >= 2 && cause >= 0) families.add(new int[] {SLEEP, cause});
        List<int[]> groups = new ArrayList<int[]>();
        boolean[] used = new boolean[COUNT];
        for (int k : order) {
            if (used[k]) continue;
            used[k] = true;
            int[] g = {k};
            for (int[] f : families) {
                if (!has(f, k)) continue;
                for (int x : f) {
                    // problems of one family are one goal; so are food and fibre when neither is known
                    if (used[x] || !(levels[k] != UNKNOWN ? v[x] > 0 : levels[x] == UNKNOWN && x != WEIGHT && k != WEIGHT)) continue;
                    used[x] = true;
                    g = Arrays.copyOf(g, g.length + 1);
                    g[g.length - 1] = x;
                }
            }
            groups.add(g);
        }
        List<int[]> top = new ArrayList<int[]>(groups.subList(0, Math.min(3, groups.size())));
        boolean fibre = false;
        for (int[] g : top) fibre |= has(g, FIBRE);
        if (v[FIBRE] >= 2 && !fibre) for (int[] g : groups) if (has(g, FIBRE)) top.set(2, g);
        if (top.isEmpty()) top.add(new int[] {SLEEP});
        return top;
    }

    private static boolean has(int[] all, int x) {
        for (int v : all) if (v == x) return true;
        return false;
    }

    /** Why each factor is no goal now: "done today", "rest day" or "on track"; null when it still asks for something. */
    public static String[] settled(Signs signs, Star[] stars) {
        Found[] found = judge(signs);
        String[] out = new String[COUNT];
        for (int i = 0; i < COUNT; i++) {
            String done = stars[i] == null ? "" : stars[i].done;
            if (found[i].level == 0 || found[i].level > 0 && !done.isEmpty()) out[i] = done.isEmpty() ? "on track" : done;
        }
        return out;
    }

    /** Points out of 100 for the overall score, by factor. Sleep, recovery and training carry half of it. */
    public static final int[] POINTS = {20, 10, 10, 15, 15, 5, 5, 10, 10};
    /** The order around the ring. */
    public static final int[] ROUND = {SLEEP, READY, TRAIN, ACTIVITY, FOOD, FIBRE, WEIGHT, CAFFEINE, SCREEN};

    private static double clip(double v) {
        return Math.max(0, Math.min(100, v));
    }

    /** How the last seven days score, 0 to 100 by factor, NaN without enough data. */
    public static double[] scores(Signs s) {
        Found[] found = judge(s);
        double[] out = new double[COUNT];
        Arrays.fill(out, Double.NaN);
        if (found[SLEEP].level != UNKNOWN) { // four fifths for time asleep, one fifth for getting up at the same time
            double avg = 0;
            for (int v : s.slept) avg += v / (double) s.slept.size();
            int spread = java.util.Collections.max(s.wakes) - java.util.Collections.min(s.wakes);
            out[SLEEP] = 0.8 * clip((avg - 240) / (SLEEP_NEED - 240) * 100) + 0.2 * clip((180 - spread) / 120.0 * 100);
        }
        if (s.strained >= 0) out[READY] = clip(100 - 30 * s.strained);
        if (s.sessions >= 0) out[TRAIN] = clip(s.sessions / 3.0 * 100);
        if (!Double.isNaN(s.steps)) out[ACTIVITY] = clip(s.steps / STEP_GOAL * 100);
        if (s.full >= 3) {
            out[FOOD] = Math.min(clip(100 - 15 * s.late), found[FOOD].level == 3 ? 30 : 100);
            if (!Double.isNaN(s.fibre)) out[FIBRE] = clip(s.fibre / s.fibreGoal * 100);
        }
        if (!Double.isNaN(s.trend)) out[WEIGHT] = clip(100 - 20 * Math.max(0, Math.abs(s.trend) - TREND / 2));
        out[CAFFEINE] = clip(100 - 10 * s.mild - 25 * s.bad - 20 * s.over);
        if (s.screens) {
            double bed = Double.isNaN(s.beforeBed) ? 0 : s.beforeBed, scroll = Double.isNaN(s.scroll) ? 0 : s.scroll;
            out[SCREEN] = clip(100 - Math.min(40, bed * 0.8) - Math.min(30, 7.5 * s.lateNights) - Math.min(30, Math.max(0, scroll - 30) / 3));
        }
        return out;
    }

    /** 0 to 100 over the factors that are known, -1 while those carry less than half of the points. */
    public static int overall(double[] scores) {
        double sum = 0;
        int of = 0;
        for (int i = 0; i < COUNT; i++) {
            if (Double.isNaN(scores[i])) continue;
            sum += POINTS[i] * scores[i];
            of += POINTS[i];
        }
        return of < 50 ? -1 : (int) (sum / of + 0.5);
    }

    /** Up to three goals for everything, always the next thing to do. {@code stars}: the goal of each factor's own page. */
    public static List<Top> overview(Signs signs, Star[] stars) {
        Found[] found = judge(signs);
        int[] level = new int[COUNT];
        for (int i = 0; i < COUNT; i++) level[i] = found[i].level;
        if (signs.rest && level[TRAIN] > 0) level[TRAIN] = 0; // a day marked as not training is not nagged about
        boolean[] done = new boolean[COUNT];
        for (int i = 0; i < COUNT; i++) done[i] = level[i] != UNKNOWN && stars[i] != null && !stars[i].done.isEmpty();
        List<Top> out = new ArrayList<Top>();
        List<String> said = new ArrayList<String>();
        for (int[] g : rank(level, done)) {
            Top t = new Top();
            int lead = g[0];
            t.about = g;
            t.level = level[lead];
            out.add(t);
            // with a cause of short sleep beside it, the week is about that cause
            Star star = t.level == UNKNOWN || stars[lead] == null ? RECORD[lead] : stars[lead], after = t.level != UNKNOWN && lead == SLEEP && g.length > 1 && stars[g[1]] != null ? stars[g[1]] : star;
            t.goal = star.goal;
            t.missed = star.missed;
            t.ways = star.ways;
            t.week = after.week;
            t.why = star.why;
            if (t.level == UNKNOWN) continue;
            StringBuilder why = new StringBuilder(found[lead].said);
            if (g.length > 1) why.append(' ').append(found[g[1]].said);
            if (t.level > 0) {
                int n = 0;
                // links inside the group first, then the surest between two things that are both off
                for (int pass = 0; pass < 4; pass++) {
                    for (Link l : LINKS) {
                        boolean from = has(g, l.from), to = has(g, l.to);
                        if (n >= 2 || !from && !to || (from && to) != (pass < 2) || (l.sure > 1) != (pass % 2 == 0) || level[l.from] <= 0 || level[l.to] <= 0 || said.contains(l.said)) continue;
                        why.append(' ').append(l.said);
                        said.add(l.said);
                        n++;
                    }
                }
                if (n == 0) {
                    for (Link l : LINKS) {
                        if (n >= 2 || l.from != lead || said.contains(l.said)) continue;
                        why.append(' ').append(l.said);
                        said.add(l.said);
                        n++;
                    }
                }
            }
            t.why = why.toString();
        }
        return out;
    }

    /** Food that covers about this many grams. */
    public static String fibreIdea(double gap) {
        return gap <= 5 ? "a pear or an apple" : gap <= 9 ? "a cup of raspberries, or a pear and a handful of almonds" : gap <= 16 ? "a cup of cooked lentils or beans"
                : "beans or lentils at one meal, and oats, fruit or wholegrain bread at another";
    }

    /** How one earlier day of eating went and what to do better. {@code meals}: {minute of the day, kcal or NaN} of that day only. */
    public static List<String> foodDay(List<double[]> meals, double grams, int goal, Bed bed) {
        List<String> out = new ArrayList<String>();
        if (meals.isEmpty()) {
            out.add("Nothing is logged for this day.");
            return out;
        }
        double total = 0;
        boolean open = false;
        int last = -1;
        for (double[] m : meals) {
            open |= Double.isNaN(m[1]);
            total += Double.isNaN(m[1]) ? 0 : m[1];
            if (m[1] >= MEAL) last = Math.max(last, (int) (m[0] < MORNING ? m[0] + 1440 : m[0]));
        }
        if (open) out.add("Some entries have no calories yet, so this day is not complete.");
        else if (total < 1000) out.add("Only about " + tens(total) + " kcal is logged, so meals are probably missing.");
        if (!Double.isNaN(grams)) {
            double gap = goal - grams;
            String idea = fibreIdea(gap);
            out.add(gap < 1 ? "You reached your fibre goal with about " + Math.round(grams) + " g."
                    : "You were " + Math.round(gap) + " g short on fibre. " + Character.toUpperCase(idea.charAt(0)) + idea.substring(1) + " covers about that much.");
        }
        if (last >= 0) {
            int cut = 1440 + (bed == null ? -60 : bed.goal) - DINNER_BEFORE;
            out.add("Your last meal was at " + clock(last) + ". " + (last > cut ? "Finish by " + clock(cut) + ", three hours before your bedtime, for lighter digestion at night." : "That was early enough for good sleep."));
        }
        return out;
    }

    /**
     * {@code avg}: grams a day over the complete days, or NaN; {@code now}: grams so far today. Goes up about 5 g at
     * a time, because a jump causes bloating.
     */
    public static Star fibre(double avg, double now, int goal) {
        return fibre(avg, now, goal, false);
    }

    public static Star fibre(double avg, double now, int goal, boolean tomorrow) {
        boolean none = Double.isNaN(avg);
        int aim = none || avg >= goal - 5 ? goal : (int) (avg / 5 + 0.5) * 5 + 5;
        String said = none ? "" : "You average about " + Math.round(avg) + " g a day and the target is " + goal + " g. ", have = "Today stands at about " + Math.round(now) + " g.";
        String week = none ? "Log every meal on five of the next seven days, so your fibre average is right." : avg >= goal ? "Stay near this. More than 40 g a day brings no extra benefit."
                : "Go up by about 5 g a day each week and drink plenty of water with it. A sudden jump can cause bloating.";
        return now >= aim ? new Star("Choose a breakfast with fibre for tomorrow", said + have + " That is today's step reached. Keep drinking water with it.", week, 0,
                        new String[] {"Porridge with berries has about 8 g.", "Two slices of wholegrain toast with peanut butter have about 7 g.", "A pear or an apple beside it adds about 5 g."}).done("done today")
                : tomorrow ? new Star("Reach " + aim + " g of fibre tomorrow", said + have + " Dinner time is over, so start with breakfast: porridge with berries has about 8 g.", week, 0)
                : new Star("Reach " + aim + " g of fibre today", said + have + " The rest is about " + fibreIdea(aim - now) + ".", week, 0);
    }

    public static Star weight(double trend) {
        return weight(trend, false);
    }

    public static Star weight(double trend, boolean tomorrow) {
        String day = tomorrow ? "tomorrow" : "today";
        if (trend <= -TREND) return new Star("Add one more serve of rice, bread or potatoes " + day, "Your weight is dropping.", "Weigh yourself twice this week. If you are not trying to lose weight and it keeps dropping, see your doctor.", 0);
        if (trend >= TREND) return new Star("Fill half your plate with vegetables " + day, "Your weight is rising.", "Keep the protein up and weigh yourself twice this week. Muscle weighs too, so look at your strength as well.", 0);
        return new Star("Weigh yourself tomorrow morning", "Your weight is steady. Two readings a week show early when that changes.", "Weigh yourself twice this week, before breakfast.", 0);
    }
}
