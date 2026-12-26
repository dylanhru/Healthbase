package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Puts one log of this phone back to how it was, for the Undo of a message. Healthbase takes over the whole log with the next export. */
public final class Undo {
    private Undo() {}

    public static final String CAFFEINE = "openring_caffeine", WEIGHT = "openring_weight", PRESSURE = "openring_pressure", STRESS = "openring_stress",
            GAMES = "openring_games", WORKOUTS = "openring_workouts";

    /** Call it before the change; run what it gives to take the change back. */
    public static Runnable of(final Context c, final String log) {
        final SharedPreferences sp = c.getApplicationContext().getSharedPreferences(log, Context.MODE_PRIVATE);
        final String was = sp.getString("log", "");
        final int noCoffee = Prefs.of(c).noCoffee();
        return new Runnable() {
            @Override
            public void run() {
                sp.edit().putString("log", was).apply();
                if (log.equals(CAFFEINE)) Prefs.of(c).setNoCoffee(noCoffee);
            }
        };
    }
}
