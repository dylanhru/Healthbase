package app.openring.watch;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

import app.openring.core.WatchSettings;

/** Everything the watch keeps: what waits for the phone, the last numbers from the phone, and which answers are still to come. */
final class Box {
    private Box() {}

    private static final Set<Runnable> watching = new LinkedHashSet<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("healthbase", Context.MODE_PRIVATE);
    }

    static long now() {
        return System.currentTimeMillis() / 1000;
    }

    /** Pages draw themselves again when something changed. Only from the main thread. */
    static void watch(Runnable r, boolean on) {
        if (on) watching.add(r);
        else watching.remove(r);
    }

    static void changed() {
        main.post(() -> {
            for (Runnable r : watching.toArray(new Runnable[0])) r.run();
        });
    }

    // ---- what waits ----

    static synchronized JSONArray queue(Context c) {
        return Queue.list(sp(c).getString("queue", null));
    }

    /** Keeps an entry and sends it at once when the phone is near. Returns its id, or null when far too much waits already. */
    static synchronized String add(Context c, JSONObject e) {
        JSONArray q = queue(c);
        if (q.length() >= Queue.MOST) return null;
        long id = Math.max(System.currentTimeMillis(), sp(c).getLong("id", 0) + 1);
        try {
            e.put("id", "w" + id);
            if (!e.has("at")) e.put("at", now());
        } catch (org.json.JSONException x) {
            throw new IllegalArgumentException(x);
        }
        sp(c).edit().putLong("id", id).putString("queue", Queue.add(q, e, ZoneId.systemDefault()).toString()).commit(); // on the disk before anything else happens
        if ("tell".equals(e.optString("op"))) waitFor(c, "w" + id, now());
        changed();
        Link.soon(c);
        return "w" + id;
    }

    /** Takes an entry back: out of the queue when it still waits, and also on the phone, where it may have arrived with only the answer lost. */
    static synchronized void undo(Context c, String id) {
        Set<String> one = new HashSet<>();
        one.add(id);
        sp(c).edit().putString("queue", Queue.without(queue(c), one).toString()).commit();
        stopWaiting(c, id);
        add(c, Queue.of("op", "back", "of", id));
    }

    static synchronized void acked(Context c, JSONArray acks) {
        Set<String> gone = new HashSet<>();
        for (int i = 0; i < acks.length(); i++) {
            JSONObject a = acks.optJSONObject(i);
            gone.add(a.optString("id"));
            if (!a.optBoolean("ok")) {
                stopWaiting(c, a.optString("id"));
                Notes.problem(c, a.optString("why"));
            }
        }
        if (!gone.isEmpty()) sp(c).edit().putString("queue", Queue.without(queue(c), gone).toString()).commit();
    }

    // ---- answers to notes ----

    static synchronized JSONObject waiting(Context c) {
        return Queue.parse(sp(c).getString("waiting", null));
    }

    static synchronized void waitFor(Context c, String id, long since) {
        JSONObject w = waiting(c);
        try {
            w.put(id, since);
        } catch (org.json.JSONException ignored) {
            return;
        }
        sp(c).edit().putString("waiting", w.toString()).commit();
    }

    static synchronized void stopWaiting(Context c, String id) {
        JSONObject w = waiting(c);
        w.remove(id);
        sp(c).edit().putString("waiting", w.toString()).commit();
    }

    static JSONArray notes(Context c) {
        return Queue.list(sp(c).getString("notes", null));
    }

    /** New notes from the phone: tells about those from this watch that are sorted now. */
    static void notes(Context c, JSONArray notes) {
        sp(c).edit().putString("notes", notes.toString()).apply();
        JSONObject w = waiting(c);
        for (int i = 0; i < notes.length(); i++) {
            JSONObject n = notes.optJSONObject(i);
            if (!n.optBoolean("done") || !w.has(n.optString("by"))) continue;
            stopWaiting(c, n.optString("by"));
            Notes.sorted(c, n);
        }
    }

    // ---- the day, as the phone sees it ----

    static JSONObject day(Context c) {
        return Queue.parse(sp(c).getString("day", null));
    }

    static void day(Context c, JSONObject day) {
        sp(c).edit().putString("day", day.toString()).apply();
    }

    /** False when the last numbers are from another day, so "today" would be wrong. */
    static boolean fresh(JSONObject day) {
        return Queue.day(day, ZoneId.systemDefault()) == LocalDate.now().toEpochDay();
    }

    static int set(Context c, String key) {
        JSONObject s = day(c).optJSONObject("set");
        return s != null && s.has(key) ? s.optInt(key) : WatchSettings.start(key);
    }

    // ---- workout ----

    /** Sets done today: what waits here is newer than what the phone sent. */
    static JSONArray done(Context c, String session, JSONObject row) {
        JSONArray q = queue(c);
        long today = LocalDate.now().toEpochDay();
        for (int i = q.length() - 1; i >= 0; i--) {
            JSONObject o = q.optJSONObject(i);
            if (o.optString("op").equals("sets") && o.optString("session").equals(session) && o.optString("exercise").equals(row.optString("x")) && Queue.day(o, ZoneId.systemDefault()) == today) return o.optJSONArray("sets");
        }
        JSONArray d = row.optJSONArray("done");
        return d == null || !fresh(day(c)) ? new JSONArray() : d;
    }

    static synchronized void sets(Context c, String session, String exercise, JSONArray sets, double kg) {
        JSONObject day = day(c), train = day.optJSONObject("train");
        JSONArray all = train == null ? null : train.optJSONArray("sessions");
        for (int i = 0; all != null && i < all.length(); i++) {
            if (!all.optJSONObject(i).optString("id").equals(session)) continue;
            JSONArray rows = all.optJSONObject(i).optJSONArray("rows");
            for (int k = 0; k < rows.length(); k++) {
                try {
                    if (rows.optJSONObject(k).optString("x").equals(exercise)) rows.optJSONObject(k).put("done", sets).put("kg", kg);
                } catch (org.json.JSONException ignored) {
                    // numbers and lists always fit
                }
            }
        }
        if (fresh(day)) day(c, day);
        add(c, Queue.of("op", "sets", "session", session, "exercise", exercise, "sets", sets, "kg", String.valueOf(kg)));
    }

    // ---- heart rate, a value a minute until it is sent ----

    static synchronized void beat(Context c, long at, int bpm) {
        JSONArray h = Queue.list(sp(c).getString("hr", null)), out = new JSONArray();
        for (int i = Math.max(0, h.length() - 720); i < h.length(); i++) out.put(h.optJSONArray(i));
        out.put(new JSONArray().put(at).put(bpm));
        sp(c).edit().putString("hr", out.toString()).apply();
    }

    static synchronized JSONArray beats(Context c) {
        return Queue.list(sp(c).getString("hr", null));
    }

    static synchronized void beatsSent(Context c, JSONArray sent) {
        long last = sent.length() == 0 ? 0 : sent.optJSONArray(sent.length() - 1).optLong(0);
        JSONArray h = beats(c), out = new JSONArray();
        for (int i = 0; i < h.length(); i++) if (h.optJSONArray(i).optLong(0) > last) out.put(h.optJSONArray(i));
        sp(c).edit().putString("hr", out.toString()).apply();
    }
}
