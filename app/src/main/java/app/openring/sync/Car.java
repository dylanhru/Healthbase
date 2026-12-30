package app.openring.sync;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import app.openring.R;
import java.time.ZonedDateTime;

import org.json.JSONArray;
import org.json.JSONObject;

import app.openring.core.CarAsk;
import app.openring.core.CarNote;
import app.openring.core.CarQuick;
import app.openring.data.CarLog;
import app.openring.data.Prefs;
import app.openring.ui.MainActivity;
import app.openring.ui.WatchDay;

/**
 * Tell Healthbase in the car. Android Auto shows messages and lets you answer them by voice, so Healthbase can post a message, and what you answer is saved as a note, or answered when it is a question about your numbers. Android Auto does the listening;
 * this app still has no internet access.
 */
public final class Car extends BroadcastReceiver {
    public static final String CHANNEL = "car";
    private static final String REPLY = "app.openring.car.REPLY", READ = "app.openring.car.READ", TICK = "app.openring.car.TICK", SAID = "said";
    private static final String NEXT_AT = "next_at", NEXT_ABOUT = "next_about";
    /** A reminder is checked this many seconds before its time, and dropped when the alarm came this much too late. */
    private static final long EARLY = 120, LATE = 600;
    /** The hours in which a drive counts as the morning drive. */
    private static final int[] MORNING = {4, 11};
    /** How Android Auto tells other apps that a car is connected. */
    private static final String CHANGED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED", STATE = "CarConnectionState";
    private static final Uri HOST = Uri.parse("content://androidx.car.app.connection");
    private static final int ID = 10, LOOKS = 5;
    private static final long HOURS = 8 * 3600000L;
    private static boolean watching;
    private static volatile boolean shown, inCar;

    /** From Android 9, which has messages that can be answered. */
    public static boolean possible() {
        return Build.VERSION.SDK_INT >= 28;
    }

    private static boolean on(Context c) {
        return possible() && Prefs.of(c).car() && !Prefs.of(c).demo();
    }

    /** Listens for the car while the app or its watch service runs. Asking twice does nothing. */
    public static synchronized void watch(Context context) {
        final Context c = context.getApplicationContext();
        if (!possible() || watching) return;
        watching = true;
        IntentFilter f = new IntentFilter(CHANGED);
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(new Car(), f, Context.RECEIVER_EXPORTED); // it comes from Android Auto
        else c.registerReceiver(new Car(), f);
        later(c, 1, null);
    }

