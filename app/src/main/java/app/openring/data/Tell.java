package app.openring.data;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import app.openring.core.analysis.TellLog;

/**
 * Notes about anything. They go to the sync folder as open-ring-tell.csv; Healthbase on the Mac sorts them into the food,
 * caffeine, weight and workout logs and answers in healthbase-told.txt. The app itself never contacts anything.
 */
public final class Tell {
    private Tell() {}

    public static final String CSV = "open-ring-tell.csv", FROM_MAC = "healthbase-told.txt", FEED = "healthbase-feedback.txt";
    private static final String KEY = "log", MAC_KEY = "mac", FEED_KEY = "feed", DROP_KEY = "dropped";

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openring_tell", Context.MODE_PRIVATE);
    }

    /** Takes over Healthbase's answer. Reads the sync folder, so call it from a worker thread. */
    public static void take(Context c) {
        if (Prefs.of(c).demo()) return;
        String mac = AutoExport.read(c, FROM_MAC);
        if (mac != null && mac.startsWith(TellLog.HEAD)) sp(c).edit().putString(MAC_KEY, mac).apply();
        forget(c, mac);
        String feed = AutoExport.read(c, FEED);
        if (feed != null && feed.startsWith(TellLog.FEED_HEAD)) sp(c).edit().putString(FEED_KEY, feed).apply();
    }

    private static synchronized void forget(Context c, String mac) {
        String own = sp(c).getString(KEY, ""), left = TellLog.forget(own, mac);
        if (!left.equals(own)) sp(c).edit().putString(KEY, left).apply();
    }

    private static java.util.Set<String> dropped(Context c) {
        return new java.util.HashSet<String>(sp(c).getStringSet(DROP_KEY, new java.util.HashSet<String>()));
    }

    /** Deletes feedback here and, with the next sync, on the Mac. What else the note logged stays. */
    public static synchronized void drop(Context c, TellLog.Feedback f) {
        if (f.state.equals("wait")) {
            takeBack(c, f.id);
            return;
        }
        java.util.Set<String> all = dropped(c);
        all.add(f.id + "," + f.at);
        sp(c).edit().putStringSet(DROP_KEY, all).commit();
    }

    public static synchronized void add(Context c, String said) {
        addAt(c, System.currentTimeMillis(), said);
    }

    /** Adds a note said at this time and returns its id, or null when there was nothing in it. */
    public static synchronized String addAt(Context c, long millis, String said) {
        if (TellLog.clean(said).isEmpty()) return null;
        String own = TellLog.add(sp(c).getString(KEY, ""), millis, said);
        sp(c).edit().putString(KEY, own).commit();
        String line = own.substring(own.lastIndexOf('\n') + 1);
        return line.substring(0, line.indexOf('|'));
    }

    /** Healthbase deletes everything it logged from this note. */
    public static synchronized void takeBack(Context c, String id) {
        sp(c).edit().putString(KEY, TellLog.takeBack(sp(c).getString(KEY, ""), id)).apply();
    }

    /** Newest first. */
    public static List<TellLog.Note> notes(Context c) {
        if (Prefs.of(c).demo()) {
            long now = System.currentTimeMillis();
            String own = TellLog.add("", now - 3600000, "Coffee and two eggs at 8, weighed 74 kilos, 3 sets of 8 dips");
            String both = TellLog.add(own, now - 1800000, "Make the sleep page shorter, I only want to see last night and when to go to bed");
            return TellLog.notes(both, TellLog.HEAD + "\n" + both.substring(both.lastIndexOf('\n') + 1).split("\\|")[0] + "|done|Feedback on the app: Make the sleep page shorter|\n" + own.substring(0, own.indexOf('|')) + "|done|Coffee and two eggs, 8:00 AM; Weight 74 kg, 8:00 AM; Dip: 8, 8, 8|");
        }
        return TellLog.notes(sp(c).getString(KEY, ""), sp(c).getString(MAC_KEY, null));
    }

    /** The rows of the Feedback page, newest first. */
    public static List<TellLog.Feedback> feedback(Context c) {
        if (Prefs.of(c).demo()) {
            long now = System.currentTimeMillis() / 1000;
            return TellLog.feedback(TellLog.FEED_HEAD + "\nt1|" + (now - 1800) + "|phone|open|Received|Make the sleep page shorter|Make the sleep page shorter, I only want to see last night and when to go to bed"
                    + "\nn2|" + (now - 90000) + "|mac|done|Done, in version 1.72|Add a photo to a food note|I want to add a photo when I write down what I ate", new java.util.ArrayList<TellLog.Note>());
        }
        return TellLog.feedback(sp(c).getString(FEED_KEY, null), notes(c), dropped(c));
    }

    static void csv(Context c, OutputStream os) throws IOException {
        os.write((TellLog.toCsv(sp(c).getString(KEY, "")) + TellLog.dropsCsv(dropped(c))).getBytes(StandardCharsets.UTF_8));
    }
}
