package app.openring.watch;

import java.time.Instant;
import java.time.ZoneId;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The rules for what waits on the watch, without Android so they can be tested. */
final class Queue {
    private Queue() {}

    static final int MOST = 200;

    /** Adds an entry. The sets of an exercise are sent as the whole list, so a newer one of the same day takes the place of an older one. */
    static JSONArray add(JSONArray q, JSONObject e, ZoneId z) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < q.length(); i++) {
            JSONObject o = q.optJSONObject(i);
            boolean same = "sets".equals(e.optString("op")) && "sets".equals(o.optString("op")) && o.optString("session").equals(e.optString("session"))
                    && o.optString("exercise").equals(e.optString("exercise")) && day(o, z) == day(e, z);
            boolean mark = "mark".equals(e.optString("op")) && "mark".equals(o.optString("op")) && o.optString("what").equals(e.optString("what"));
            if (!same && !mark) out.put(o);
        }
        out.put(e);
        return out;
    }

    static JSONArray without(JSONArray q, java.util.Set<String> ids) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < q.length(); i++) if (!ids.contains(q.optJSONObject(i).optString("id"))) out.put(q.optJSONObject(i));
        return out;
    }

    static long day(JSONObject e, ZoneId z) {
        return Instant.ofEpochSecond(e.optLong("at")).atZone(z).toLocalDate().toEpochDay();
    }

    static JSONObject of(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (JSONException e) {
            throw new IllegalArgumentException(e);
        }
        return o;
    }

    static JSONObject parse(String s) {
        try {
            return s == null ? new JSONObject() : new JSONObject(s);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static JSONArray list(String s) {
        try {
            return s == null ? new JSONArray() : new JSONArray(s);
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    /** Seconds after a note was sent when the watch asks what became of it. The Mac usually needs under a minute. */
    static final int[] ASK = {15, 30, 60, 120, 240, 480, 900, 1800, 3600, 10800};

    /** The next time to ask, or 0 when it is time to stop. */
    static long ask(long sent, long now) {
        for (int s : ASK) if (sent + s > now) return sent + s;
        return 0;
    }

    /** When to try again to reach the phone: soon at first, then less often. */
    static long retry(int failed, long now) {
        int[] wait = {20, 60, 180, 600, 900};
        return now + wait[Math.min(Math.max(0, failed), wait.length - 1)];
    }

    static boolean quiet(int from, int to, int minute) {
        if (from == 0 || from == to) return false;
        return from < to ? minute >= from && minute < to : minute >= from || minute < to;
    }

    /** What the notification of a sorted note says: {title, text}, or null when it is not wanted. {@code wanted}: 0 never, 1 only when something is missing, 2 always. */
    static String[] answer(JSONObject note, int wanted) {
        String did = note.optString("did").trim(), missed = note.optString("missed").trim();
        if (!note.optBoolean("done") || wanted == 0 || wanted == 1 && missed.isEmpty()) return null;
        if (missed.isEmpty()) return new String[] {"Logged", did.isEmpty() ? note.optString("said") : did};
        return new String[] {did.isEmpty() ? "Not logged" : "Partly logged", (did.isEmpty() ? "" : did + "\n") + missed};
    }
}
