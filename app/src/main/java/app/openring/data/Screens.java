package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.openring.core.analysis.AllScreens;
import app.openring.core.analysis.ScreenTime;

/**
 * Screen time of the phone and, through the sync folder, of the Mac (healthbase-screen.json), and the
 * gaming log. Games timed here go to the sync folder as open-ring-games.csv, those logged in Healthbase
 * come from healthbase-games.csv.
 */
public final class Screens {
    private Screens() {}

    public static final String GAMES = "open-ring-games.csv", MAC_GAMES = "healthbase-games.csv", MAC = "healthbase-screen.json";
    private static final String KEY = "log";

    /** What the Screen page shows, up to today. */
    public static final class Info {
        public AllScreens.Day[] days = new AllScreens.Day[0];
        /** Gaming minutes per day, 12 weeks from a Monday, today last. */
        public double[] games = new double[0];
        public LocalDate gamesFrom;
        /** Screen time per day over the same 12 weeks. */
        public final Map<LocalDate, Double> totals = new java.util.HashMap<LocalDate, Double>();
        /** The last 8 days from midnight to midnight, today last. */
        public List<AllScreens.Timeline> timeline = new ArrayList<AllScreens.Timeline>();
        /** Start of a running game and whether it was started on this phone. */
        public double playing = Double.NaN;
        public boolean mine;
        public List<AllScreens.Night> nights = new ArrayList<AllScreens.Night>();
        public int lateNights;
        /** The Mac's apps today with their minutes, most used first. */
        public List<String> macApps = new ArrayList<String>();
        public List<Double> macMinutes = new ArrayList<Double>();
        public boolean mac;
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_games", Context.MODE_PRIVATE);
    }

    /** In the order they were entered. */
    private static List<double[]> own(Context c) {
        return AllScreens.games(sp(c).getString(KEY, ""));
    }

    private static void store(Context c, List<double[]> log) {
        sp(c).edit().putString(KEY, AllScreens.toCsv(log)).apply();
    }

    public static synchronized void startGame(Context c) {
        List<double[]> log = own(c);
        for (double[] g : log) if (Double.isNaN(g[1])) return;
        log.add(new double[] {System.currentTimeMillis() / 1000, Double.NaN});
        store(c, log);
    }

    public static synchronized void stopGame(Context c) {
        List<double[]> log = own(c);
        for (double[] g : log) if (Double.isNaN(g[1])) g[1] = Math.max(g[0] + 60, Math.min(System.currentTimeMillis() / 1000, g[0] + AllScreens.MAX_GAME_S));
        store(c, log);
    }

    /** A session that was not timed, {start, stop}. */
    public static synchronized void addGame(Context c, double[] session) {
        List<double[]> log = own(c);
        log.add(session);
        store(c, log);
    }

    /** Takes back the last entry of this phone; false when there is nothing. */
    public static synchronized boolean undoGame(Context c) {
        List<double[]> log = own(c);
        if (log.isEmpty()) return false;
        log.remove(log.size() - 1);
        store(c, log);
        return true;
    }

    public static void csv(Context c, OutputStream os) throws IOException {
        os.write(AllScreens.toCsv(own(c)).getBytes(StandardCharsets.UTF_8));
    }

