package app.openring.core.analysis;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Phone and Mac screen time together, the habits to watch and gaming. Time with both screens on counts
 * once. The same rules as Healthbase's screen.py. Ranges are {start, stop} in unix seconds.
 */
public final class AllScreens {
    /** Instagram and Facebook: sitting and scrolling. Brave is mostly YouTube, often next to something else. */
    public static final String[] HABITS = {"com.instagram.android", "com.facebook.katana", "com.brave.browser"};
    public static final String[] HABIT_NAMES = {"Instagram", "Facebook", "Brave, mostly YouTube"};
    /** The longest gaming session that counts, for a timer that was forgotten. */
    public static final int MAX_GAME_S = 12 * 3600;
    /** Nights needed before sleep after less and after more screen time is compared. */
    public static final int NEED_NIGHTS = 8;

    /** Minutes of one day; NaN before the first full day of a device. */
    public static final class Day {
        public LocalDate date;
        public double phone, mac, total, both, scroll, game;
        public final double[] habits = new double[HABITS.length];
    }

    /** One night with the screen use before it: minutes in the last hour, on the day before, and scrolling that day. */
    public static final class Night {
        public LocalDate wake;
        public double bed, day, scroll, sleep, hrv, rhr;
    }

    private final List<double[]> phone, mac, both, scroll, games;
    private final Map<String, List<double[]>> apps;
    private final double phoneFirst, macFirst;
    private final ZoneId zone;

    /** @param phoneFirst start of the first stored session of the phone, {@code macFirst} of the Mac; NaN when there is none */
    public AllScreens(List<double[]> phone, double phoneFirst, Map<String, List<double[]>> apps, List<double[]> mac, double macFirst, List<double[]> games, ZoneId zone) {
        this.phone = ScreenTime.mergeRanges(phone);
        this.mac = ScreenTime.mergeRanges(mac);
        this.games = ScreenTime.mergeRanges(games);
        this.apps = apps;
        this.phoneFirst = phoneFirst;
        this.macFirst = macFirst;
        this.zone = zone;
        both = join(this.phone, this.mac);
        scroll = join(app(0), app(1));
    }

    private static List<double[]> join(List<double[]> a, List<double[]> b) {
        List<double[]> all = new ArrayList<double[]>(a);
        all.addAll(b);
        return ScreenTime.mergeRanges(all);
    }

    private List<double[]> app(int habit) {
        List<double[]> r = apps.get(HABITS[habit]);
        return r == null ? Collections.<double[]>emptyList() : r;
    }

    private double at(LocalDate d) {
        return d.atStartOfDay(zone).toEpochSecond();
    }

    private double first() {
        return Double.isNaN(macFirst) ? phoneFirst : Double.isNaN(phoneFirst) ? macFirst : Math.min(phoneFirst, macFirst);
    }

    /** The {@code n} days ending with {@code last}, oldest first. */
    public Day[] days(LocalDate last, int n) {
        Day[] out = new Day[n];
        for (int i = 0; i < n; i++) {
            Day x = out[i] = new Day();
            x.date = last.minusDays(n - 1 - i);
            double a = at(x.date), b = at(x.date.plusDays(1));
            x.phone = a >= phoneFirst ? ScreenTime.minutes(phone, a, b) : Double.NaN;
            x.mac = a >= macFirst ? ScreenTime.minutes(mac, a, b) : Double.NaN;
            x.total = a >= first() ? ScreenTime.minutes(both, a, b) : Double.NaN;
            x.both = Double.isNaN(x.total) ? Double.NaN : Math.max(0, (Double.isNaN(x.phone) ? 0 : x.phone) + (Double.isNaN(x.mac) ? 0 : x.mac) - x.total);
            for (int h = 0; h < HABITS.length; h++) x.habits[h] = a >= phoneFirst ? ScreenTime.minutes(app(h), a, b) : Double.NaN;
            x.scroll = x.habits[0] + x.habits[1];
            x.game = ScreenTime.minutes(games, a, b);
        }
        return out;
    }

    /** Null when the phone's screen use before this night is not known. */
    public Night night(LocalDate wake, double sleepStart, double sleep, double hrv, double rhr) {
        if (!(sleepStart - 3600 >= phoneFirst)) return null;
        Night n = new Night();
        n.wake = wake;
        n.sleep = sleep;
        n.hrv = hrv;
        n.rhr = rhr;
        n.bed = ScreenTime.minutes(both, sleepStart - 3600, sleepStart);
        double a = at(wake.minusDays(1)), b = at(wake);
        n.day = a >= phoneFirst ? ScreenTime.minutes(both, a, b) : Double.NaN;
        n.scroll = a >= phoneFirst ? ScreenTime.minutes(scroll, a, b) : Double.NaN;
        return n;
    }

