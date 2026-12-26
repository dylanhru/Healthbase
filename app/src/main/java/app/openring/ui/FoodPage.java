package app.openring.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.R;
import app.openring.core.analysis.FoodLog;
import app.openring.core.analysis.NorthStar;
import app.openring.data.AutoExport;
import app.openring.data.Food;
import app.openring.data.Prefs;

/** Food notes, photographed, spoken or typed, with the rough calories Healthbase finds for them. */
final class FoodPage {
    private FoodPage() {}

    static final int COLOR = 0xFFFF8F6B, SPEAK = 71, SHOOT = 72;

    // ------------------------------------------------- logging

    /** The phone's own camera app takes the picture; this app needs no camera permission for it. */
    static void shoot(Activity a) {
        if (Cards.demo(a)) return;
        try {
            a.startActivityForResult(app.openring.data.CameraFile.intent(a), SHOOT);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(a, "No camera app could be opened. Say or type it instead.", Toast.LENGTH_LONG).show();
        }
    }

    /** The photo is logged at once; making it smaller and sending it on happens on a worker thread. */
    static void shot(Activity a, Pages.Nav nav, int result) {
        if (result != Activity.RESULT_OK) return;
        if (!app.openring.data.FoodPhotos.log(a)) {
            Toast.makeText(a, "The camera app gave no photo. Please try again.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(a, "Photo logged. The calories follow later.", Toast.LENGTH_LONG).show();
        share(a, nav);
    }

    /** Android's own speech window listens; this app needs no microphone permission for it. */
    static void speak(Activity a, Pages.Nav nav) {
        if (Cards.demo(a)) return;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "What did you eat or drink?");
        try {
            a.startActivityForResult(i, SPEAK);
        } catch (ActivityNotFoundException | SecurityException e) {
            type(a, nav); // no speech input on this phone: the keyboard may still have a microphone key
        }
    }

    /** What the speech window heard; saved at once, and a tap on the entry changes or deletes it. */
    static void heard(Activity a, Pages.Nav nav, int result, Intent data) {
        ArrayList<String> said = result == Activity.RESULT_OK && data != null ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        if (said != null && !said.isEmpty()) save(a, nav, said.get(0));
    }

    private static void save(Context c, Pages.Nav nav, String said) {
        String words = FoodLog.clean(said);
        if (words.isEmpty()) return;
        Food.add(c, words);
        Toast.makeText(c, "Food logged. Tap it on the Food page to change or delete it.", Toast.LENGTH_LONG).show();
        share(c, nav);
    }

    private static void share(final Context c, final Pages.Nav nav) {
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                AutoExport.runFood(app);
                if (!(c instanceof Activity)) return;
                ((Activity) c).runOnUiThread(new Runnable() { // the small picture is ready now
                    @Override
                    public void run() {
                        if (!((Activity) c).isDestroyed()) nav.redraw();
                    }
                });
            }
        }).start();
        nav.redraw();
    }

    static void type(final Context c, final Pages.Nav nav) {
        if (Cards.demo(c)) return;
        form(c, "Log food or drink", "Counted from now, unless you say a time like \u201cat 1pm\u201d.", "Chicken burger and a flat white", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, new Typed() {
            @Override
            public boolean done(String text) {
                if (FoodLog.clean(text).isEmpty()) return false;
                save(c, nav, text);
                return true;
            }
        });
    }

    private interface Typed {
        /** False keeps the form open. */
        boolean done(String text);
    }

    private static void form(Context c, String title, String sub, String hint, int type, final Typed then) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h2(c, title));
        box.addView(Ui.text(c, sub, 13, Ui.TEXT_2, Ui.REGULAR));
        box.addView(Ui.gap(c, 14));
        final EditText in = TrainPage.field(c, hint, "", type);
        in.setContentDescription(title);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setHorizontallyScrolling(false); // a long note wraps, the keyboard keeps its Done key
        in.setMaxLines(6);
        box.addView(in, Ui.matchWrap());
        box.addView(Ui.gap(c, 12));
        TextView save = Ui.button(c, "Save", COLOR, true);
        box.addView(save, Ui.matchWrap());
        final Dialog d = Sheet.form(c, box);
        final Runnable go = new Runnable() {
            @Override
            public void run() {
                if (then.done(in.getText().toString())) d.dismiss();
            }
        };
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                go.run();
            }
        });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                go.run();
                return true;
            }
        });
        // this sheet is only for typing, so the keyboard opens with it
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
        in.requestFocus();
    }

    // ------------------------------------------------- page

    /** Three buttons and today's total, on the Overview and on top of the Food page. */
    static View card(final Activity a, final Pages.Nav nav, List<FoodLog.Entry> all) {
        LinearLayout card = Ui.card(a);
        card.addView(Ui.caption(a, "Food today"));
        card.addView(Ui.gap(a, 6));
        long from = Food.dayStart(0);
        double[] sum = FoodLog.sum(all, from, Long.MAX_VALUE);
        int waiting = 0;
        for (FoodLog.Entry e : all) if (e.at >= from && !e.known()) waiting++;
        card.addView(Ui.text(a, sum == null ? (waiting > 0 ? "No estimate yet" : "Nothing logged yet") : "About " + FoodLog.span(sum[0], sum[1]) + " kcal", 20, Ui.TEXT, Ui.MEDIUM));
        if (waiting > 0) card.addView(Ui.text(a, waiting + (waiting == 1 ? " entry waits" : " entries wait") + " for an estimate from your Mac.", 12, Ui.TEXT_2, Ui.REGULAR));
        card.addView(Ui.gap(a, 12));
        LinearLayout row = Ui.hbox(a);
        TextView photo = Ui.button(a, "Photo", COLOR, true);
        photo.setContentDescription("Log food with a photo");
        photo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shoot(a);
            }
        });
        TextView say = Ui.button(a, "Say it", COLOR, false), type = Ui.button(a, "Type it", COLOR, false);
        say.setContentDescription("Log food by voice");
        type.setContentDescription("Log food by typing");
        say.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                speak(a, nav);
            }
        });
        type.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                type(a, nav);
            }
        });
        for (TextView b : new TextView[] {photo, say, type}) b.setPadding(Ui.dp(a, 6), b.getPaddingTop(), Ui.dp(a, 6), b.getPaddingBottom());
        row.addView(photo, Ui.weight(1));
        row.addView(Ui.gap(a, 0), new LinearLayout.LayoutParams(Ui.dp(a, 8), 1));
        row.addView(say, Ui.weight(1));
        row.addView(Ui.gap(a, 0), new LinearLayout.LayoutParams(Ui.dp(a, 8), 1));
        row.addView(type, Ui.weight(1));
        card.addView(row);
        return card;
    }

    /** When to eat and what kind of meal, from sleep, training and weight. */
    private static View menu(Context c, app.openring.data.Facts f) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, f.menuIsTomorrow() ? "Meals tomorrow" : "Meals today"));
        for (NorthStar.Meal m : f.menu(c)) {
            card.addView(Ui.gap(c, 14));
            LinearLayout row = Ui.hbox(c);
            row.addView(Ui.text(c, m.name, 15, Ui.TEXT, Ui.MEDIUM), Ui.weight(1));
            row.addView(Ui.text(c, NorthStar.clock(m.at), 14, Ui.TEXT_2, Ui.REGULAR));
            card.addView(row, Ui.matchWrap());
            card.addView(Ui.text(c, m.what + (m.protein > 0 ? ", about " + m.protein + " g of protein" : "") + ".", 13, Ui.TEXT_2, Ui.REGULAR));
            card.addView(Ui.text(c, m.done ? "Logged" : "For example " + m.ideas, 12, m.done ? COLOR : Ui.TEXT_3, Ui.REGULAR));
        }
        card.addView(Ui.gap(c, 14));
        int[] p = f.protein();
        card.addView(Ui.text(c, (p == null ? "Log your weight on the Body page to see how much protein fits you." : "About " + p[0] + " g of protein over the day fits your weight of " + p[1] + " kg and your strength training.")
                + " Times follow your sleep, bedtime goal and training days. This is general advice for healthy adults. With a medical condition, an allergy or a diet from your doctor, follow that instead.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    static View build(Activity a, Pages.Nav nav, app.openring.data.Facts facts) {
        LinearLayout root = Ui.vbox(a);
        List<FoodLog.Entry> all = Food.entries(a);
        root.addView(card(a, nav, all));
        if (facts != null) root.addView(menu(a, facts));
        if (!Prefs.of(a).demo() && Prefs.of(a).syncDir() == null) {
            LinearLayout hint = Ui.card(a);
            hint.addView(Ui.body(a, "Calories come from Healthbase on your computer. Choose a sync folder in Settings to connect it. Until then your notes are kept here."));
            root.addView(hint);
        }
        double[] days = new double[14];
        String[] labels = new String[14];
        LocalDate today = Instant.ofEpochSecond(Food.dayStart(0)).atZone(ZoneId.systemDefault()).toLocalDate();
        double total = 0;
        int logged = 0;
        for (int i = 0; i < 14; i++) {
            int back = 13 - i;
            double[] s = FoodLog.sum(all, Food.dayStart(back), back == 0 ? Long.MAX_VALUE : Food.dayStart(back - 1));
            labels[i] = String.valueOf(today.minusDays(back).getDayOfMonth());
            if (s == null) continue;
            days[i] = (s[0] + s[1]) / 2;
            if (back > 0) {
                total += days[i];
                logged++;
            }
        }
        root.addView(Pages.chartCard(a, "Last 14 days, kcal", new Charts.BarChart(a, days, labels, COLOR),
                logged == 0 ? "The middle of each estimate. The average appears after your first full day."
                        : "About " + Math.round(total / logged / 10) * 10 + " kcal a day, over the " + logged + (logged == 1 ? " earlier day" : " earlier days") + " with food logged. Meals you did not log are missing from it."));
        LinearLayout list = Ui.card(a);
        list.addView(Ui.caption(a, "Entries"));
        long since = Food.dayStart(13);
        boolean any = false;
        LocalDate day = null;
        for (FoodLog.Entry e : all) {
            if (e.at < since) break;
            LocalDate on = Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).minusHours(app.openring.data.Caffeine.DAY_STARTS).toLocalDate();
            if (!on.equals(day)) {
                list.addView(Ui.gap(a, 14));
                list.addView(Ui.text(a, MainActivity.dateTitle(on), 13, Ui.TEXT_2, Ui.MEDIUM));
                day = on;
            }
            list.addView(line(a, nav, e), Ui.matchWrap());
            any = true;
        }
        if (!any) list.addView(Ui.body(a, "Nothing logged yet. Take a photo of your food, or say or type it in your own words."));
        list.addView(Ui.gap(a, 10));
        list.addView(Ui.text(a, "Calories are rough: portions are a guess. Tap an entry to change its time, type in the calories yourself or delete it. Foods you logged before get their calories at once, new ones "
                + "are estimated by Healthbase on your Mac.", 12, Ui.TEXT_3, Ui.REGULAR));
        root.addView(list);
        return root;
    }

    private static View line(final Context c, final Pages.Nav nav, final FoodLog.Entry e) {
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        row.setBackground(Ui.touch(c, 10));
        android.graphics.Bitmap pic = app.openring.data.FoodPhotos.small(c, e.id);
        if (pic != null) {
            android.widget.ImageView v = new android.widget.ImageView(c);
            v.setImageBitmap(pic);
            v.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            v.setBackground(Ui.rounded(Ui.TEXT_3, Ui.dp(c, 10)));
            v.setClipToOutline(true);
            v.setContentDescription("Photo of this food");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 52));
            lp.rightMargin = Ui.dp(c, 12);
            row.addView(v, lp);
        }
        boolean named = e.said.equals(FoodLog.PHOTO) && !e.foods.isEmpty(); // a photo is called what is on it
        LinearLayout words = Ui.vbox(c);
        words.addView(Ui.text(c, named ? e.foods : e.said, 15, Ui.TEXT, Ui.REGULAR));
        String time = Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()));
        words.addView(Ui.text(c, time + ", " + (named ? "from your photo" : e.known() ? e.foods.isEmpty() ? "your number" : e.foods : e.problem.isEmpty() ? "waiting for your Mac" : e.problem), 12, Ui.TEXT_3, Ui.REGULAR));
        row.addView(words, Ui.weight(1));
        TextView kcal = Ui.text(c, e.known() ? FoodLog.span(e.low, e.high) + " kcal" : "", 14, Ui.TEXT_2, Ui.REGULAR);
        kcal.setPadding(Ui.dp(c, 12), 0, 0, 0);
        row.addView(kcal);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                edit(c, nav, e);
            }
        });
        return row;
    }

    /** First the clock, which is nearly always what is wrong; then the day, starting at the one it has. */
    private static void move(final Context c, final Pages.Nav nav, final FoodLog.Entry e, final LocalDate day, int minutes) {
        Pickers.time(c, "When did you have this?", minutes, COLOR, new Pickers.Time() {
            @Override
            public void picked(final int m) {
                Pickers.day(c, "On which day?", day, LocalDate.now(), COLOR, new Pickers.Day() {
                    @Override
                    public void picked(LocalDate d) {
                        long eaten = d.atTime(m / 60, m % 60).atZone(ZoneId.systemDefault()).toEpochSecond();
                        if (eaten > System.currentTimeMillis() / 1000 + 300) {
                            Toast.makeText(c, "That is still to come. Pick an earlier time.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        Food.move(c, e, eaten);
                        share(c, nav);
                    }
                });
            }
        });
    }

    private static void edit(final Context c, final Pages.Nav nav, final FoodLog.Entry e) {
        if (Cards.demo(c)) return;
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        final ZonedDateTime at = Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault());
        items.add(new Sheet.Item(R.drawable.ic_clock, Ui.OXY, "Change the time", "Now " + at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())), null, new Runnable() {
            @Override
            public void run() {
                move(c, nav, e, at.toLocalDate(), at.getHour() * 60 + at.getMinute());
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_edit, COLOR, "Type in the calories", "For everything in this entry", null, new Runnable() {
            @Override
            public void run() {
                form(c, "Calories", e.said, "kcal", InputType.TYPE_CLASS_NUMBER, new Typed() {
                    @Override
                    public boolean done(String text) {
                        if (!text.matches("\\d{1,5}") || Integer.parseInt(text) > 10000) {
                            Toast.makeText(c, "Type a number from 0 to 10000.", Toast.LENGTH_LONG).show();
                            return false;
                        }
                        Food.change(c, e, Integer.valueOf(text));
                        share(c, nav);
                        return true;
                    }
                });
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Delete", null, null, new Runnable() {
            @Override
            public void run() {
                Food.change(c, e, null);
                share(c, nav);
            }
        }));
        Sheet.pick(c, e.said, null, items, false);
    }
}
