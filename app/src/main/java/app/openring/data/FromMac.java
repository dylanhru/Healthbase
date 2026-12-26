package app.openring.data;

import android.content.Context;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.openring.core.analysis.BloodPressure;
import app.openring.core.analysis.BodyWeight;
import app.openring.core.analysis.CaffeineLog;
import app.openring.core.analysis.FoodLog;
import app.openring.core.analysis.News;
import app.openring.core.analysis.Stress;
import app.openring.core.training.Training;

/** What was logged in Healthbase in the last hours, for the message that it came in. */
public final class FromMac {
    private FromMac() {}

    private static final long RECENT = 12 * 3600;

    /** Key to {text, page}. Reads the sync folder, so call it from a worker thread. */
    public static Map<String, String[]> logs(Context c, List<FoodLog.Entry> notes, List<Training.Entry> workouts) {
        Map<String, String[]> out = new LinkedHashMap<String, String[]>();
        if (Prefs.of(c).demo()) return out;
        ZoneId z = ZoneId.systemDefault();
        long since = System.currentTimeMillis() / 1000 - RECENT;
        for (FoodLog.Entry e : notes) if (e.id.startsWith("m") && e.at >= since) out.put(e.id, new String[] {News.brief(e.said) + " logged on your Mac.", "food"});
        for (String[] p : Caffeine.recent(c, 20)) {
            if (p[2].endsWith(CaffeineLog.TAG) && Long.parseLong(p[0]) >= since)
                out.put("c" + p[0] + "|" + p[1], new String[] {p[2].substring(0, p[2].length() - CaffeineLog.TAG.length()) + ", " + p[1] + " mg, logged on your Mac.", "caffeine"});
        }
        for (double[] w : BodyWeight.fromCsv(AutoExport.read(c, Weights.MAC), z)) if (w[0] >= since) out.put("w" + (long) w[0], new String[] {w[1] + " kg logged on your Mac.", "body"});
        for (double[] p : BloodPressure.fromCsv(AutoExport.read(c, Pressures.MAC), z))
            if (p[0] >= since) out.put("p" + (long) p[0], new String[] {"Blood pressure " + (int) p[1] + "/" + (int) p[2] + " logged on your Mac.", "body"});
        for (long[] s : Stress.fromCsv(AutoExport.read(c, StressLog.MAC), z))
            if (s[0] >= since) out.put("s" + s[0], new String[] {"Stress logged on your Mac: " + Stress.LEVELS[(int) s[1] - 1].toLowerCase(java.util.Locale.US) + ".", "ready"});
        for (Training.Entry e : workouts) if (e.mac && e.at >= since) out.put("t" + e.at + e.session, new String[] {"A workout logged on your Mac.", "train"});
        return out;
    }
}