    /** Of the last seven nights, those with the phone in use for 15 minutes or more between midnight and 4 am. */
    public int lateNights(LocalDate today) {
        int n = 0;
        for (int i = 0; i < 7; i++) {
            double a = at(today.minusDays(i));
            if (ScreenTime.minutes(phone, a, a + 4 * 3600) >= 15) n++;
        }
        return n;
    }

    /**
     * Averages {screen minutes, sleep, HRV, resting heart rate} of the nights after less and after more
     * screen use, split in the middle; {@code by}: 0 the last hour, 1 the day before, 2 scrolling. Null below
     * {@link #NEED_NIGHTS} nights.
     */
    public static double[][] compare(List<Night> nights, final int by) {
        List<Night> known = new ArrayList<Night>();
        for (Night n : nights) if (!Double.isNaN(use(n, by))) known.add(n);
        if (known.size() < NEED_NIGHTS) return null;
        Collections.sort(known, new Comparator<Night>() {
            @Override
            public int compare(Night a, Night b) {
                return Double.compare(use(a, by), use(b, by));
            }
        });
        int half = known.size() / 2;
        return new double[][] {means(known.subList(0, half), by), means(known.subList(known.size() - half, known.size()), by)};
    }

    static double use(Night n, int by) {
        return by == 0 ? n.bed : by == 1 ? n.day : n.scroll;
    }

    private static double[] means(List<Night> nights, int by) {
        double[] sum = new double[4];
        int[] count = new int[4];
        for (Night n : nights) {
            double[] v = {use(n, by), n.sleep, n.hrv, n.rhr};
            for (int i = 0; i < 4; i++) {
                if (Double.isNaN(v[i])) continue;
                sum[i] += v[i];
                count[i]++;
            }
        }
        for (int i = 0; i < 4; i++) sum[i] = count[i] == 0 ? Double.NaN : sum[i] / count[i];
        return sum;
    }

    /** Mean of the known values, NaN when there is none. */
    public static double mean(double... v) {
        double s = 0;
        int n = 0;
        for (double x : v) {
            if (Double.isNaN(x)) continue;
            s += x;
            n++;
        }
        return n == 0 ? Double.NaN : s / n;
    }

    // ---- what the time was spent on

    /** Kinds of screen time, and lanes of a day's timeline. */
    public static final int WORK = 0, FUN = 1, DAILY = 2, GAME = 3, REST = 4, ON_MAC = 0, ON_PHONE = 1, ON_CONSOLE = 2;
    public static final String[] KINDS = {"Work", "Entertainment", "Everyday", "Gaming", "Sleep sounds"}, LANES = {"Mac", "Phone", "Console"};
    /** Minutes per column of the timeline. */
    public static final int SLOT = 15;
    /** On the phone, anything not listed is everyday: messages, calls, maps, banking, camera. */
    private static final java.util.Set<String> PHONE_FUN = set(HABITS[0], HABITS[1], HABITS[2], "com.google.android.youtube", "com.netflix.mediaclient", "com.spotify.music",
            "com.zhiliaoapp.musically", "com.reddit.frontpage", "com.twitter.android", "com.disney.disneyplus", "com.amazon.avod.thirdpartyclient", "com.instagram.barcelona", "com.snapchat.android");
    private static final java.util.Set<String> PHONE_WORK = set("com.Slack", "com.microsoft.teams", "com.google.android.gm", "com.google.android.calendar", "com.anthropic.claude",
            "us.zoom.videomeetings", "com.microsoft.office.outlook", "com.google.android.apps.docs", "com.google.android.apps.docs.editors.docs",
            "com.google.android.apps.docs.editors.sheets", "com.linkedin.android", "com.hubspot.android", "com.xero.touch", "com.github.android");

    private static java.util.Set<String> set(String... s) {
        return new java.util.HashSet<String>(java.util.Arrays.asList(s));
    }

