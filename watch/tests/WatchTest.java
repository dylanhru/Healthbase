package app.openring.watch;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, qualifiers = "w204dp-h204dp-round-320dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class WatchTest {
    private Application c;

    @Before public void demo() throws Exception {
        c = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(c).grantPermissions("android.permission.BLUETOOTH_CONNECT", "android.permission.POST_NOTIFICATIONS", "android.permission.BODY_SENSORS");
        Box.sp(c).edit().clear().commit();
        long now = Box.now();
        JSONObject d = new JSONObject("{\"score\":74,\"fibre\":18,\"fibre_goal\":30,\"kg\":75.4,\"bp\":\"112/71\",\"levels\":[\"Very calm\",\"Calm\",\"Normal\",\"Tense\",\"Very tense\"],"
            + "\"tiles\":[{\"name\":\"Sleep\",\"value\":\"7 h 24 min\",\"sub\":\"last night\",\"color\":-8553729,\"week\":[400,380,null,450,470,410,444]},{\"name\":\"Fibre\",\"value\":\"18 g\",\"sub\":\"of 30 g\",\"color\":-28821}],"
            + "\"stars\":[{\"name\":\"\",\"goal\":\"Reach 30 g of fibre today\",\"why\":\"You have 18 g.\"},{\"name\":\"Sleep\",\"goal\":\"In bed by 10:30 pm\",\"why\":\"So you get 8 hours.\"}],"
            + "\"drinks\":[{\"name\":\"Double espresso\",\"note\":\"Double espresso\",\"mg\":126}],\"usual\":[\"Oats with berries and yoghurt\",\"Two eggs on toast\"],\"food\":[{\"at\":1,\"said\":\"Oats with berries\",\"kcal\":420,\"fibre\":9}],"
            + "\"train\":{\"session\":\"push\",\"state\":0,\"goal\":\"Push today at 5:30 pm\",\"why\":\"Two days since your last push session.\",\"sessions\":[{\"id\":\"push\",\"name\":\"Push\",\"rows\":[{\"x\":\"dip\",\"sets\":[8,8,8],\"kg\":10,\"done\":[]},{\"x\":\"planche\",\"sets\":[12,12],\"kg\":0,\"done\":[12]}]},{\"id\":\"pull\",\"name\":\"Pull\",\"rows\":[{\"x\":\"dip\",\"sets\":[5],\"kg\":0,\"done\":[]}]}],"
            + "\"moves\":{\"dip\":{\"name\":\"Ring dips\",\"kind\":\"reps\",\"load\":true,\"cues\":[\"Elbows close\"]},\"planche\":{\"name\":\"Tuck planche\",\"kind\":\"hold\",\"load\":false,\"cues\":[]}}},\"reminders\":[]}");
        d.put("at", now);
        d.optJSONArray("reminders").put(Queue.of("about", "food", "at", now + 600, "title", "Lunch?", "text", "Say what you had"));
        Box.day(c, d);
        Box.sp(c).edit().putLong("met", now).putLong("shown", now).commit();
    }

    private void idle() { ShadowLooper.idleMainLooper(); }

    private Activity page(String p) {
        Activity a = Robolectric.buildActivity(Main.class, new Intent(c, Main.class).putExtra("page", p)).setup().get();
        idle();
        return a;
    }

    private void picture(Activity a, String name) throws IOException {
        idle();
        View v = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        ViewGroup in = (ViewGroup) ((ScrollView) v).getChildAt(0);
        int w = v.getWidth(), all = in.getHeight(), h = v.getHeight(), n = Math.min(4, Math.max(1, (int) Math.ceil(all / (double) h)));
        Bitmap m = Bitmap.createBitmap((w + 20) * n, h, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(m);
        k.drawColor(0xFF555555);
        for (int i = 0; i < n; i++) {
            k.save();
            Path round = new Path();
            round.addOval(i * (w + 20), 0, i * (w + 20) + w, h, Path.Direction.CW);
            k.clipPath(round);
            k.translate(i * (w + 20), 0);
            v.scrollTo(0, Math.min(i * h * 2 / 3, Math.max(0, all - h)));
            k.translate(0, -v.getScrollY());
            v.draw(k);
            k.translate(0, v.getScrollY());
            View mic = ((ViewGroup) v.getParent()).getChildAt(1); // floats over the page
            if (mic != null && mic.getVisibility() == View.VISIBLE) {
                k.translate(mic.getLeft(), mic.getTop());
                mic.draw(k);
            }
            k.restore();
        }
        try (OutputStream out = new FileOutputStream(System.getProperty("pictures") + "/" + name + ".png")) { m.compress(Bitmap.CompressFormat.PNG, 100, out); }
    }

    private static View find(View v, String s) {
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith(s) || s.equals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View f = find(((ViewGroup) v).getChildAt(i), s); if (f != null) return f; }
        return null;
    }

    private void tap(Activity a, String s) {
        View v = find(a.findViewById(android.R.id.content), s);
        assertNotNull(s, v);
        while (!v.isClickable()) v = (View) v.getParent();
        v.performClick();
        idle();
    }

    private JSONObject last() { JSONArray q = Box.queue(c); return q.optJSONObject(q.length() - 1); }

    @Test public void everyPageDraws() throws Exception {
        for (String p : "home notes day goals food coffee weight pressure stress train session:push move:push:dip move:push:planche live settings group:0 group:1".split(" ")) picture(page(p), p.replace(':', '-'));
    }

    @Test @Config(qualifiers = "w228dp-h228dp-round-320dpi") public void bigWatch() throws Exception { picture(page("home"), "home-45mm"); }

    @Test public void theMicrophoneIsOnEveryPage() throws Exception {
        for (String s : new String[] {"home", "notes", "day", "goals", "food", "coffee", "weight", "pressure", "stress", "train", "live", "settings", "group:0"}) {
            View mic = find(page(s).findViewById(android.R.id.content), "Speak");
            assertNotNull(s, mic);
            assertEquals(s, s.equals("home") ? View.GONE : View.VISIBLE, mic.getVisibility()); // home has the large one
        }
    }

    /** The first row of Settings says whether the watch app is as new as the phone app. */
    @Test public void settingsStartWithTheUpdateCheck() throws Exception {
        String mine = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        Activity a = page("settings");
        ViewGroup in = (ViewGroup) ((ScrollView) ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(0);
        assertNotNull("an older phone app says no version", find(in.getChildAt(1), "Check for updates"));
        JSONObject d = Box.day(c);
        d.put("app", mine);
        Box.day(c, d);
        assertNotNull(find(page("settings").findViewById(android.R.id.content), "Up to date"));
        d.put("app", "99.1");
        Box.day(c, d);
        a = page("settings");
        assertNotNull(find(a.findViewById(android.R.id.content), "Update your watch"));
        picture(a, "settings-update");
    }

    @Test public void pagesDrawWithoutAnyData() {
        Box.sp(c).edit().clear().commit();
        for (String p : "home notes day goals food coffee weight pressure stress train session:push move:push:dip live settings".split(" ")) assertNotNull(page(p));
    }

    /** tests/day.json is what the phone app sends in its demo mode, with made up numbers. */
    @Test public void theDayOfThePhone() throws Exception {
        JSONObject d = new JSONObject(java.nio.file.Files.readString(java.nio.file.Path.of("tests/day.json"))).optJSONObject("day");
        d.put("at", Box.now());
        Link.day(c, d);
        assertEquals(app.openring.core.WatchSettings.ALL.length, d.optJSONObject("set").length());
        for (String p : "home day goals food coffee train notes".split(" ")) picture(page(p), "phone-" + p);
        JSONArray all = d.optJSONObject("train").optJSONArray("sessions");
        assertTrue(all.length() > 2);
        for (int i = 0; i < all.length(); i++) {
            String id = all.optJSONObject(i).optString("id");
            page("session:" + id);
            for (int k = 0; k < all.optJSONObject(i).optJSONArray("rows").length(); k++) page("move:" + id + ":" + all.optJSONObject(i).optJSONArray("rows").optJSONObject(k).optString("x"));
        }
        picture(page("session:" + all.optJSONObject(0).optString("id")), "phone-session");
    }

    private ActivityController<Talk> spoken(String kind, String words) {
        ActivityController<Talk> t = Robolectric.buildActivity(Talk.class, new Intent(c, Talk.class).putExtra("kind", kind)).setup();
        ShadowActivity.IntentForResult i = Shadows.shadowOf(t.get()).getNextStartedActivityForResult();
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, i.intent.getAction());
        Shadows.shadowOf(t.get()).receiveResult(i.intent, Activity.RESULT_OK, new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, new ArrayList<>(List.of(words))));
        return t;
    }

    @Test public void aSpokenNoteSendsItself() throws Exception {
        Talk t = spoken("feedback", "Make the sleep chart bigger").get();
        picture(t, "talk");
        assertEquals(0, Box.queue(c).length());
        ShadowLooper.idleMainLooper(6, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals("tell", last().optString("op"));
        assertEquals("Feedback on the app: Make the sleep chart bigger", last().optString("said"));
        assertEquals(1, Box.waiting(c).length());
        assertTrue(t.isFinishing());
        assertNull(Box.sp(c).getString("draft", null));
    }

    @Test public void loweringTheWristStillSendsOnce() {
        ActivityController<Talk> t = spoken("food", "Two eggs");
        t.pause().stop();
        ShadowLooper.idleMainLooper(10, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(1, Box.queue(c).length());
        assertEquals("food", last().optString("op"));
    }

    @Test public void touchingStopsTheCountdownAndDiscardKeepsNothing() throws Exception {
        Talk t = spoken("tell", "Something").get();
        t.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1, 1, 0));
        ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(0, Box.queue(c).length());
        tap(t, "Discard");
        assertFalse("asks first", t.isFinishing());
        picture(t, "discard");
        tap(t, "Keep");
        ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(0, Box.queue(c).length());
        assertNotNull(Box.sp(c).getString("draft", null));
        tap(t, "Discard");
        ViewGroup page = (ViewGroup) find(t.findViewById(android.R.id.content), "Keep").getParent();
        page.getChildAt(page.indexOfChild(find(page, "Keep")) + 1).performClick(); // the title starts with the same word
        assertEquals(0, Box.queue(c).length());
        assertNull(Box.sp(c).getString("draft", null));
        assertTrue(t.isFinishing());
    }

    @Test public void askingToDiscardSendsNothingAndLeavingKeepsTheWords() {
        ActivityController<Talk> t = spoken("tell", "Something");
        tap(t.get(), "Discard");
        t.pause().stop();
        ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(0, Box.queue(c).length());
        assertEquals("Something", Queue.parse(Box.sp(c).getString("draft", null)).optString("said"));
    }

    @Test public void typedWordsStayWhenThePageIsLeft() {
        ActivityController<Talk> t = spoken("tell", "Two eggs");
        tap(t.get(), "Edit");
        typed(t.get().findViewById(android.R.id.content)).setText("Three eggs");
        t.pause().stop();
        assertEquals("Three eggs", Queue.parse(Box.sp(c).getString("draft", null)).optString("said"));
    }

    private static android.widget.EditText typed(View v) {
        if (v instanceof android.widget.EditText) return (android.widget.EditText) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            android.widget.EditText e = typed(((android.view.ViewGroup) v).getChildAt(i));
            if (e != null) return e;
        }
        return null;
    }

    @Test public void oneTapLogging() {
        tap(page("coffee"), "Double espresso");
        assertEquals(126, last().optInt("mg"));
        tap(page("food"), "Two eggs");
        assertEquals("Two eggs on toast", last().optString("said"));
        Activity w = page("weight");
        tap(w, "More");
        tap(w, "Log it");
        assertEquals(75.5, last().optDouble("kg"), 1e-9);
        tap(page("pressure"), "Log it");
        assertEquals(112, last().optInt("upper"));
        tap(page("stress"), "Tense");
        assertEquals(4, last().optInt("level"));
        assertEquals(5, Box.queue(c).length());
    }

    @Test public void setsAreKeptAsOneList() {
        Activity a = page("move:push:dip");
        tap(a, "Log set");
        tap(a, "Log set");
        assertEquals(1, Box.queue(c).length());
        assertEquals("[8,8]", last().optJSONArray("sets").toString());
        assertEquals("10.0", last().optString("kg"));
        tap(a, "Undo last set");
        assertEquals("[8]", last().optJSONArray("sets").toString());
        assertEquals("app.openring.watch.Workout", Shadows.shadowOf(c).getNextStartedService().getComponent().getClassName());
    }

    @Test public void theAnswerOfThePhone() throws Exception {
        String a = Box.add(c, Queue.of("op", "tell", "said", "coffee")), b = Box.add(c, Queue.of("op", "food", "said", "toast"));
        Box.beat(c, 60, 90);
        JSONArray sent = Box.beats(c);
        Box.beat(c, 120, 91);
        Link.took(c, "{\"ack\":[{\"id\":\"" + a + "\",\"ok\":true}]}", sent);
        assertEquals(1, Box.queue(c).length());
        assertEquals(b, last().optString("id"));
        assertEquals(1, Box.beats(c).length());
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        JSONObject note = Queue.of("id", "t1", "by", a, "said", "coffee", "done", true, "did", "Coffee, 95 mg", "missed", "");
        Box.notes(c, new JSONArray().put(note));
        assertEquals(1, Shadows.shadowOf(nm).size());
        assertEquals(0, Box.waiting(c).length());
        Box.notes(c, new JSONArray().put(note));
        assertEquals(1, Shadows.shadowOf(nm).size());
        new Alarms().onReceive(c, new Intent(Alarms.BACK).putExtra("id", a).putExtra("tag", a));
        assertEquals("back", last().optString("op"));
        assertEquals(a, last().optString("of"));
        assertEquals(0, Shadows.shadowOf(nm).size());
        Link.took(c, "{\"ack\":[],\"demo\":true}", new JSONArray());
        assertEquals(2, Box.queue(c).length());
    }

    @Test public void remindersAndLater() throws Exception {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        Alarms.due(c);
        assertEquals(0, Shadows.shadowOf(nm).size());
        long at = Alarms.next(c);
        assertTrue(at >= Box.now() + 530 && at <= Box.now() + 541); // a minute early, to ask the phone whether it is still due
        JSONObject d = Box.day(c);
        d.optJSONArray("reminders").optJSONObject(0).put("at", Box.now());
        Box.day(c, d);
        Box.sp(c).edit().putLong("shown", Box.now() - 30).commit();
        Alarms.due(c);
        assertEquals(1, Shadows.shadowOf(nm).size());
        Alarms.due(c);
        assertEquals(1, Shadows.shadowOf(nm).size());
        new Alarms().onReceive(c, new Intent(Alarms.LATER).putExtra("tag", "food").putExtra("reminder", "{\"about\":\"food\",\"title\":\"Lunch?\"}"));
        assertEquals(0, Shadows.shadowOf(nm).size());
        assertTrue(Math.abs(Alarms.next(c) - Box.now() - 1800) < 3);
    }

    @Test public void theTileAndTheFaceButton() throws Exception {
        var layout = QuickTile.layout("app.openring.watch");
        byte[] b = new androidx.wear.protolayout.LayoutElementBuilders.Layout.Builder().setRoot(layout).build().toByteArray();
        String raw = new String(b, "ISO-8859-1");
        assertTrue(raw.contains("app.openring.watch.Talk") && raw.contains("feedback") && raw.contains("Tell Healthbase"));
        FaceButton f = Robolectric.buildService(FaceButton.class).create().get();
        for (var t : new androidx.wear.watchface.complications.data.ComplicationType[] {androidx.wear.watchface.complications.data.ComplicationType.SHORT_TEXT, androidx.wear.watchface.complications.data.ComplicationType.MONOCHROMATIC_IMAGE}) assertNotNull(f.getPreviewData(t));
        assertNull(f.getPreviewData(androidx.wear.watchface.complications.data.ComplicationType.LONG_TEXT));
        FaceOpen o = Robolectric.buildService(FaceOpen.class).create().get();
        assertNotNull(o.getPreviewData(androidx.wear.watchface.complications.data.ComplicationType.SHORT_TEXT));
        var talk = org.robolectric.Shadows.shadowOf(f.tap()).getSavedIntent();
        var app = org.robolectric.Shadows.shadowOf(o.tap()).getSavedIntent();
        assertEquals("app.openring.watch.Talk", talk.getComponent().getClassName());
        assertEquals("app.openring.watch.Main", app.getComponent().getClassName());
        assertNotEquals(f.tap(), o.tap());
        assertNotEquals(f.icon(), o.icon());
    }

    @Test public void rules() {
        ZoneId z = ZoneId.of("UTC");
        JSONArray q = Queue.add(new JSONArray(), Queue.of("id", "w1", "op", "sets", "session", "push", "exercise", "dip", "at", 86400), z);
        q = Queue.add(q, Queue.of("id", "w2", "op", "sets", "session", "push", "exercise", "dip", "at", 2 * 86400), z);
        assertEquals(2, q.length());
        q = Queue.add(q, Queue.of("id", "w3", "op", "sets", "session", "push", "exercise", "dip", "at", 2 * 86400 + 5), z);
        assertEquals(2, q.length());
        assertEquals(15, Queue.ask(0, 0));
        assertEquals(0, Queue.ask(0, 20000));
        assertTrue(Queue.quiet(1290, 420, 10) && Queue.quiet(1290, 420, 1300) && !Queue.quiet(1290, 420, 420) && !Queue.quiet(0, 420, 10));
        assertNull(Queue.answer(Queue.of("done", false), 2));
        assertNull(Queue.answer(Queue.of("done", true, "did", "x"), 1));
        assertEquals("Partly logged", Queue.answer(Queue.of("done", true, "did", "x", "missed", "y"), 1)[0]);
        for (String[] s : app.openring.core.WatchSettings.ALL) assertFalse(Main.shown(s, Integer.parseInt(s[3])).isEmpty());
    }
}
