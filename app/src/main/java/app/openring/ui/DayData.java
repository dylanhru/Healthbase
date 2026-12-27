package app.openring.ui;

import android.content.Context;

import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.openring.data.Db;
import app.openring.data.Json;

/** Everything one screen needs for a date: the day summary, its main sleep, naps and history. */
public final class DayData {
    public LocalDate date;
    /** Pixel Watch day summaries by ISO date (never null). */
    public JSONObject watchDays = new JSONObject();
    /** The watch's newest minutes from Healthbase (never null). */
    public JSONObject watchLive = new JSONObject();
    /** Every logged workout, phone and Mac, oldest first. */
    public List<app.openring.core.training.Training.Entry> workouts = new ArrayList<app.openring.core.training.Training.Entry>();
    /** Logged body weight, {unix seconds, kg}, oldest first. */
    public List<double[]> weights = new ArrayList<double[]>();
    /** Logged blood pressure, {unix seconds, upper, lower, pulse or NaN}, oldest first. */
    public List<double[]> pressures = new ArrayList<double[]>();
    /** Phone and Mac screen time up to today and gaming; null if it could not be read. */
    public app.openring.data.Screens.Info screens;
    /** The North Star goals for today, whatever date is shown; null if they could not be worked out. */
    public app.openring.data.Facts facts;
    /** How stressed the last 28 days felt and what the body showed; null if it could not be read. */
    public app.openring.data.StressLog.Info stress;
    /** All food notes, and what was logged on the Mac lately, for the message that something came in. */
    public List<app.openring.core.analysis.FoodLog.Entry> notes = new ArrayList<app.openring.core.analysis.FoodLog.Entry>();
    public Map<String, String[]> fromMac = new HashMap<String, String[]>();
    public JSONObject day;
    public JSONObject night;
    public final List<JSONObject> naps = new ArrayList<JSONObject>();
    /** Sleeps outside the night to show: for today those that ended in the last 24 hours, for another day its own. Newest first. */
    public final List<JSONObject> lately = new ArrayList<JSONObject>();
    /** Day summaries for the 30 days ending at {@link #date}, keyed by ISO date. */
    public final Map<String, JSONObject> history = new HashMap<String, JSONObject>();
    /** Newest readings from the last sync (for the Body page). */
    public app.openring.data.RightNow now;
    /** Main nights from 30 days before the selected date up to today, oldest first. */
    public final List<JSONObject> recent = new ArrayList<JSONObject>();
    /** Screen time of the selected date and the days before (Screen tab, Today ring); null if it could not be read. */
    public app.openring.data.ScreenDays.Info screen;
    /** The zone this day is shown in: its main night's, else the zone noted then, else the phone's (issue #22). */
    public java.time.ZoneId zone = java.time.ZoneId.systemDefault();

