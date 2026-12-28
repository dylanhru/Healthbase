package app.openring.data;

import android.content.Context;
import android.content.Intent;

/**
 * Syncthing-Fork carries the sync folder to the computer. Android often puts it to sleep, and then nothing goes over. It can be
 * asked to start, once "Service Control by Broadcast" is on in its settings; without that it ignores this. Opening it always works.
 */
public final class Syncthing {
    private Syncthing() {}

    private static final String[] APPS = {"com.github.catfriend1.syncthingfork", "com.github.catfriend1.syncthingandroid"};
    /** While something waits, how often it is sent again. */
    private static final long AGAIN = 60000;
    private static long last;

    private static Intent launch(Context c) {
        for (String app : APPS) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(app);
            if (i != null) return i;
        }
        return null;
    }

    public static boolean installed(Context c) {
        return launch(c) != null;
    }

    /** Asks it to run now. */
    public static void wake(Context c) {
        Intent there = launch(c);
        if (there == null || Prefs.of(c).demo()) return;
        String app = there.getComponent().getPackageName();
        try {
            c.sendBroadcast(new Intent(app + ".action.START").setPackage(app).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND));
        } catch (RuntimeException ignored) {
            // it then sends when it runs the next time
        }
    }

    public static void open(Context c) {
        Intent there = launch(c);
        if (there != null) c.startActivity(there.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** Something on the open page still waits for the computer: sends it again, at most once a minute. */
    public static void waiting(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (last != 0 && now - last < AGAIN) return;
        last = now;
        AutoExport.sendSoon(c);
    }
}