    @Override
    public void onReceive(Context context, Intent i) {
        final Context c = context.getApplicationContext();
        String a = i.getAction();
        if (REPLY.equals(a)) {
            Bundle b = RemoteInput.getResultsFromIntent(i);
            CharSequence heard = b == null ? null : b.getCharSequence(SAID);
            final String said = heard == null ? "" : heard.toString().trim();
            if (!possible()) return;
            final PendingResult r = goAsync(); // the logs and the numbers are read from storage
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String answer;
                    try {
                        answer = reply(c, said);
                    } catch (RuntimeException e) {
                        answer = "That did not work just now. Nothing was saved.";
                    }
                    try {
                        show(c, said, answer);
                    } finally {
                        r.finish();
                    }
                }
            }, "car").start();
        } else if (TICK.equals(a)) {
            final PendingResult r = goAsync();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        remind(c);
                    } catch (RuntimeException e) {
                        // the next drive plans them again
                    } finally {
                        r.finish();
                    }
                }
            }, "car").start();
        } else if (READ.equals(a)) {
            // it stays, so that another note can be said later in the drive
        } else if (CHANGED.equals(a)) later(c, 1, null);
    }

    /** The answer to a question, from the same numbers the watch shows. Reads the database, so call it from a worker thread. */
    static String answer(Context c, String topic, boolean week) {
        if (CarAsk.UNKNOWN.equals(topic)) return CarAsk.HELP;
        JSONObject day = WatchDay.json(c).optJSONObject("day");
        if (day == null) return CarAsk.number(topic, null, null);
        if (CarAsk.SCORE.equals(topic)) return CarAsk.score(day.optInt("score", -1));
        if (CarAsk.GOAL.equals(topic)) {
            JSONObject first = day.optJSONArray("stars") == null ? null : day.optJSONArray("stars").optJSONObject(0);
            return first == null ? CarAsk.goal(null, null) : CarAsk.goal(first.optString("goal"), first.optString("why"));
        }
        if (CarAsk.WORKOUT.equals(topic)) {
            JSONObject t = day.optJSONObject("train");
            return t == null ? "There is no workout planned yet." : CarAsk.goal(t.optString("goal"), t.optString("why"));
        }
        JSONArray tiles = day.optJSONArray("tiles");
        for (int k = 0; tiles != null && k < tiles.length(); k++) {
            JSONObject t = tiles.optJSONObject(k);
            if (!topic.equals(t.optString("name"))) continue;
            if (!week) return CarAsk.number(topic, t.optString("value"), t.optString("sub"));
            JSONArray w = t.optJSONArray("week");
            double[] days = w != null ? new double[w.length()] : CarAsk.byDay(topic) ? new double[0] : null; // no array means that no day of the week has a number
            for (int d = 0; w != null && d < w.length(); d++) days[d] = w.isNull(d) ? Double.NaN : w.optDouble(d, Double.NaN);
            return CarAsk.week(topic, days);
        }
        return week ? CarAsk.week(topic, CarAsk.byDay(topic) ? new double[0] : null) : CarAsk.number(topic, null, null);
    }

    /**
     * What a sentence from the car leads to. Taking back comes first, then a question, then what the phone can log at once;
     * everything else is a note for the Mac. Reads storage, so call it from a worker thread.
     */
    static String reply(Context c, String said) {
        if (!on(c)) return CarNote.answer("");
        CarQuick.Log quick = CarQuick.read(said);
        if (quick != null && quick.kind.equals(CarQuick.BACK)) return CarLog.quick(c, quick);
        String topic = CarAsk.topic(said);
        if (topic != null) return answer(c, topic, CarAsk.week(said));
        if (quick != null) return CarLog.quick(c, quick);
        return CarNote.answer(CarLog.note(c, said) ? said : "");
    }

    /** The morning briefing, once a day and only when it is switched on. Null at every other start of a drive, so that nothing comes up. */
    private static String first(Context c) {
        Prefs p = Prefs.of(c);
        ZonedDateTime now = ZonedDateTime.now();
        int day = (int) now.toLocalDate().toEpochDay();
        if (!p.carBrief() || now.getHour() < MORNING[0] || now.getHour() >= MORNING[1] || p.carBriefDay() == day) return null;
        try {
            JSONObject d = WatchDay.json(c).optJSONObject("day");
            JSONObject sleep = null, star = d.optJSONArray("stars") == null ? null : d.optJSONArray("stars").optJSONObject(0), train = d.optJSONObject("train");
            JSONArray tiles = d.optJSONArray("tiles");
            for (int k = 0; tiles != null && k < tiles.length(); k++) if (CarAsk.SLEEP.equals(tiles.optJSONObject(k).optString("name"))) sleep = tiles.optJSONObject(k);
            String brief = CarAsk.brief(sleep == null ? null : sleep.optString("value"), sleep == null ? null : sleep.optString("sub"), star == null ? null : star.optString("goal"), train == null ? null : train.optString("goal"));
            if (brief == null) return null;
            p.setCarBriefDay(day);
            return brief + " " + CarNote.ASK;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Sets the alarm for the next reminder of this drive, a little early, so that it can be checked against what is logged by
     * then. The reminders and their times are the watch's, with its quiet hours. Reads the database.
     */
    private static void plan(Context c, long after) {
        JSONObject next = null;
        if (Prefs.of(c).carReminders()) {
            JSONObject d = WatchDay.json(c).optJSONObject("day");
            JSONArray all = d == null ? null : d.optJSONArray("reminders");
            for (int k = 0; all != null && k < all.length(); k++) {
                JSONObject x = all.optJSONObject(k);
                if (x.optLong("at") > after && (next == null || x.optLong("at") < next.optLong("at"))) next = x;
            }
        }
        sp(c).edit().putLong(NEXT_AT, next == null ? 0 : next.optLong("at")).putString(NEXT_ABOUT, next == null ? "" : next.optString("about")).apply();
        alarm(c, next == null ? 0 : Math.max(System.currentTimeMillis() + 1000, (next.optLong("at") - EARLY) * 1000));
    }

    /** The alarm rang: shows the reminder if the car is still there and it still holds, and plans the one after it. */
    static void remind(Context c) {
        long at = sp(c).getLong(NEXT_AT, 0), now = System.currentTimeMillis() / 1000;
        String about = sp(c).getString(NEXT_ABOUT, "");
        if (at == 0 || !on(c) || !Prefs.of(c).carReminders() || !CarNote.driving(state(c))) {
            alarm(c, 0);
            return;
        }
        JSONObject d = WatchDay.json(c).optJSONObject("day");
        JSONArray all = d == null ? null : d.optJSONArray("reminders");
        for (int k = 0; all != null && k < all.length(); k++) {
            JSONObject x = all.optJSONObject(k);
            // still on the list means that it was not logged in the meantime; one that is long past is not brought up late
            if (x.optString("about").equals(about) && x.optLong("at") == at && now <= at + LATE) show(c, null, CarNote.reminder(x.optString("title"), x.optString("text")));
        }
        plan(c, Math.max(at, now));
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("openring_car_plan", Context.MODE_PRIVATE);
    }

    private static void alarm(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        for (int k = 0; k < 2; k++) { // two loose ones, as for the bedtime reminder: one is on time while the phone is used, one also comes while it lies still
            PendingIntent pi = PendingIntent.getBroadcast(c, ID * 10 + 2 + k, new Intent(c, Car.class).setAction(TICK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            if (at == 0) am.cancel(pi);
            else if (k == 0) am.setWindow(AlarmManager.RTC_WAKEUP, at, 60000, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** A Bluetooth device connected that is not a ring or a watch: it may be the car. */
    static void near(Context c, BluetoothDevice d, PendingResult r) {
        int type = BluetoothDevice.DEVICE_TYPE_UNKNOWN;
        try {
            if (d != null) type = d.getType();
        } catch (SecurityException e) {
            // Nearby devices is not allowed, the car is still looked for
        }
        if (type != BluetoothDevice.DEVICE_TYPE_LE && on(c) && !inCar) later(c.getApplicationContext(), LOOKS, r);
        else if (r != null) r.finish();
    }

    /** Android Auto starts some seconds after the car's Bluetooth, so it is asked a few times. {@code r}: Android keeps the app alive until it is finished. */
    private static void later(final Context c, final int looks, final PendingResult r) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    for (int k = 0; k < looks; k++) {
                        if (look(c) || k == looks - 1) return;
                        Thread.sleep(4000);
                    }
                } catch (InterruptedException | RuntimeException e) {
                    // the next connection looks again
                } finally {
                    if (r != null) r.finish();
                }
            }
        }, "car").start();
    }

    /**
     * Notes that a drive began or ended. Nothing is shown just for getting into the car: only the morning briefing when it is
     * switched on, and later the reminders. True when a car is there.
     */
    static boolean look(Context c) {
        boolean car = on(c) && CarNote.driving(state(c));
        if (car && !inCar) {
            inCar = true;
            String brief = first(c);
            if (brief != null) show(c, null, brief);
            try {
                plan(c, System.currentTimeMillis() / 1000);
            } catch (RuntimeException e) {
                // no reminders on this drive
            }
        } else if (!car) {
            inCar = false;
            hide(c);
        }
        return car;
    }

    /** What Android Auto says about the car, or 0 when it is not installed or does not answer. */
    static int state(Context c) {
        try (Cursor k = c.getContentResolver().query(HOST, new String[] {STATE}, null, null, null)) {
            if (k == null || !k.moveToFirst()) return CarNote.NONE;
            int col = k.getColumnIndex(STATE);
            return col < 0 ? CarNote.NONE : k.getInt(col);
        } catch (RuntimeException e) {
            return CarNote.NONE;
        }
    }

    public static void hide(Context c) {
        shown = false;
        alarm(c, 0);
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(ID);
    }

    /** The message, with what was said before it when there is something. Also from Settings, to try it on the phone. */
    public static void show(Context c, String said, String answer) {
        if (!possible()) return;
        NotificationManager nm = channel(c);
        long now = System.currentTimeMillis();
        Person me = new Person.Builder().setName("You").setKey("me").build();
        Person app = new Person.Builder().setName("Healthbase").setKey("healthbase").setBot(true).setIcon(Icon.createWithResource(c, R.mipmap.ic_launcher)).build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(me).setConversationTitle("Tell Healthbase").setGroupConversation(false);
        if (said != null && !said.isEmpty()) style.addMessage(said, now - 1, me);
        style.addMessage(answer, now, app);
        Bundle quiet = new Bundle();
        quiet.putBoolean("android.support.action.showsUserInterface", false); // how Android Auto is told that no screen opens
        PendingIntent reply = PendingIntent.getBroadcast(c, ID * 10, new Intent(c, Car.class).setAction(REPLY), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        PendingIntent read = PendingIntent.getBroadcast(c, ID * 10 + 1, new Intent(c, Car.class).setAction(READ), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Action answerIt = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_mic), "Tell Healthbase", reply)
                .addRemoteInput(new RemoteInput.Builder(SAID).setLabel("Say a note or ask about your day").build())
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAllowGeneratedReplies(false).addExtras(quiet).build();
        Notification.Action heard = new Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_stat_ring), "Not now", read)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).addExtras(quiet).build();
        nm.notify(ID, new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_ring)
                .setLargeIcon(Icon.createWithResource(c, R.mipmap.ic_launcher))
                .setStyle(style)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setContentIntent(PendingIntent.getActivity(c, ID, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(answerIt)
                .addAction(heard)
                .setTimeoutAfter(HOURS)
                .build());
        shown = true;
    }

    private static NotificationManager channel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "In the car", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("One message while your phone is on the car's screen. Answer it by voice to save a note.");
            nm.createNotificationChannel(ch);
        }
        return nm;
    }

    /** Whether Android lets the message through. */
    public static boolean allowed(Context c) {
        NotificationManager nm = channel(c);
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
}