    public static DayData load(Context c, LocalDate date) {
        Db db = Db.get(c);
        DayData d = new DayData();
        d.date = date;
        String key = date.toString();
        d.day = Json.parse(db.dayJson(key));
        for (String s : db.nightsJson(key, key, false)) {
            JSONObject o = Json.parse(s);
            if (o == null) continue;
            if (o.optBoolean("main")) d.night = o;
            else d.naps.add(o);
        }
        java.time.ZoneId phone = java.time.ZoneId.systemDefault();
        java.time.ZoneId noted = app.openring.core.analysis.ClockChange.zone(db.zoneAt(date.atTime(12, 0).atZone(phone).toEpochSecond()));
        d.zone = Json.zone(d.night, noted == null ? phone : noted);
        for (String s : db.nightsJson(date.minusDays(30).toString(), LocalDate.now().plusDays(1).toString(), true)) {
            JSONObject o = Json.parse(s);
            if (o != null) d.recent.add(o);
        }
        try {
            d.now = app.openring.data.RightNow.load(c);
        } catch (RuntimeException ignored) {
        }
        try {
            app.openring.data.Prefs p = app.openring.data.Prefs.of(c);
            d.screen = app.openring.data.ScreenDays.info(db, date, d.zone, p.screenGoalMin(), p.screenExcluded(),
                    p.screenMinShowMin() * 60.0, p.sleepSounds());
        } catch (RuntimeException ignored) {
        }
        for (String[] r : db.daysJson(date.minusDays(29).toString(), key)) {
            JSONObject o = Json.parse(r[1]);
            if (o != null) d.history.put(r[0], o);
        }
        try {
            app.openring.data.Caffeine.take(c);
            app.openring.data.Food.take(c);
            app.openring.data.Tell.take(c);
            app.openring.data.Workouts.takeWarm(c);
            app.openring.data.Workouts.takeEdits(c);
            app.openring.data.Shared.take(c);
            d.watchDays = app.openring.data.Prefs.of(c).demo() ? app.openring.data.Watch.demo(d.history) : app.openring.data.Watch.days(c);
        } catch (RuntimeException ignored) {
        }
        try {
            d.watchLive = app.openring.data.Watch.live(c);
            d.workouts = app.openring.data.Workouts.load(c);
            app.openring.data.Photos.update(c);
        } catch (RuntimeException ignored) {
        }
        try {
            d.weights = app.openring.data.Weights.load(c);
            d.pressures = app.openring.data.Pressures.load(c);
            d.screens = app.openring.data.Screens.load(c, LocalDate.now());
        } catch (RuntimeException ignored) {
        }
        try {
            d.notes = app.openring.data.Food.entries(c);
            d.fromMac = app.openring.data.FromMac.logs(c, d.notes, d.workouts);
        } catch (RuntimeException ignored) {
        }
        try {
            d.stress = app.openring.data.StressLog.load(c, d.watchDays);
        } catch (RuntimeException ignored) {
        }
        try {
            lately(d, db);
            if (d.lately.isEmpty() && d.date.equals(LocalDate.now()) && app.openring.data.Prefs.of(c).demo()) d.lately.add(demoNap(System.currentTimeMillis() / 1000 - 7200));
        } catch (RuntimeException ignored) {
        }
        try {
            d.facts = app.openring.data.Facts.load(c, d.watchDays, d.watchLive, d.now, d.screens, d.workouts, d.weights);
        } catch (RuntimeException ignored) {
        }
        return d;
    }

    /** A made up nap of 45 minutes for the demo. */
    private static JSONObject demoNap(long end) {
        StringBuilder hr = new StringBuilder(), st = new StringBuilder();
        for (int i = 0; i < 9; i++) hr.append(i == 0 ? "" : ",").append('[').append(end - 2700 + i * 300 + 150).append(',').append(new int[] {66, 63, 60, 58, 56, 55, 57, 61, 65}[i]).append(']');
        for (int i = 0; i < 90; i++) st.append(i < 6 || i > 86 ? '4' : i > 34 && i < 58 ? '1' : '2');
        return Json.parse("{\"start\":" + (end - 2700) + ",\"end\":" + end + ",\"asleep_min\":40.5,\"source\":\"signals\",\"lowest_hr\":55,\"avg_hrv\":62,\"stages\":\"" + st + "\",\"hr_series\":[" + hr + "]}");
    }

