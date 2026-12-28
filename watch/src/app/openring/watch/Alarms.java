package app.openring.watch;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.util.Iterator;
import org.json.JSONArray;
import org.json.JSONObject;

/** Wakes the watch for reminders, for answers to notes, and now and then for the newest numbers. The buttons of notifications land here too. */
public final class Alarms extends BroadcastReceiver {
    static final String WAKE = "wake", LOOK = "look", LATER = "later", BACK = "back", MARK = "mark", LEVEL = "level";
    /** A reminder is checked with the phone this long before it is shown, and forgotten when it is this late. */
    private static final int EARLY = 60, LATE = 1800;

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction() == null ? "" : i.getAction();
        if (a.equals(BACK)) {
            Box.undo(c, i.getStringExtra("id"));
            Notes.away(c, i.getStringExtra("tag"));
        } else if (a.equals(MARK)) {
            Box.add(c, Queue.of("op", "mark", "what", i.getStringExtra("what"), "on", true));
            Notes.away(c, i.getStringExtra("tag"));
        } else if (a.equals(LEVEL)) {
            Box.add(c, Queue.of("op", "stress", "level", i.getIntExtra("level", 3)));
            Notes.away(c, i.getStringExtra("tag"));
        } else if (a.equals(LATER)) {
            JSONObject r = Queue.parse(i.getStringExtra("reminder"));
            JSONArray later = Queue.list(Box.sp(c).getString("later", null));
            later.put(Queue.of("about", r.optString("about"), "title", r.optString("title"), "text", r.optString("text"), "at", Box.now() + Box.set(c, "w_later") * 60L));
            Box.sp(c).edit().putString("later", later.toString()).commit();
            Notes.away(c, i.getStringExtra("tag"));
            plan(c);
        } else {
            due(c);
            PendingResult wait = goAsync();
            boolean asking = Box.waiting(c).length() > 0 && Box.queue(c).length() == 0 && a.equals(WAKE) && !soonDue(c);
            java.util.concurrent.atomic.AtomicBoolean told = new java.util.concurrent.atomic.AtomicBoolean();
            Runnable finish = () -> {
                if (told.compareAndSet(false, true)) wait.finish();
            };
            Link.run(c, asking ? Link.NOTES : Link.DAY, finish);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(finish, 25000); // Android's patience is longer, but not endless
        }
    }

    private static boolean soonDue(Context c) {
        long now = Box.now();
        JSONArray all = reminders(c);
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i).optLong("at") >= now && all.optJSONObject(i).optLong("at") <= now + EARLY * 2) return true;
        return false;
    }

    private static JSONArray reminders(Context c) {
        JSONArray a = Box.day(c).optJSONArray("reminders");
        return a == null || Box.set(c, "w_on") == 0 ? new JSONArray() : a;
    }

    /** Shows what came due since the last look. */
    static synchronized void due(Context c) {
        SharedPreferences sp = Box.sp(c);
        long now = Box.now(), from = Math.max(sp.getLong("shown", now), now - LATE);
        JSONArray all = reminders(c), later = Queue.list(sp.getString("later", null)), left = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject r = all.optJSONObject(i);
            if (r.optLong("at") > from && r.optLong("at") <= now) Notes.reminder(c, r);
        }
        for (int i = 0; i < later.length(); i++) {
            JSONObject r = later.optJSONObject(i);
            if (r.optLong("at") > now) left.put(r);
            else if (r.optLong("at") > now - LATE) Notes.reminder(c, r);
        }
        sp.edit().putLong("shown", now).putString("later", left.toString()).commit();
    }

    /** The next exact moment something is to do, 0 for none. */
    static long next(Context c) {
        long now = Box.now(), best = Long.MAX_VALUE, met = Box.sp(c).getLong("met", 0);
        JSONArray all = reminders(c), later = Queue.list(Box.sp(c).getString("later", null));
        for (int i = 0; i < all.length(); i++) {
            long at = all.optJSONObject(i).optLong("at");
            if (at <= now) continue;
            best = Math.min(best, at - EARLY > now && met < at - EARLY ? at - EARLY : at);
        }
        for (int i = 0; i < later.length(); i++) if (later.optJSONObject(i).optLong("at") > now) best = Math.min(best, later.optJSONObject(i).optLong("at"));
        if (Box.queue(c).length() > 0) best = Math.min(best, Queue.retry(Box.sp(c).getInt("failed", 0), now));
        else {
            JSONObject w = Box.waiting(c);
            for (Iterator<String> k = w.keys(); k.hasNext(); ) {
                long at = Queue.ask(w.optLong(k.next()), now);
                if (at > 0) best = Math.min(best, at);
            }
        }
        return best == Long.MAX_VALUE ? 0 : best;
    }

    static void plan(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent wake = intent(c, new Intent(c, Alarms.class).setAction(WAKE), 1), look = intent(c, new Intent(c, Alarms.class).setAction(LOOK), 2);
        long next = next(c);
        if (next == 0) am.cancel(wake);
        else if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next * 1000, wake);
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next * 1000, wake);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + Box.set(c, "w_sync") * 60000L, look);
    }

    static PendingIntent intent(Context c, Intent i, int code) {
        return PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
