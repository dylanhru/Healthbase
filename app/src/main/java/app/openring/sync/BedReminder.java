package app.openring.sync;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import app.openring.R;
import app.openring.core.analysis.Bedtime;
import app.openring.data.Facts;
import app.openring.data.Prefs;
import app.openring.ui.DayData;
import app.openring.ui.MainActivity;

/**
 * One notification a night, some minutes before the bedtime goal. The goal moves with your nights and your
 * calendar, so it is worked out again in the afternoon and when the reminder is due.
 */
public final class BedReminder extends BroadcastReceiver {
    public static final String CHANNEL = "bedtime";
    private static final int ID = 8, MINUTE = 60000;
    /** Looked at again at 5 pm, and shown at the latest half an hour after the goal. */
    private static final int LOOK = -420, LATE = 30;

    @Override
    public void onReceive(final Context c, Intent i) {
        // the alarm, or Android after a restart, an update or a change of the clock, which clear or shift alarms
        final Context all = c.getApplicationContext();
        final PendingResult r = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    refresh(all);
                } catch (RuntimeException e) {
                    app.openring.ble.RingManager.get(all).log("bedtime reminder: " + e.getMessage());
                } finally {
                    r.finish();
                }
            }
        }, "bedtime").start();
    }

    /** Works out tonight's goal and plans the reminder. Reads the database, so call it from a worker thread. */
    public static void refresh(Context c) {
        if (off(c)) plan(c, null);
        else plan(c, DayData.load(c, LocalDate.now()).facts);
    }

    private static boolean off(Context c) {
        return Prefs.of(c).demo() || Prefs.of(c).bedLead() == 0;
    }

    /** Shows the reminder when it is due, and sets the alarm for the next look. */
    public static synchronized void plan(Context c, Facts f) {
        if (off(c)) {
            alarm(c, 0);
            return;
        }
        if (f == null) return;
        ZonedDateTime now = ZonedDateTime.now();
        LocalDate morning = now.minusHours(4).toLocalDate().plusDays(1); // before 4 am the coming morning is today's
        int[] times = f.sleep == null ? null : f.sleep.times;
        int goal = Bedtime.goal(times);
        long t = now.toInstant().toEpochMilli(), due = at(morning, goal - Prefs.of(c).bedLead()), look = at(morning, LOOK), next = at(morning.plusDays(1), LOOK);
        if (!morning.toString().equals(Prefs.of(c).bedShown())) {
            if (t < due - MINUTE) next = t < look ? Math.min(look, due) : due;
            else if (t <= at(morning, goal + LATE)) {
                show(c, f, at(morning, goal + 120) - t);
                Prefs.of(c).setBedShown(morning.toString());
            }
        }
        alarm(c, next);
    }

    /** A time in minutes from the midnight before this morning, as the clock on the wall shows it. */
    private static long at(LocalDate morning, int minutes) {
        return morning.atStartOfDay().plusMinutes(minutes).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** Android asks for a permission of its own for alarms to the second. Two loose ones do: one is on time while the phone is used, the other also comes while it lies still. */
    private static void alarm(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        for (int k = 0; k < 2; k++) {
            PendingIntent pi = PendingIntent.getBroadcast(c, k, new Intent(c, BedReminder.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (at == 0) am.cancel(pi);
            else if (k == 0) am.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * MINUTE, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** The reminder for tonight. {@code forMs}: after this long it goes away by itself. */
    public static void show(Context c, Facts f, long forMs) {
        Prefs p = Prefs.of(c);
        boolean known = p.battery() >= 0 && System.currentTimeMillis() / 1000 - p.batteryAt() < 24 * 3600 && !p.demo();
        int[] times = f.sleep == null ? null : f.sleep.times;
        String text = Bedtime.text(times, f.ringAge, known ? p.battery() : -1);
        Intent open = new Intent(c, MainActivity.class).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        NotificationManager nm = channel(c);
        nm.notify(ID, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_ring)
                .setContentTitle(Bedtime.title(times))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(c, ID, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setTimeoutAfter(Math.max(MINUTE, forMs))
                .build());
    }

    private static NotificationManager channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Bedtime reminder", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Once a night, before your bedtime goal");
            nm.createNotificationChannel(ch);
        }
        return nm;
    }

    /** Whether Android lets the reminder through. */
    public static boolean allowed(Context c) {
        NotificationManager nm = channel(c);
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
}
