package app.openring.data;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

import app.openring.core.SharedSettings;
import app.openring.core.WatchSettings;
import app.openring.core.training.Training;

/** Profile, goals and screen time switches, kept the same here and in Healthbase through the sync folder. */
public final class Shared {
    private Shared() {}

    public static final String FILE = "open-ring-settings.json", MAC = "healthbase-settings.json";

    private static Map<String, long[]> state(Context c, Prefs p) {
        Map<String, Integer> now = new HashMap<String, Integer>();
        now.put("age", p.age());
        now.put("sex", p.sex());
        now.put("height", p.heightCm());
        now.put("kcal", p.targetKcal());
        now.put("screen_goal", p.screenGoalMin());
        now.put("sleep_sounds", p.sleepSounds() ? 1 : 0);
        now.put("low_bp", p.lowBp() ? 1 : 0);
        now.put("bed_lead", p.bedLead());
        now.put("rest_day", p.restDay());
        now.put("no_coffee", p.noCoffee());
        now.put("napped", p.napped());
        now.put("screen_awake", p.screenAwake() ? 1 : 0);
        for (String[] s : WatchSettings.ALL) now.put(s[0], p.watchSet(s[0]));
        now.put("goal", Training.goals().indexOf(Workouts.goal(c)));
        Map<String, long[]> s = SharedSettings.note(SharedSettings.parse(p.sharedState()), now, System.currentTimeMillis() / 1000);
        p.setSharedState(SharedSettings.toJson(s));
        return s;
    }

    static synchronized String json(Context c) {
        Prefs p = Prefs.of(c);
        String own = SharedSettings.toJson(state(c, p));
        if (p.demo()) return own; // the demo has its own list of apps
        StringBuilder left = new StringBuilder();
        for (String pkg : p.screenExcluded()) left.append(left.length() == 0 ? "" : ",").append(pkg.replaceAll("[^A-Za-z0-9._-]", ""));
        return own.substring(0, own.length() - 1) + ", \"excluded_apps\": \"" + left + "\"}";
    }

    /** Takes over what was changed later in Healthbase. Reads the sync folder, so call it from a worker thread. */
    public static synchronized void take(Context c) {
        Prefs p = Prefs.of(c);
        if (p.demo()) return;
        Map<String, long[]> theirs = SharedSettings.parse(AutoExport.read(c, MAC));
        if (theirs.isEmpty()) return;
        Map<String, long[]> all = state(c, p), news = SharedSettings.newer(all, theirs, System.currentTimeMillis() / 1000);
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
            else if (k.equals("low_bp")) p.setLowBp(v == 1);
            else if (k.equals("bed_lead")) p.setBedLead(v);
            else if (k.equals("rest_day")) p.setRestDay(v);
            else if (k.equals("no_coffee")) p.setNoCoffee(v);
            else if (k.equals("napped")) p.setNapped(v);
            else if (k.equals("screen_awake")) p.setScreenAwake(v == 1);
            else if (k.startsWith("w_")) p.setWatchSet(k, v);
            else if (k.equals("goal")) Workouts.setGoal(c, Training.goals().get(v).id);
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