    /** Reads the database and the sync folder, so call it from a worker thread. */
    public static Info load(Context c, LocalDate today) {
        Info in = new Info();
        ZoneId z = ZoneId.systemDefault();
        Db db = Db.get(c);
        boolean demo = Prefs.of(c).demo();
        double now = System.currentTimeMillis() / 1000.0, from = today.minusDays(60).atStartOfDay(z).toEpochSecond(), to = today.plusDays(1).atStartOfDay(z).toEpochSecond();
        List<double[]> rest = ScreenDays.sounds(db, Prefs.of(c).sleepSounds(), from, to), phone = ScreenTime.subtract(db.screen(from, to), rest);
        Map<String, List<double[]>> apps = ScreenDays.without(db.apps(from, to), rest);
        Set<String> left = Prefs.of(c).screenExcluded();
        if (!left.isEmpty()) phone = ScreenTime.subtract(phone, ScreenTime.ranges(apps, left));

        List<double[]> mac = new ArrayList<double[]>(), macFun = new ArrayList<double[]>(), macGame = new ArrayList<double[]>(), games = demo ? demoGames(today, z) : own(c);
        double macFirst = Double.NaN, first = db.screenStart(true);
        if (demo) {
            for (int i = 0; i < 16; i++) {
                double a = today.minusDays(i).atTime(9, 30).atZone(z).toEpochSecond();
                if (today.minusDays(i).getDayOfWeek().getValue() < 6) mac.add(new double[] {a, Math.min(now, a + 5 * 3600 + 900 * (i % 5))});
            }
            macFirst = today.minusDays(16).atStartOfDay(z).toEpochSecond();
        } else {
            JSONObject o = Json.parse(AutoExport.read(c, MAC));
            JSONArray s = o == null ? null : o.optJSONArray("sessions"), a = o == null ? null : o.optJSONArray("apps");
            macFirst = Json.d(o, "since");
            ranges(s, mac);
            ranges(o == null ? null : o.optJSONArray("fun"), macFun);
            ranges(o == null ? null : o.optJSONArray("game"), macGame);
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONArray r = a.optJSONArray(i);
                if (r == null) continue;
                in.macApps.add(r.optString(0));
                in.macMinutes.add(r.optDouble(1));
            }
        }
        in.mac = !mac.isEmpty();
        for (double[] g : games) {
            if (!Double.isNaN(g[1])) continue;
            in.playing = g[0];
            in.mine = true;
        }
        if (!demo) {
            List<double[]> there = AllScreens.games(AutoExport.read(c, MAC_GAMES));
            for (double[] g : there) if (Double.isNaN(g[1]) && !in.mine) in.playing = g[0];
            games.addAll(there);
        }
        AllScreens all = new AllScreens(phone, first < 0 ? Double.NaN : first, apps, mac, macFirst, AllScreens.played(games, now), z);
        in.days = all.days(today, 14);
        in.gamesFrom = app.openring.core.training.Training.monday(today).minusWeeks(11);
        AllScreens.Day[] long12 = all.days(today, (int) java.time.temporal.ChronoUnit.DAYS.between(in.gamesFrom, today) + 1);
        in.games = new double[long12.length];
        for (int i = 0; i < long12.length; i++) {
            in.games[i] = long12[i].game;
            in.totals.put(long12[i].date, long12[i].total);
        }
        in.timeline = all.timeline(today, 8, macFun, macGame, rest);
        in.lateNights = all.lateNights(today);
        for (String js : db.nightsJson(today.minusDays(59).toString(), today.toString(), true)) {
            JSONObject o = Json.parse(js);
            if (o == null) continue;
            double start = Json.d(o, "sleep_start");
            if (Double.isNaN(start)) start = Json.d(o, "start");
            AllScreens.Night n = all.night(LocalDate.parse(o.optString("day")), start, Json.d(o, "asleep_min"), Json.d(o, "avg_hrv"), Json.d(o, "lowest_hr"));
            if (n != null) in.nights.add(n);
        }
        return in;
    }

    private static void ranges(JSONArray from, List<double[]> to) {
        for (int i = 0; from != null && i < from.length(); i++) {
            JSONArray r = from.optJSONArray(i);
            if (r != null) to.add(new double[] {r.optDouble(0), r.optDouble(1)});
        }
    }

    /** A few made up evenings. */
    private static List<double[]> demoGames(LocalDate today, ZoneId z) {
        List<double[]> out = new ArrayList<double[]>();
        int[] ago = {3, 10, 11, 24, 38, 52, 53, 71}, min = {50, 95, 40, 60, 120, 45, 80, 30};
        for (int i = 0; i < ago.length; i++) {
            double a = today.minusDays(ago[i]).atTime(20, 0).atZone(z).toEpochSecond();
            out.add(new double[] {a, a + min[i] * 60});
        }
        return out;
    }
}
