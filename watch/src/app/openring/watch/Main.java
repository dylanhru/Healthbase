package app.openring.watch;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

import app.openring.core.WatchSettings;
import app.openring.core.WatchUpdate;

/** All pages. Each one opens as its own screen, so a swipe to the right goes back. */
public final class Main extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private String page;
    private JSONObject day;
    private LinearLayout p;
    private long holdFrom;
    private boolean checking;
    private Look.Dial dial, load;
    private TextView clock;
    private final Runnable redraw = this::again, each = this::second, poll = this::poll;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        page = getIntent().getStringExtra("page");
        if (page == null) page = "home";
        draw();
        if (b == null && page.equals("home")) {
            permissions();
            if (Box.set(this, "w_listen") == 1 && Link.allowed(this)) talk("tell");
        }
    }

    private void permissions() {
        List<String> ask = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) ask.add(Manifest.permission.BLUETOOTH_CONNECT);
        if (Build.VERSION.SDK_INT >= 33) ask.add(Manifest.permission.POST_NOTIFICATIONS);
        ask.add(Manifest.permission.BODY_SENSORS);
        ask.removeIf(s -> checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED);
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        Link.soon(this);
        draw();
    }

    @Override
    protected void onStart() {
        super.onStart();
        Box.watch(redraw, true);
        if (!page.startsWith("move") && !page.equals("weight") && !page.equals("pressure")) draw();
        if (Box.now() - Box.sp(this).getLong("met", 0) > 60 || Box.queue(this).length() > 0) Link.soon(this);
        if (page.equals("live")) Workout.start(this, 0);
        h.post(each);
        h.postDelayed(poll, 6000);
    }

    @Override
    protected void onStop() {
        super.onStop();
        Box.watch(redraw, false);
        h.removeCallbacksAndMessages(null);
        if (page.equals("live") && Workout.on && !Box.sp(this).getBoolean("training", false)) Workout.stop(this);
    }

    /** While a page is open, answers to notes are fetched quickly. */
    private void poll() {
        if (Box.waiting(this).length() > 0 && !Link.busy) Link.run(this, Link.NOTES, null);
        h.postDelayed(poll, 8000);
    }

    private void again() {
        if (page.startsWith("move") || page.equals("weight") || page.equals("pressure")) return; // a number may be half set
        ScrollView s = (ScrollView) p.getParent();
        int at = s.getScrollY();
        draw();
        ScrollView n = (ScrollView) p.getParent();
        n.post(() -> n.scrollTo(0, at));
    }

    private void open(String to) {
        startActivity(new Intent(this, Main.class).putExtra("page", to));
    }

    private void talk(String kind) {
        startActivity(new Intent(this, Talk.class).putExtra("kind", kind));
    }

    private void draw() {
        day = Box.day(this);
        p = Look.page(this);
        clock = null;
        String[] a = page.split(":");
        switch (a[0]) {
            case "notes": notes(); break;
            case "day": numbers(); break;
            case "goals": goals(); break;
            case "food": food(); break;
            case "coffee": coffee(); break;
            case "weight": weight(); break;
            case "pressure": pressure(); break;
            case "stress": stress(); break;
            case "train": train(); break;
            case "session": session(a[1]); break;
            case "move": move(a[1], a[2]); break;
            case "live": live(); break;
            case "settings": settings(); break;
            case "group": group(Integer.parseInt(a[1])); break;
            default: home();
        }
        Look.mic(this, p, page.equals("home") ? Look.dp(this, 84) : 0, () -> talk(page.equals("food") ? "food" : "tell"));
    }

    // ---- home: the microphone first ----

    private void home() {
        int wait = Box.queue(this).length();
        Look.text(p, state(wait), 12, wait > 0 && !Link.busy ? Look.COFFEE : Look.SOFT, false);
        p.setPadding(p.getPaddingLeft(), Look.dp(this, 16), p.getPaddingRight(), p.getPaddingBottom());
        Look.round(p, R.drawable.ic_mic, Look.INK, Look.MINT, 86, "Tell Healthbase", () -> talk("tell"));
        LinearLayout two = Look.pair(p);
        two.setGravity(android.view.Gravity.CENTER);
        Look.round(two, R.drawable.ic_food, Look.FOOD, Look.CARD, 54, "Log food", () -> open("food"));
        Look.round(two, R.drawable.ic_feedback, Look.BLUE, Look.CARD, 54, "Feedback on the app", () -> talk("feedback"));
        Look.row(p, R.drawable.ic_caffeine, Look.COFFEE, "Caffeine", "", () -> open("coffee"));
        JSONObject train = day.optJSONObject("train");
        Look.row(p, R.drawable.ic_notes, Look.MINT, "My notes", last(), () -> open("notes"));
        Look.row(p, R.drawable.ic_train, Look.TRAIN, "Workout", train == null ? "" : train.optString("goal"), () -> open("train"));
        Look.row(p, R.drawable.ic_activity, Look.GOOD, "Today", (day.optInt("score", -1) >= 0) ? "Score " + day.optInt("score") : "", () -> open("day"));
        Look.row(p, R.drawable.ic_star, Look.VIOLET, "Goals", "", () -> open("goals"));
        Look.row(p, R.drawable.ic_weight, Look.GOOD, "Weight", "", () -> open("weight"));
        Look.row(p, R.drawable.ic_stress, Look.BLUE, "How do you feel?", "", () -> open("stress"));
        Look.row(p, R.drawable.ic_pressure, Look.HEART, "Blood pressure", "", () -> open("pressure"));
        Look.row(p, R.drawable.ic_heart, Look.HEART, "Live heart rate", "", () -> open("live"));
        Look.row(p, R.drawable.ic_settings, Look.SOFT, "Settings", "", () -> open("settings"));
    }

    private String state(int wait) {
        if (!Link.allowed(this)) return "Allow Nearby devices in Settings";
        if (Link.busy) return wait > 0 ? "Sending\u2026" : "Updating\u2026";
        if (wait > 0) return wait + " waiting for your phone";
        if (Box.sp(this).getLong("met", 0) == 0) return "Not connected yet";
        return DateUtils.formatDateTime(this, System.currentTimeMillis(), DateUtils.FORMAT_SHOW_TIME);
    }

    private String last() {
        if (Box.waiting(this).length() > 0) return "Being sorted\u2026";
        JSONArray n = Box.notes(this);
        return n.length() == 0 ? "" : cut(n.optJSONObject(0).optString("said"), 34);
    }

    private static String cut(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n - 1).trim() + "\u2026";
    }

    // ---- notes ----

    private void notes() {
        Look.title(p, "My notes");
        Look.button(p, "Say something", Look.MINT, true, () -> talk("tell"));
        JSONArray q = Box.queue(this), all = Box.notes(this);
        for (int i = q.length() - 1; i >= 0; i--) {
            JSONObject e = q.optJSONObject(i);
            if (!e.has("said")) continue;
            Look.row(p, 0, Look.TEXT, e.optString("said"), "Waiting for your phone. Tap to take back.", () -> confirm(e.optString("said"), () -> Box.undo(this, e.optString("id"))));
        }
        for (int i = 0; i < all.length(); i++) {
            JSONObject n = all.optJSONObject(i);
            String did = n.optString("did"), missed = n.optString("missed");
            String sub = !n.optBoolean("done") ? "Being sorted\u2026" : did + (missed.isEmpty() ? "" : (did.isEmpty() ? "" : "\n") + missed);
            Look.row(p, 0, Look.TEXT, n.optString("said"), sub, () -> confirm(n.optString("said"), () -> {
                if (n.has("by")) Box.undo(this, n.optString("by"));
                else Box.add(this, Queue.of("op", "backnote", "note", n.optString("id")));
            }));
        }
        if (q.length() + all.length() == 0) Look.text(p, "What you tell Healthbase shows here, with what your Mac made of it.", 13, Look.SOFT, false);
    }

    private void confirm(String what, Runnable yes) {
        new android.app.AlertDialog.Builder(this).setTitle("Take this back?").setMessage(cut(what, 80)).setPositiveButton("Yes", (d, w) -> {
            yes.run();
            say("Taken back");
        }).setNegativeButton("No", null).show();
    }

    private void say(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    /** Kept: feels it, says so, and goes back to where it came from. */
    private void logged(String id, String what) {
        if (id == null) {
            say("Too much is waiting. Bring your phone near.");
            return;
        }
        say(what);
        finish();
    }

    // ---- today ----

    private void old() {
        if (!day.has("at")) Look.text(p, "The numbers come with the first connection to your phone.", 13, Look.SOFT, false);
        else if (!Box.fresh(day)) Look.text(p, "From " + DateTimeFormatter.ofPattern("EEEE, h:mm a", Locale.US).format(Instant.ofEpochSecond(day.optLong("at")).atZone(ZoneId.systemDefault())), 12, Look.COFFEE, false);
    }

    private void numbers() {
        Look.title(p, (day.optInt("score", -1) >= 0) ? "Today \u00b7 " + day.optInt("score") : "Today");
        old();
        JSONArray t = day.optJSONArray("tiles");
        for (int i = 0; t != null && i < t.length(); i++) {
            JSONObject x = t.optJSONObject(i);
            LinearLayout r = Look.row(p, 0, x.optInt("color"), x.optString("value"), x.optString("name") + ", " + x.optString("sub"), null);
            if (x.optJSONArray("week") != null) new Look.Bars(r, x.optJSONArray("week"), x.optInt("color"));
        }
    }

    private void goals() {
        Look.title(p, "Goals");
        old();
        JSONArray s = day.optJSONArray("stars");
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONObject x = s.optJSONObject(i);
            Look.row(p, 0, x.optString("name").isEmpty() ? Look.MINT : Look.TEXT, x.optString("goal"), x.optString("name"), () -> new android.app.AlertDialog.Builder(this).setTitle(x.optString("goal")).setMessage(x.optString("why")).setPositiveButton("OK", null).show());
        }
    }

    // ---- logging ----

    private void food() {
        Look.title(p, "Food");
        if (day.has("fibre_goal") && Box.fresh(day)) Look.text(p, day.optInt("fibre") + " of " + day.optInt("fibre_goal") + " g fibre", 12, Look.SOFT, false);
        Look.round(p, R.drawable.ic_mic, Look.INK, Look.FOOD, 72, "Say what you had", () -> talk("food"));
        Look.text(p, "Say what you had", 14, Look.TEXT, true);
        JSONArray u = day.optJSONArray("usual"), t = day.optJSONArray("food");
        if (u != null && u.length() > 0) Look.text(p, "Same again", 12, Look.SOFT, false);
        for (int i = 0; u != null && i < u.length(); i++) {
            String said = u.optString(i);
            Look.row(p, 0, Look.TEXT, said, null, () -> logged(Box.add(this, Queue.of("op", "food", "said", said)), "Logged"));
        }
        if (t != null && t.length() > 0 && Box.fresh(day)) {
            Look.text(p, "Today", 12, Look.SOFT, false);
            for (int i = 0; i < t.length(); i++) {
                JSONObject f = t.optJSONObject(i);
                Look.row(p, 0, Look.SOFT, f.optString("said"), f.has("kcal") ? f.optInt("kcal") + " kcal" + (f.has("fibre") ? ", " + f.optInt("fibre") + " g fibre" : "") : "", null);
            }
        }
    }

    private void coffee() {
        Look.title(p, "Caffeine");
        JSONArray d = day.optJSONArray("drinks");
        for (int i = 0; d != null && i < d.length(); i++) {
            JSONObject x = d.optJSONObject(i);
            Look.row(p, R.drawable.ic_caffeine, Look.COFFEE, x.optString("name"), x.optInt("mg") + " mg", () -> logged(Box.add(this, Queue.of("op", "caffeine", "mg", x.optInt("mg"), "note", x.optString("note"))), x.optString("name") + " logged"));
        }
        if (d == null) old();
        boolean done = day.optBoolean("no_coffee") && Box.fresh(day);
        Look.button(p, done ? "Open caffeine again" : "That was the last today", Look.COFFEE, false, () -> logged(Box.add(this, Queue.of("op", "mark", "what", "coffee", "on", !done)), done ? "Caffeine is open again" : "No more caffeine today"));
    }

    private void weight() {
        Look.title(p, "Weight");
        Look.Dial k = new Look.Dial(p, day.optDouble("kg", 75), .1, 25, 300, "kg");
        Look.button(p, "Log it", Look.GOOD, true, () -> logged(Box.add(this, Queue.of("op", "weight", "kg", Math.round(k.value * 10) / 10.0)), "Weight logged"));
        k.requestFocus();
    }

    private void pressure() {
        String[] last = day.optString("bp", "120/80").split("/");
        Look.title(p, "Blood pressure");
        Look.Dial up = new Look.Dial(p, Integer.parseInt(last[0]), 1, 60, 260, "upper"), low = new Look.Dial(p, Integer.parseInt(last[1]), 1, 30, 160, "lower"), pulse = new Look.Dial(p, 60, 1, 30, 220, "pulse");
        Look.button(p, "Log it", Look.HEART, true, () -> {
            if (up.value <= low.value) {
                say("The upper number has to be higher");
                return;
            }
            logged(Box.add(this, Queue.of("op", "pressure", "upper", (int) up.value, "lower", (int) low.value, "pulse", (int) pulse.value)), "Blood pressure logged");
        });
        up.requestFocus();
    }

    private void stress() {
        Look.title(p, "How do you feel?");
        JSONArray l = day.optJSONArray("levels");
        int[] color = {Look.GOOD, Look.MINT, Look.BLUE, Look.COFFEE, Look.WARN};
        for (int i = 0; i < 5; i++) {
            int level = i + 1;
            Look.row(p, 0, color[i], l == null ? "Level " + level : l.optString(i), null, () -> logged(Box.add(this, Queue.of("op", "stress", "level", level)), "Logged"));
        }
    }

    // ---- workout ----

    private JSONObject one(String id) {
        JSONObject t = day.optJSONObject("train");
        JSONArray all = t == null ? null : t.optJSONArray("sessions");
        for (int i = 0; all != null && i < all.length(); i++) if (all.optJSONObject(i).optString("id").equals(id)) return all.optJSONObject(i);
        return null;
    }

    private JSONObject exercise(String id) {
        return day.optJSONObject("train").optJSONObject("moves").optJSONObject(id);
    }

    private void train() {
        JSONObject t = day.optJSONObject("train");
        Look.title(p, "Workout");
        old();
        if (t == null) return;
        Look.text(p, t.optString("goal"), 14, Look.TRAIN, true);
        Look.text(p, t.optString("why"), 12, Look.SOFT, false);
        String now = t.optString("session");
        JSONObject first = one(now);
        if (first != null) Look.button(p, first.optString("name"), Look.TRAIN, true, () -> open("session:" + now));
        JSONArray all = t.optJSONArray("sessions");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (!s.optString("id").equals(now)) Look.row(p, 0, Look.TEXT, s.optString("name"), progress(s), () -> open("session:" + s.optString("id")));
        }
        boolean rest = day.optBoolean("rest_day") && Box.fresh(day);
        Look.button(p, rest ? "Not a rest day" : "Make today a rest day", Look.SOFT, false, () -> logged(Box.add(this, Queue.of("op", "mark", "what", "rest", "on", !rest)), rest ? "Training is back on" : "Rest day"));
        if (Workout.on) Look.button(p, "End workout", Look.WARN, false, this::end);
    }

    private String progress(JSONObject s) {
        int done = 0, all = 0;
        JSONArray rows = s.optJSONArray("rows");
        for (int i = 0; i < rows.length(); i++) {
            all += rows.optJSONObject(i).optJSONArray("sets").length();
            done += Math.min(rows.optJSONObject(i).optJSONArray("sets").length(), Box.done(this, s.optString("id"), rows.optJSONObject(i)).length());
        }
        return done == 0 ? rows.length() + " exercises" : done + " of " + all + " sets";
    }

    private void end() {
        Box.sp(this).edit().putBoolean("training", false).apply();
        Workout.stop(this);
        say("Workout ended");
        finish();
    }

    private void session(String id) {
        JSONObject s = one(id);
        if (s == null) {
            old();
            return;
        }
        Look.title(p, s.optString("name"));
        clock = Look.text(p, "", 14, Look.MINT, true);
        JSONArray rows = s.optJSONArray("rows");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i), m = exercise(r.optString("x"));
            JSONArray sets = r.optJSONArray("sets"), done = Box.done(this, id, r);
            boolean all = done.length() >= sets.length();
            Look.row(p, 0, all ? Look.GOOD : Look.TEXT, (all ? "\u2713 " : "") + m.optString("name"), all ? "Done: " + list(done, m) : done.length() + " of " + sets.length() + ", target " + list(sets, m) + kilos(r, m), () -> open("move:" + id + ":" + r.optString("x")));
        }
        if (Workout.on) Look.button(p, "End workout", Look.WARN, false, this::end);
        tick();
    }

    private static String kilos(JSONObject r, JSONObject m) {
        double kg = r.optDouble("kg", 0);
        return kg <= 0 ? "" : " \u00b7 " + (kg == Math.rint(kg) ? String.valueOf((long) kg) : String.valueOf(kg)) + (m.optString("kind").equals("min") ? " km" : " kg");
    }

    private static String list(JSONArray v, JSONObject m) {
        String kind = m.optString("kind");
        if (kind.equals("done")) return "tick it off";
        boolean same = true;
        for (int i = 1; i < v.length(); i++) same &= v.optInt(i) == v.optInt(0);
        String unit = kind.equals("hold") ? " s" : kind.equals("min") ? " min" : "";
        if (same && v.length() > 0) return v.length() + " \u00d7 " + v.optInt(0) + unit;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length(); i++) b.append(i == 0 ? "" : ", ").append(v.optInt(i));
        return b + unit;
    }

    private void move(String id, String x) {
        JSONObject s = one(id), row = null;
        for (int i = 0; s != null && i < s.optJSONArray("rows").length(); i++) if (s.optJSONArray("rows").optJSONObject(i).optString("x").equals(x)) row = s.optJSONArray("rows").optJSONObject(i);
        if (row == null) {
            old();
            return;
        }
        JSONObject r = row, m = exercise(x);
        JSONArray sets = r.optJSONArray("sets"), done = Box.done(this, id, r);
        String kind = m.optString("kind");
        int n = done.length();
        Look.title(p, m.optString("name"));
        Look.text(p, n >= sets.length() ? "Done: " + list(done, m) : "Set " + (n + 1) + " of " + sets.length() + ", target " + list(sets, m), 12, n >= sets.length() ? Look.GOOD : Look.SOFT, false);
        clock = Look.text(p, "", 15, Look.MINT, true);
        int aim = sets.length() == 0 ? 1 : sets.optInt(Math.min(n, sets.length() - 1));
        dial = kind.equals("done") ? null : new Look.Dial(p, aim, 1, 1, 600, kind.equals("hold") ? "s" : kind.equals("min") ? "min" : "reps");
        boolean km = kind.equals("min");
        load = m.optBoolean("load") || km ? new Look.Dial(p, r.optDouble("kg", 0), .5, 0, 500, km ? "km" : "kg") : null;
        if (kind.equals("hold")) Look.button(p, holdFrom == 0 ? "Time my hold" : "Stop", Look.BLUE, false, () -> hold(id, x));
        if (n < 12) Look.button(p, kind.equals("done") ? "Done" : "Log set", Look.TRAIN, true, () -> {
            JSONArray more = Queue.list(done.toString()).put(dial == null ? 1 : (int) dial.value);
            Box.sets(this, id, x, more, load == null ? r.optDouble("kg", 0) : load.value);
            Box.sp(this).edit().putBoolean("training", true).apply();
            int rest = Box.set(this, "w_rest");
            Workout.start(this, more.length() < sets.length() && rest > 0 ? rest : -1);
            if (more.length() >= sets.length()) {
                say(m.optString("name") + " done");
                finish();
            } else draw();
        });
        if (n > 0) Look.button(p, "Undo last set", Look.SOFT, false, () -> {
            JSONArray less = new JSONArray();
            for (int i = 0; i < n - 1; i++) less.put(done.opt(i));
            Box.sets(this, id, x, less, r.optDouble("kg", 0));
            draw();
        });
        if (Workout.restEnds > 0) Look.button(p, "Skip rest", Look.SOFT, false, () -> {
            Workout.start(this, -1);
            clock.setText("");
        });
        JSONArray cues = m.optJSONArray("cues");
        for (int i = 0; cues != null && i < cues.length(); i++) Look.text(p, cues.optString(i), 12, Look.SOFT, false);
        if (dial != null) dial.requestFocus();
        tick();
    }

    /** Three seconds to get into position, then the seconds count until Stop. */
    private void hold(String id, String x) {
        if (holdFrom == 0) {
            holdFrom = System.currentTimeMillis() + 3000;
            draw();
        } else {
            long sec = (System.currentTimeMillis() - holdFrom) / 1000;
            holdFrom = 0;
            draw();
            if (sec > 0 && dial != null) dial.set(sec);
        }
    }

    private void second() {
        boolean awake = page.equals("live") || Workout.on && Box.set(this, "w_awake") == 1 && (page.startsWith("move") || page.startsWith("session"));
        if (awake) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        tick();
        h.postDelayed(each, 1000);
    }

    private void tick() {
        if (clock == null) return;
        long now = System.currentTimeMillis(), rest = Workout.restEnds - now;
        String beat = Workout.bpm > 0 && now - Workout.bpmAt < 15000 ? "\u2665 " + Workout.bpm : "";
        if (holdFrom > 0) clock.setText(now < holdFrom ? "Get ready " + ((holdFrom - now) / 1000 + 1) : (now - holdFrom) / 1000 + " s");
        else if (rest > 0) clock.setText("Rest " + String.format(Locale.US, "%d:%02d", (rest + 999) / 60000, (rest + 999) / 1000 % 60) + (beat.isEmpty() ? "" : "   " + beat));
        else clock.setText(beat);
    }

    private void live() {
        boolean now = Workout.bpm > 0 && System.currentTimeMillis() - Workout.bpmAt < 15000;
        Look.text(p, "Heart rate", 13, Look.SOFT, false);
        Look.text(p, now ? String.valueOf(Workout.bpm) : "--", 54, Look.HEART, true);
        Look.text(p, now ? "beats per minute" : !Workout.canMeasure(this) ? "Allow the heart rate sensor in Settings" : Box.set(this, "w_hr") == 0 ? "Heart rate is off in the watch settings" : "Measuring\u2026", 12, Look.SOFT, false);
    }

    // ---- settings ----

    private void settings() {
        Look.title(p, "Settings");
        String[] u = WatchUpdate.text(version(), day.optString("app"));
        boolean behind = WatchUpdate.behind(version(), day.optString("app"));
        Look.row(p, 0, behind ? Look.COFFEE : Look.TEXT, checking ? "Asking your phone\u2026" : u[0], u[1], this::update);
        long met = Box.sp(this).getLong("met", 0);
        String why = Box.sp(this).getString("why", null);
        Look.row(p, R.drawable.ic_sync, why == null && met > 0 ? Look.GOOD : Look.COFFEE, Link.busy ? "Connecting\u2026" : why != null ? why : met == 0 ? "Not connected yet" : "Connected",
                met == 0 ? "On your phone: Healthbase, Settings, Watch, Connect a watch. Then tap here." : "Last contact " + DateUtils.getRelativeTimeSpanString(met * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) + ". Tap to sync.", () -> Link.soon(this));
        List<String> missing = new ArrayList<>();
        if (!Link.allowed(this)) missing.add("Nearby devices");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) missing.add("Notifications");
        if (!Workout.canMeasure(this)) missing.add("Sensors");
        if (!missing.isEmpty()) {
            Look.row(p, R.drawable.ic_settings, Look.WARN, "Still to allow", String.join(", ", missing), this::permissions);
            Look.button(p, "Open app info", Look.SOFT, false, () -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))));
        }
        for (int g = 0; g < WatchSettings.GROUPS.length; g++) {
            int k = g;
            Look.row(p, 0, Look.TEXT, WatchSettings.GROUPS[g], null, () -> open("group:" + k));
        }
        Look.text(p, "Change them in Healthbase on your phone or Mac, under Settings.", 12, Look.SOFT, false);
        Look.text(p, "Version " + version(), 12, Look.SOFT, false);
    }

    private String version() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (PackageManager.NameNotFoundException e) {
            return ""; // it is this app
        }
    }

    /** Asks the phone for its version now, and says what came of it. The watch has no internet, so the phone is the one to ask. */
    private void update() {
        if (checking) return;
        checking = true;
        draw();
        Link.run(this, Link.DAY, () -> runOnUiThread(() -> {
            checking = false;
            if (isDestroyed()) return;
            String why = Box.sp(this).getString("why", null), phone = Box.day(this).optString("app");
            if (page.equals("settings")) again();
            if (why != null) say(why);
            else if (phone.isEmpty()) say("Your phone did not say its version. Update Healthbase on your phone first.");
            else say(WatchUpdate.text(version(), phone)[0]);
        }));
    }

    private void group(int g) {
        Look.title(p, WatchSettings.GROUPS[g]);
        for (String[] s : WatchSettings.ALL) if (Integer.parseInt(s[1]) == g) Look.row(p, 0, Look.TEXT, s[6], shown(s, Box.set(this, s[0])), null);
    }

    static String shown(String[] s, int v) {
        if (s[2].equals("switch")) return v == 1 ? "On" : "Off";
        if (s[2].equals("choice")) return s[8].split("\\|")[v];
        if (v == 0) return "Off";
        return s[2].equals("time") ? DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(java.time.LocalTime.of(v / 60, v % 60)) : v + " " + s[8];
    }
}