    private static List<double[]> since(List<double[]> ranges, double from) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] r : ranges) if (r[1] > from) out.add(r);
        return out;
    }

    /** One day from midnight to midnight. */
    public static final class Timeline {
        public LocalDate date;
        /** Minutes per lane, quarter of an hour and kind. */
        public final double[][][] slots = new double[LANES.length][][];
        /** Minutes per kind; two devices at once count once: gaming first, then entertainment, work, everyday, sleep sounds. */
        public final double[] total = new double[KINDS.length];
    }

    /** The last {@code n} days, oldest first. {@code macFun}, {@code macGame}: entertainment and games on the Mac; the rest of its time is work.
     * {@code rest}: sleep sounds, already taken out of the phone's use. */
    public List<Timeline> timeline(LocalDate last, int n, List<double[]> macFun, List<double[]> macGame, List<double[]> rest) {
        List<double[]> none = Collections.<double[]>emptyList(), everything = new ArrayList<double[]>();
        everything.add(new double[] {0, 4e9});
        double from = at(last.minusDays(n));
        List<double[]> on = since(phone, from), off = ScreenTime.subtract(everything, on), fun = ScreenTime.subtract(since(ScreenTime.ranges(apps, PHONE_FUN), from), off);
        List<double[]> work = ScreenTime.subtract(ScreenTime.subtract(since(ScreenTime.ranges(apps, PHONE_WORK), from), off), fun);
        List<List<List<double[]>>> lanes = new ArrayList<List<List<double[]>>>();
        lanes.add(java.util.Arrays.asList(ScreenTime.subtract(mac, join(macFun, macGame)), macFun, none, macGame, none));
        lanes.add(java.util.Arrays.asList(work, fun, ScreenTime.subtract(on, join(fun, work)), none, rest));
        lanes.add(java.util.Arrays.asList(none, none, none, ScreenTime.subtract(games, macGame), none));
        List<Timeline> out = new ArrayList<Timeline>();
        for (int i = n - 1; i >= 0; i--) {
            Timeline t = new Timeline();
            t.date = last.minusDays(i);
            double a = at(t.date), b = at(t.date.plusDays(1));
            if (!(b > first()) && !Double.isNaN(first())) continue;
            int count = (int) ((b - a) / 60 / SLOT);
            List<double[]> seen = new ArrayList<double[]>();
            for (int kind : new int[] {GAME, FUN, WORK, DAILY, REST}) {
                List<double[]> all = new ArrayList<double[]>();
                for (List<List<double[]>> lane : lanes) for (double[] r : lane.get(kind)) if (r[1] > a && r[0] < b) all.add(r);
                t.total[kind] = ScreenTime.minutes(ScreenTime.subtract(ScreenTime.mergeRanges(all), ScreenTime.mergeRanges(seen)), a, b);
                seen.addAll(all);
            }
            for (int l = 0; l < LANES.length; l++) {
                t.slots[l] = new double[count][KINDS.length];
                for (int kind = 0; kind < KINDS.length; kind++) {
                    List<double[]> near = new ArrayList<double[]>();
                    for (double[] r : lanes.get(l).get(kind)) if (r[1] > a && r[0] < b) near.add(r);
                    for (int s = 0; s < count && !near.isEmpty(); s++) {
                        double m = ScreenTime.minutes(near, a + s * SLOT * 60, a + (s + 1) * SLOT * 60);
                        t.slots[l][s][kind] = m < 0.2 ? 0 : m;
                    }
                }
            }
            out.add(t);
        }
        return out;
    }

    // ---- the gaming log: lines "start,stop" in unix seconds, stop empty while playing

    /** Sessions of a log, {start, stop}, stop NaN while playing; damaged lines are left out. */
    public static List<double[]> games(String csv) {
        List<double[]> out = new ArrayList<double[]>();
        if (csv == null) return out;
        for (String line : csv.split("\r?\n")) {
            String[] p = line.split(",", -1);
            if (p.length != 2 || !p[0].matches("\\d{1,12}") || !p[1].matches("\\d{0,12}")) continue;
            double a = Long.parseLong(p[0]), b = p[1].isEmpty() ? Double.NaN : Long.parseLong(p[1]);
            if (!(b <= a)) out.add(new double[] {a, b});
        }
        return out;
    }

    public static String toCsv(List<double[]> games) {
        StringBuilder sb = new StringBuilder("start,stop\n");
        for (double[] g : games) sb.append((long) g[0]).append(',').append(Double.isNaN(g[1]) ? "" : String.valueOf((long) g[1])).append('\n');
        return sb.toString();
    }

    /** The log for counting: a running session lasts until now, none longer than {@link #MAX_GAME_S}. */
    public static List<double[]> played(List<double[]> games, double now) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] g : games) out.add(new double[] {g[0], Math.min(Double.isNaN(g[1]) ? now : g[1], g[0] + MAX_GAME_S)});
        return out;
    }

    /** A session from two times of a day, {start, stop}; an end before the start is on the next day. Null when it is in the future or longer than 12 hours. */
    public static double[] session(LocalDate day, int from, int to, double now, ZoneId z) {
        double a = day.atTime(from / 60, from % 60).atZone(z).toEpochSecond(), b = (to > from ? day : day.plusDays(1)).atTime(to / 60, to % 60).atZone(z).toEpochSecond();
        return b > now || b - a > MAX_GAME_S || from == to ? null : new double[] {a, b};
    }
}