    private static void lately(DayData d, Db db) {
        d.lately.addAll(d.naps);
        if (d.date.equals(LocalDate.now())) {
            String before = d.date.minusDays(1).toString();
            for (String s : db.nightsJson(before, before, false)) {
                JSONObject o = Json.parse(s);
                if (o != null && !o.optBoolean("main") && Json.d(o, "end") >= System.currentTimeMillis() / 1000 - 86400) d.lately.add(o);
            }
        }
        if (d.lately.isEmpty()) { // only the watch saw it
            JSONObject w = d.watchDays == null ? null : d.watchDays.optJSONObject(d.date.toString());
            org.json.JSONArray more = w == null ? null : w.optJSONArray("naps");
            for (int i = 0; more != null && i < more.length(); i++) if (more.optJSONObject(i) != null) d.lately.add(more.optJSONObject(i));
        }
        java.util.Collections.sort(d.lately, new java.util.Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                return Double.compare(Json.d(b, "end"), Json.d(a, "end"));
            }
        });
    }

    public double ring(String field) {
        return Json.d(day, field);
    }

    public double watch(String field) {
        return Json.d(watchDays.optJSONObject(date.toString()), field);
    }

    /** Ring and watch together for the selected day. */
    public double both(String field) {
        if ("rhr".equals(field)) return app.openring.core.analysis.Combine.alone(ring(field), watch(field), ringAround());
        return combine(field, ring(field), watch(field), ringOnlySteps(date)) + ("asleep_min".equals(field) ? otherSleep(date) : 0);
    }

    /** Minutes asleep outside the night, from the device that recorded most of them, so nothing counts twice. */
    double otherSleep(LocalDate day) {
        double r = Json.d(history.get(day.toString()), "extra_min"), w = Json.d(watchDays.optJSONObject(day.toString()), "extra_min");
        return Math.max(Double.isNaN(r) ? 0 : r, Double.isNaN(w) ? 0 : w);
    }

    /** Ring steps of a day from times the watch recorded nothing, NaN when that is not known. */
    double ringOnlySteps(LocalDate day) {
        return Json.d(watchDays.optJSONObject(day.toString()), "ring_only_steps");
    }

    /** Whether the ring gave a resting heart rate in the days up to the selected one. */
    boolean ringAround() {
        for (double v : series("rhr", app.openring.core.analysis.Combine.ALONE_DAYS)) if (!Double.isNaN(v)) return true;
        return false;
    }

    private static double combine(String field, double r, double w, double ringOnly) {
        return "steps".equals(field) ? app.openring.core.analysis.Combine.steps(r, w, ringOnly) : app.openring.core.analysis.Combine.average(r, w);
    }

    /** True when the watch has anything for the selected day. */
    public boolean hasWatch() {
        return watchDays.optJSONObject(date.toString()) != null;
    }

    public double[] ringSeries(String field, int n) {
        return finished(field, series(field, n));
    }

    public double[] watchSeries(String field, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = Json.d(watchDays.optJSONObject(date.minusDays(n - 1 - i).toString()), field);
        return finished(field, out);
    }

    public double[] bothSeries(String field, int n) {
        double[] r = ringSeries(field, n), w = watchSeries(field, n);
        if ("rhr".equals(field)) {
            for (int i = 0; i < n; i++) r[i] = app.openring.core.analysis.Combine.alone(r[i], w[i], ringAround());
            return r;
        }
        for (int i = 0; i < n; i++) r[i] = combine(field, r[i], w[i], ringOnlySteps(date.minusDays(n - 1 - i))) + ("asleep_min".equals(field) ? otherSleep(date.minusDays(n - 1 - i)) : 0);
        return r;
    }

    /** Today's step count still grows, so it is no full day for an average. */
    private double[] finished(String field, double[] days) {
        if ("steps".equals(field) && date.equals(LocalDate.now())) days[days.length - 1] = Double.NaN;
        return days;
    }

    /** Values of a day field for the {@code n} days ending at the selected date (NaN if missing). */
    public double[] series(String field, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            JSONObject o = history.get(date.minusDays(n - 1 - i).toString());
            out[i] = Json.d(o, field);
        }
        return out;
    }

    /** Score value from a nested score object of a day summary, or NaN. */
    public double[] scoreSeries(String field, int n) {
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            JSONObject o = history.get(date.minusDays(n - 1 - i).toString());
            JSONObject s = o == null ? null : o.optJSONObject(field);
            out[i] = s == null || !s.has("value") ? Double.NaN : s.optDouble("value");
        }
        return out;
    }

    public String[] weekdayLabels(int n) {
        String[] l = new String[n];
        for (int i = 0; i < n; i++) {
            String s = date.minusDays(n - 1 - i).getDayOfWeek().getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault());
            l[i] = s;
        }
        return l;
    }

    public double score(String key) {
        if ("screen".equals(key)) return screen == null || screen.score == null ? Double.NaN : screen.score.value;
        if ("sleep".equals(key)) {
            JSONObject s = night == null ? null : night.optJSONObject("score");
            return s == null || !s.has("value") ? Double.NaN : s.optDouble("value");
        }
        JSONObject s = day == null ? null : day.optJSONObject(key);
        return s == null || !s.has("value") ? Double.NaN : s.optDouble("value");
    }

    public JSONObject scoreObj(String key) {
        if ("sleep".equals(key)) return night == null ? null : night.optJSONObject("score");
        return day == null ? null : day.optJSONObject(key);
    }

    /** The zone a night is shown in: its own, else this day's (issue #22). */
    public java.time.ZoneId zoneOf(JSONObject night) {
        return Json.zone(night, zone);
    }

    /** The orange line after a trip: the main night's zone differs from the main night before it (issue #22). */
    public String travelLine() {
        if (night == null) return null;
        double start = Json.d(night, "start");
        JSONObject prev = null;
        for (JSONObject o : recent) if (Json.d(o, "start") < start && (prev == null || Json.d(o, "start") > Json.d(prev, "start"))) prev = o;
        if (prev == null) return null;
        double mid = (start + Json.d(night, "end")) / 2;
        return app.openring.core.analysis.ClockChange.travel(prev.optString("zone", null), night.optString("zone", null), mid);
    }

    public boolean empty() {
        return day == null && night == null;
    }
}
