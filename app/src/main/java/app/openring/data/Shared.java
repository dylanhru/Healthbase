package app.openring.data;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

import app.openring.core.SharedSettings;

/** Profile, goals and screen time switches, kept the same here and in Healthbase through the sync folder. */
public final class Shared {
    private Shared() {}

    public static final String FILE = "open-ring-settings.json", MAC = "healthbase-settings.json";

    private static Map<String, long[]> state(Prefs p) {
        Map<String, Integer> now = new HashMap<String, Integer>();
        now.put("age", p.age());
        now.put("sex", p.sex());
        now.put("height", p.heightCm());
        now.put("kcal", p.targetKcal());
        now.put("screen_goal", p.screenGoalMin());
        now.put("sleep_sounds", p.sleepSounds() ? 1 : 0);
        now.put("screen_awake", p.screenAwake() ? 1 : 0);
        Map<String, long[]> s = SharedSettings.note(SharedSettings.parse(p.sharedState()), now, System.currentTimeMillis() / 1000);
        p.setSharedState(SharedSettings.toJson(s));
        return s;
    }

    static synchronized String json(Context c) {
        return SharedSettings.toJson(state(Prefs.of(c)));
    }

    /** Takes over what was changed later in Healthbase. Reads the sync folder, so call it from a worker thread. */
    public static synchronized void take(Context c) {
        Prefs p = Prefs.of(c);
        if (p.demo()) return;
        Map<String, long[]> theirs = SharedSettings.parse(AutoExport.read(c, MAC));
        if (theirs.isEmpty()) return;
        Map<String, long[]> all = state(p), news = SharedSettings.newer(all, theirs, System.currentTimeMillis() / 1000);
        if (news.isEmpty()) return;
        int age = p.age(), sex = p.sex(), height = p.heightCm(), kcal = p.targetKcal();
        boolean profile = false;
        for (Map.Entry<String, long[]> e : news.entrySet()) {
            String k = e.getKey();
            int v = (int) e.getValue()[0];
            boolean changed = v != all.get(k)[0];
            all.put(k, e.getValue());
            if (!changed) continue;
            if (k.equals("screen_goal")) p.setScreenGoalMin(v);
            else if (k.equals("sleep_sounds")) p.setSleepSounds(v == 1);
            else if (k.equals("screen_awake")) p.setScreenAwake(v == 1);
            else {
                profile = true;
                if (k.equals("age")) age = v;
                else if (k.equals("sex")) sex = v;
                else if (k.equals("height")) height = v;
                else kcal = v;
            }
        }
        if (profile) {
            p.setProfile(age, sex, p.weightKg(), height, kcal);
            Db.get(c).put("analyzed_until", 0); // calories and scores follow with the next analysis
        }
        p.setSharedState(SharedSettings.toJson(all));
    }
}
