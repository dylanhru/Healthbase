package app.openring.data;

import android.content.Context;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/**
 * Pixel Watch readings per day. Healthbase on the Mac gets them from Google Health and writes
 * pixel-watch.json into the sync folder; the app only reads that file and never goes online.
 * The field names are the ones of the ring's day summaries.
 */
public final class Watch {
    private Watch() {}

    public static final String FILE = "pixel-watch.json";

    /** Day summaries by ISO date; empty when there is no file. */
    public static JSONObject days(Context c) {
        JSONObject o = Json.parse(AutoExport.read(c, FILE));
        JSONObject days = o == null ? null : o.optJSONObject("days");
        return days == null ? new JSONObject() : days;
    }

    public static final String LIVE = "pixel-watch-live.json";

    /** Newest minutes: heart [[time, bpm], ...], last [time, bpm], steps today; empty when there is no file. */
    public static JSONObject live(Context c) {
        if (Prefs.of(c).demo()) return demoLive(System.currentTimeMillis() / 60000 * 60);
        JSONObject o = Json.parse(AutoExport.read(c, LIVE));
        return WatchLink.withHeart(c, o == null ? new JSONObject() : o);
    }

    private static JSONObject demoLive(long now) {
        org.json.JSONArray heart = new org.json.JSONArray();
        org.json.JSONArray last = null;
        for (int i = 120; i >= 4; i--) {
            last = new org.json.JSONArray();
            last.put(now - i * 60L);
            last.put(Math.round(68 + 9 * Math.sin(i / 11.0) + 4 * Math.sin(i / 2.3)));
            heart.put(last);
        }
        JSONObject o = new JSONObject();
        Json.put(o, "heart", (Object) heart);
        Json.put(o, "last", (Object) last);
        return o;
    }

    /** Made up watch days next to the demo's ring days. */
    public static JSONObject demo(Map<String, JSONObject> ring) {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, JSONObject> e : ring.entrySet()) {
            JSONObject r = e.getValue(), w = new JSONObject();
            Json.put(w, "asleep_min", Json.d(r, "asleep_min") * 0.96);
            Json.put(w, "rhr", Json.d(r, "rhr") + 4);
            Json.put(w, "hrv", Json.d(r, "hrv") * 0.9);
            Json.put(w, "spo2", Json.d(r, "spo2") - 0.6);
            Json.put(w, "breath", Json.d(r, "breath") + 0.4);
            Json.put(w, "temp_dev", Json.d(r, "temp_dev") + 0.1);
            Json.put(w, "steps", Math.rint(Json.d(r, "steps") * 1.12));
            Json.put(w, "ring_only_steps", Math.rint(Json.d(r, "steps") * 0.06));
            Json.put(out, e.getKey(), (Object) w);
        }
        return out;
    }

    /** The newest date (ISO) that has this field, or null. */
    public static String newest(JSONObject days, String field) {
        String best = null;
        for (Iterator<String> it = days.keys(); it.hasNext();) {
            String k = it.next();
            if (Double.isNaN(Json.d(days.optJSONObject(k), field))) continue;
            if (best == null || k.compareTo(best) > 0) best = k;
        }
        return best;
    }
}
