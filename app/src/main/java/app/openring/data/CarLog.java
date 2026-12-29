package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import app.openring.core.CarQuick;
import app.openring.core.analysis.FoodLog;

/** What is said in the car goes into the same logs as everything else. The last entry is remembered, so that it can be taken back by voice. */
public final class CarLog {
    private CarLog() {}

    private static final String KIND = "kind", KEY = "key", WHAT = "what", AT = "at";
    private static final int DAYS = 30;
    /** After this long "take that back" no longer means an entry from the last drive. */
    private static final long FRESH = 6 * 3600;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_car", Context.MODE_PRIVATE);
    }

    private static void remember(Context c, String kind, String key, String what) {
        sp(c).edit().putString(KIND, kind).putString(KEY, key).putString(WHAT, what).putLong(AT, System.currentTimeMillis() / 1000).commit();
    }

    /** A note for the Mac to sort. False when nothing was in it. */
    public static synchronized boolean note(Context c, String said) {
        String id = Tell.addAt(c, System.currentTimeMillis(), said);
        if (id == null) return false;
        remember(c, "tell", id, "your note");
        AutoExport.logsSoon(c);
        return true;
    }

    /** Logs it at once and returns what to read out. Reads the food log for the same meal, so call it from a worker thread. */
    public static synchronized String quick(Context c, CarQuick.Log l) {
        long now = System.currentTimeMillis() / 1000;
        String found = null;
        if (l.kind.equals(CarQuick.BACK)) return back(c);
        if (l.kind.equals(CarQuick.CAFFEINE)) remember(c, "caffeine", Caffeine.addAt(c, now, (int) l.a, l.name), l.name);
        else if (l.kind.equals(CarQuick.WEIGHT)) remember(c, "weight", String.valueOf(Weights.addAt(c, now, l.a)), "your weight");
        else if (l.kind.equals(CarQuick.PRESSURE)) remember(c, "pressure", String.valueOf(Pressures.addAt(c, now, new double[] {l.a, l.b, l.c > 0 ? l.c : Double.NaN})), "your blood pressure");
        else if (l.kind.equals(CarQuick.LAST_COFFEE)) {
            Prefs.of(c).setNoCoffee(Caffeine.day());
            remember(c, "mark", "", "the last coffee");
        } else if (l.kind.equals(CarQuick.SAME)) {
            found = usual(c, l);
            if (found != null) remember(c, "food", Food.addAt(c, now * 1000, found), found);
        }
        AutoExport.logsSoon(c);
        return CarQuick.done(l, found);
    }

    /** A meal from the list of what is eaten often, logged as eaten now. */
    public static synchronized String food(Context c, String said) {
        String id = Food.addAt(c, System.currentTimeMillis(), said);
        if (id == null) return "Nothing was logged.";
        remember(c, "food", id, said);
        AutoExport.logsSoon(c);
        return "Logged: " + said + ". Say take that back to undo.";
    }

    private static String usual(Context c, CarQuick.Log l) {
        ZoneId z = ZoneId.systemDefault();
        long from = Food.dayStart(DAYS);
        List<FoodLog.Entry> all = new ArrayList<FoodLog.Entry>(Food.entries(c));
        Collections.sort(all, new Comparator<FoodLog.Entry>() {
            @Override
            public int compare(FoodLog.Entry a, FoodLog.Entry b) {
                return Long.compare(b.at, a.at);
            }
        });
        List<String> said = new ArrayList<String>();
        List<Integer> minute = new ArrayList<Integer>();
        for (FoodLog.Entry e : all) {
            if (e.at < from || e.said.equals(FoodLog.PHOTO)) continue;
            ZonedDateTime t = Instant.ofEpochSecond(e.at).atZone(z);
            said.add(e.said);
            minute.add(t.getHour() * 60 + t.getMinute());
        }
        int[] m = new int[minute.size()];
        for (int i = 0; i < m.length; i++) m[i] = minute.get(i);
        ZonedDateTime n = ZonedDateTime.now(z);
        return CarQuick.usual(said.toArray(new String[0]), m, (int) l.a, (int) l.b, n.getHour() * 60 + n.getMinute());
    }

    /** Takes back the last entry of this drive, once. */
    private static String back(Context c) {
        SharedPreferences p = sp(c);
        String kind = p.getString(KIND, null), what = p.getString(WHAT, null);
        if (kind == null || System.currentTimeMillis() / 1000 - p.getLong(AT, 0) > FRESH) return CarQuick.back(null);
        if (kind.equals("mark")) Prefs.of(c).setNoCoffee(0);
        else WatchLink.back(c, new String[] {kind, p.getString(KEY, "")});
        p.edit().clear().commit();
        AutoExport.logsSoon(c);
        return CarQuick.back(what);
    }
}
