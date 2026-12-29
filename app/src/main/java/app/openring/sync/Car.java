package app.openring.sync;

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
import android.database.Cursor;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import app.openring.R;
import org.json.JSONArray;
import org.json.JSONObject;

import app.openring.core.CarAsk;
import app.openring.core.CarNote;
import app.openring.data.AutoExport;
import app.openring.data.Prefs;
import app.openring.data.Tell;
import app.openring.ui.MainActivity;
import app.openring.ui.WatchDay;

/**
 * Tell Healthbase in the car. Android Auto shows messages and lets you answer them by voice, so while the phone is on the
 * car's screen Healthbase posts one message, and what you answer is saved as a note, or answered when it is a question about your numbers. Android Auto does the listening;
 * this app still has no internet access.
 */
public final class Car extends BroadcastReceiver {
    public static final String CHANNEL = "car";
    private static final String REPLY = "app.openring.car.REPLY", READ = "app.openring.car.READ", SAID = "said";
    /** How Android Auto tells other apps that a car is connected. */
    private static final String CHANGED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED", STATE = "CarConnectionState";
    private static final Uri HOST = Uri.parse("content://androidx.car.app.connection");
    private static final int ID = 10, LOOKS = 5;
    private static final long HOURS = 8 * 3600000L;
    private static boolean watching;
    private static volatile boolean shown;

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
            final String topic = CarAsk.topic(said);
            if (!possible()) return;
            if (topic == null || !on(c)) { // a note
                boolean saved = on(c) && Tell.addAt(c, System.currentTimeMillis(), said) != null;
                if (saved) AutoExport.logsSoon(c);
                show(c, saved ? said : "", CarNote.answer(saved ? said : ""));
                return;
            }
            final PendingResult r = goAsync(); // the numbers come from the database
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String answer;
                    try {
                        answer = answer(c, topic);
                    } catch (RuntimeException e) {
                        answer = "Your numbers could not be read just now. Nothing was saved.";
                    }
                    try {
                        show(c, said, answer);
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
    static String answer(Context c, String topic) {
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
            if (topic.equals(t.optString("name"))) return CarAsk.number(topic, t.optString("value"), t.optString("sub"));
        }
        return CarAsk.number(topic, null, null);
    }

    /** A Bluetooth device connected that is not a ring or a watch: it may be the car. */
    static void near(Context c, BluetoothDevice d, PendingResult r) {
        int type = BluetoothDevice.DEVICE_TYPE_UNKNOWN;
        try {
            if (d != null) type = d.getType();
        } catch (SecurityException e) {
            // Nearby devices is not allowed, the car is still looked for
        }
        if (type != BluetoothDevice.DEVICE_TYPE_LE && on(c) && !shown) later(c.getApplicationContext(), LOOKS, r);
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

    /** Shows or removes the message to fit the car. True when a car is there. */
    static boolean look(Context c) {
        boolean car = on(c) && CarNote.driving(state(c));
        if (car && !shown) show(c, null, CarNote.ASK);
        else if (!car) hide(c);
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
