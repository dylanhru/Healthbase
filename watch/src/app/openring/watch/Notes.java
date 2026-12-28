package app.openring.watch;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.time.LocalTime;
import org.json.JSONObject;

/** The notifications, and how the watch feels on the wrist. */
final class Notes {
    private Notes() {}

    private static final long[][] FEEL = {null, {0, 60, 90, 60}, {0, 180, 110, 180, 110, 260}};
    private static final String[] NAMES = {"Without vibration", "Gentle", "Strong"};

    private static int buzz(Context c) {
        LocalTime t = LocalTime.now();
        return Queue.quiet(Box.set(c, "w_quiet_from"), Box.set(c, "w_quiet_to"), t.getHour() * 60 + t.getMinute()) ? 0 : Box.set(c, "w_buzz");
    }

    /** One channel for each strength, because a channel cannot change how it feels. */
    static String channel(Context c, int buzz) {
        NotificationChannel ch = new NotificationChannel("notes" + buzz, NAMES[buzz], buzz == 0 ? NotificationManager.IMPORTANCE_LOW : NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null);
        ch.enableVibration(buzz > 0);
        if (buzz > 0) ch.setVibrationPattern(FEEL[buzz]);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        return ch.getId();
    }

    private static Notification.Builder base(Context c, String title, String text, int icon, String page) {
        return new Notification.Builder(c, channel(c, buzz(c))).setSmallIcon(icon).setColor(Look.MINT).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open(c, page)).setLocalOnly(true);
    }

    static PendingIntent open(Context c, String page) {
        Intent i = page.equals("talk") || page.equals("talkfood") ? new Intent(c, Talk.class).putExtra("kind", page.equals("talk") ? "tell" : "food") : new Intent(c, Main.class).putExtra("page", page);
        return PendingIntent.getActivity(c, page.hashCode(), i.setAction(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Action act(Context c, String label, int icon, PendingIntent p) {
        return new Notification.Action.Builder(Icon.createWithResource(c, icon), label, p).build();
    }

    private static PendingIntent alarm(Context c, String action, String tag, Object... extra) {
        Intent i = new Intent(c, Alarms.class).setAction(action).putExtra("tag", tag);
        for (int k = 0; k < extra.length; k += 2) {
            if (extra[k + 1] instanceof Integer) i.putExtra((String) extra[k], (int) (Integer) extra[k + 1]);
            else i.putExtra((String) extra[k], String.valueOf(extra[k + 1]));
        }
        return Alarms.intent(c, i, (action + tag + java.util.Arrays.toString(extra)).hashCode());
    }

    static void reminder(Context c, JSONObject r) {
        String about = r.optString("about");
        int icon = icon(about);
        String page = about.equals("food") || about.equals("fibre") ? "food" : about.equals("steps") ? "day" : about;
        Notification.Builder b = base(c, r.optString("title"), r.optString("text"), icon, page);
        if (page.equals("food")) b.addAction(act(c, "Say it", R.drawable.ic_mic, open(c, "talkfood")));
        else if (about.equals("coffee")) b.addAction(act(c, "That was the last", icon, alarm(c, Alarms.MARK, about, "what", "coffee")));
        else if (about.equals("train")) b.addAction(act(c, "Start", icon, open(c, page))).addAction(act(c, "Rest day", R.drawable.ic_stress, alarm(c, Alarms.MARK, about, "what", "rest")));
        else if (!about.equals("steps")) b.addAction(act(c, "Log it", icon, open(c, page)));
        b.addAction(act(c, "Later", R.drawable.ic_sync, alarm(c, Alarms.LATER, about, "reminder", r)));
        show(c, about, b);
    }

    static int icon(String about) {
        switch (about) {
            case "food": case "fibre": return R.drawable.ic_food;
            case "coffee": return R.drawable.ic_caffeine;
            case "train": return R.drawable.ic_train;
            case "weight": return R.drawable.ic_weight;
            case "pressure": return R.drawable.ic_pressure;
            case "stress": return R.drawable.ic_stress;
            default: return R.drawable.ic_activity;
        }
    }

    /** The Mac sorted something that was said here. */
    static void sorted(Context c, JSONObject n) {
        if (Box.set(c, "w_on") == 0) return;
        String[] says = Queue.answer(n, Box.set(c, "w_sorted"));
        if (says == null) return;
        String tag = n.optString("by");
        Notification.Builder b = base(c, says[0], says[1], R.drawable.ic_notes, "notes");
        if (!n.optString("did").isEmpty()) b.addAction(act(c, "Take back", R.drawable.ic_edit, alarm(c, Alarms.BACK, tag, "id", tag)));
        if (!n.optString("missed").isEmpty()) b.addAction(act(c, "Say it again", R.drawable.ic_mic, open(c, "talk")));
        show(c, tag, b);
    }

    static void problem(Context c, String why) {
        show(c, "problem", base(c, "One entry was not logged", why, R.drawable.ic_notes, "home"));
    }

    private static void show(Context c, String tag, Notification.Builder b) {
        c.getSystemService(NotificationManager.class).notify(tag, 1, b.build());
    }

    static void away(Context c, String tag) {
        c.getSystemService(NotificationManager.class).cancel(tag, 1);
    }

    /** A short tap under the finger, or the longer pattern at the end of a rest. */
    static void feel(Context c, boolean end) {
        int k = Box.set(c, "w_buzz");
        Vibrator v = c.getSystemService(Vibrator.class);
        if (k == 0 || v == null) return;
        VibrationEffect e = end ? VibrationEffect.createWaveform(FEEL[k], -1) : VibrationEffect.createOneShot(k == 1 ? 25 : 50, VibrationEffect.DEFAULT_AMPLITUDE);
        v.vibrate(e, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build());
    }
}
