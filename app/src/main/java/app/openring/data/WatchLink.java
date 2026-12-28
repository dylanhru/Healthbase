package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import app.openring.core.WatchLedger;
import app.openring.core.analysis.BloodPressure;
import app.openring.core.analysis.TellLog;
import app.openring.core.training.Training;

/**
 * What the Healthbase app on the watch sends: entries for the logs of this phone, each with its own id and the time it was
 * made, so it can wait on the watch until the phone is near. The logs, the sync folder and the Mac treat them like entries typed here.
 */
public final class WatchLink {
    private WatchLink() {}

    private static final String LEDGER = "ledger", HEART = "heart", ADDRESS = "address", NAME = "name", SEEN = "seen";
    /** Entries wait on the watch for at most this long, and its clock is the phone's. */
    private static final long OLD = 14 * 86400, AHEAD = 300;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_watch", Context.MODE_PRIVATE);
    }

    /** The paired watch that may connect, or null. */
    public static String address(Context c) {
        return sp(c).getString(ADDRESS, null);
    }

    public static String name(Context c) {
        return sp(c).getString(NAME, "your watch");
    }

    public static void allow(Context c, String address, String name) {
        sp(c).edit().putString(ADDRESS, address).putString(NAME, name == null ? "your watch" : name).putLong(SEEN, 0).apply();
    }

    /** Epoch seconds of the last contact, 0 for never. */
    public static long seen(Context c) {
        return sp(c).getLong(SEEN, 0);
    }

    public static void met(Context c) {
        sp(c).edit().putLong(SEEN, System.currentTimeMillis() / 1000).apply();
    }

    /** Logs everything in a request and answers for each entry: {"ack": [{id, ok, why}]}. An entry without an answer stays on the watch. */
    public static synchronized JSONObject take(Context c, JSONObject request) {
        JSONArray acks = new JSONArray(), todo = request.optJSONArray("do");
        boolean demo = Prefs.of(c).demo();
        for (int i = 0; todo != null && !demo && i < todo.length(); i++) {
            JSONObject a = todo.optJSONObject(i);
            if (a == null || !WatchLedger.valid(a.optString("id"))) continue;
            String why = null;
            try {
                one(c, a);
            } catch (IllegalArgumentException e) {
                why = e.getMessage() == null ? "This entry could not be read" : e.getMessage();
            }
            JSONObject ack = new JSONObject();
            Json.put(ack, "id", (Object) a.optString("id"));
            Json.put(ack, "ok", (Object) (why == null));
            if (why != null) Json.put(ack, "why", (Object) why);
            acks.put(ack);
        }
        JSONArray hr = request.optJSONArray("hr");
        if (hr != null && hr.length() > 0 && !demo) {
            List<long[]> samples = new ArrayList<long[]>();
            for (int i = 0; i < hr.length(); i++) if (hr.optJSONArray(i) != null) samples.add(new long[] {hr.optJSONArray(i).optLong(0), hr.optJSONArray(i).optLong(1)});
            sp(c).edit().putString(HEART, WatchLedger.heart(sp(c).getString(HEART, ""), samples, System.currentTimeMillis() / 1000)).apply();
        }
        JSONObject out = new JSONObject();
        Json.put(out, "ack", (Object) acks);
        if (demo) Json.put(out, "demo", (Object) true);
        return out;
    }

    private static void one(Context c, JSONObject a) {
        String id = a.optString("id"), op = a.optString("op"), ledger = sp(c).getString(LEDGER, "");
        if (WatchLedger.find(ledger, id) != null) return; // it came before, only the answer was lost
        long now = System.currentTimeMillis() / 1000, at = a.optLong("at");
        if (at < now - OLD) throw new IllegalArgumentException("Older than two weeks");
        at = at > now + AHEAD ? now : Math.min(at, now);
        String key;
        if (op.equals("tell") || op.equals("food")) {
            key = op.equals("tell") ? Tell.addAt(c, at * 1000, a.optString("said")) : Food.addAt(c, at * 1000, a.optString("said"));
            if (key == null) throw new IllegalArgumentException("Nothing was said");
        } else if (op.equals("caffeine")) {
            int mg = a.optInt("mg");
            if (mg < 1 || mg > 1000) throw new IllegalArgumentException("Not a dose of caffeine");
            key = Caffeine.addAt(c, at, mg, a.optString("note", "Caffeine"));
        } else if (op.equals("weight")) {
            double kg = a.optDouble("kg");
            if (!(kg >= 25 && kg <= 300)) throw new IllegalArgumentException("Not a body weight");
            key = String.valueOf(Weights.addAt(c, at, Math.round(kg * 10) / 10.0));
        } else if (op.equals("stress")) {
            int level = a.optInt("level");
            if (level < 1 || level > 5) throw new IllegalArgumentException("Not a stress level");
            StressLog.addAt(c, at, level);
            key = at + " " + level;
        } else if (op.equals("pressure")) {
            double[] r = BloodPressure.parse(String.valueOf(a.optInt("upper")), String.valueOf(a.optInt("lower")), a.optInt("pulse") > 0 ? String.valueOf(a.optInt("pulse")) : "");
            if (r == null) throw new IllegalArgumentException("Not a blood pressure");
            key = String.valueOf(Pressures.addAt(c, at, r));
        } else if (op.equals("sets")) {
            String session = a.optString("session"), exercise = a.optString("exercise");
            JSONArray n = a.optJSONArray("sets");
            StringBuilder sets = new StringBuilder();
            for (int i = 0; n != null && i < n.length(); i++) sets.append(n.optInt(i)).append(' ');
            int[] done = Training.parseSets(sets.toString());
            double kg = Training.parseKg(a.optString("kg", "0"));
            boolean none = n != null && n.length() == 0;
            if (Training.exercise(exercise) == null || !session.matches("[a-z]{1,12}") || done == null && !none || Double.isNaN(kg)) throw new IllegalArgumentException("Not a set of this plan");
            Workouts.put(c, at, session, exercise, done, kg);
            key = "";
        } else if (op.equals("mark")) {
            boolean on = a.optBoolean("on");
            if (Caffeine.today(at)) {
                if (a.optString("what").equals("rest")) Prefs.of(c).setRestDay(on ? (int) java.time.LocalDate.now().toEpochDay() : 0);
                else Prefs.of(c).setNoCoffee(on ? Caffeine.day() : 0);
            }
            key = "";
        } else if (op.equals("backnote")) {
            takeBack(c, a.optString("note"));
            key = "";
        } else if (op.equals("back")) {
            back(c, WatchLedger.find(ledger, a.optString("of")));
            key = "";
        } else {
            throw new IllegalArgumentException("Update Healthbase on the phone first");
        }
        sp(c).edit().putString(LEDGER, WatchLedger.add(ledger, id, op, key)).commit();
    }

    /** Takes one entry back. What is gone already needs nothing. */
    private static void back(Context c, String[] was) {
        if (was == null) return;
        String kind = was[0], key = was[1];
        if (kind.equals("tell")) Tell.takeBack(c, key);
        else if (kind.equals("food")) Food.forget(c, key);
        else if (kind.equals("caffeine")) Caffeine.remove(c, key);
        else if (kind.equals("weight")) Weights.remove(c, Long.parseLong(key));
        else if (kind.equals("pressure")) Pressures.remove(c, Long.parseLong(key));
        else if (kind.equals("stress")) StressLog.remove(c, Long.parseLong(key.split(" ")[0]), Integer.parseInt(key.split(" ")[1]));
    }

    /** What became of the newest notes, for the list on the watch. {@code by} is the watch's own id where it came from there. */
    public static JSONArray notes(Context c) {
        JSONArray out = new JSONArray();
        String ledger = sp(c).getString(LEDGER, "");
        for (TellLog.Note n : Tell.notes(c)) {
            if (out.length() == 12) break;
            JSONObject o = new JSONObject();
            Json.put(o, "id", (Object) n.id);
            Json.put(o, "at", (Object) n.at);
            Json.put(o, "said", (Object) (n.said.length() > 400 ? n.said.substring(0, 400) + "\u2026" : n.said));
            Json.put(o, "done", (Object) n.done);
            Json.put(o, "did", (Object) n.did);
            Json.put(o, "missed", (Object) n.missed);
            for (String line : ledger.split("\n")) if (line.endsWith("|tell|" + n.id)) Json.put(o, "by", (Object) line.substring(0, line.indexOf('|')));
            out.put(o);
        }
        return out;
    }

    /** Takes back a note made on this phone, from the list on the watch. */
    public static void takeBack(Context c, String id) {
        if (!Prefs.of(c).demo() && id.matches("t\\d{1,16}")) Tell.takeBack(c, id);
    }

    /** The minutes Google Health sent, with those measured by the watch app during a workout, which come at once. */
    static JSONObject withHeart(Context c, JSONObject live) {
        List<long[]> own = WatchLedger.heart(sp(c).getString(HEART, ""));
        if (own.isEmpty()) return live;
        java.util.TreeMap<Long, Double> all = new java.util.TreeMap<Long, Double>();
        for (long[] s : own) all.put(s[0], (double) s[1]);
        JSONArray heart = live.optJSONArray("heart");
        for (int i = 0; heart != null && i < heart.length(); i++) {
            JSONArray p = heart.optJSONArray(i);
            if (p != null) all.put(p.optLong(0), p.optDouble(1));
        }
        JSONArray out = new JSONArray(), last = null;
        for (java.util.Map.Entry<Long, Double> e : all.entrySet()) {
            JSONArray p = new JSONArray();
            p.put(e.getKey());
            p.put(Math.round(e.getValue()));
            out.put(p);
            last = p;
        }
        JSONArray theirs = live.optJSONArray("last");
        Json.put(live, "heart", (Object) out);
        if (theirs == null || last.optLong(0) > theirs.optLong(0)) Json.put(live, "last", (Object) last);
        return live;
    }
}
