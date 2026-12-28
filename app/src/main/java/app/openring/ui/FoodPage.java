package app.openring.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import app.openring.core.analysis.Receipts;
import app.openring.data.AutoExport;
import app.openring.data.Food;
import app.openring.data.Prefs;

/** Food notes, photographed, spoken or typed, with the rough calories Healthbase finds for them. */
final class FoodPage {
    private FoodPage() {}

    static final int COLOR = 0xFFFF8F6B, FIBRE = 0xFFA3D977, SHOOT = 72;

    // ------------------------------------------------- logging

    /** The form that is open, and how it takes in a photo. */
    private static Dialog open;
    private static Runnable refresh;

    /** The phone's own camera app takes the picture; this app needs no camera permission for it. The words wait meanwhile. */
    private static boolean shoot(Activity a, String words) {
        try {
            draft(a).edit().putString("words", words).commit(); // Android may close this app while the camera is open
            a.startActivityForResult(app.openring.data.CameraFile.intent(a), SHOOT);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private static android.content.SharedPreferences draft(Context c) {
        return c.getSharedPreferences("food_draft", Context.MODE_PRIVATE);
    }

    /** Back from the camera: the form shows the photo beside the words, and nothing is logged until you press Log. */
    static void shot(Activity a, Pages.Nav nav) {
        if (open != null && open.isShowing() && open.getOwnerActivity() == a) refresh.run();
        else write(a, nav, draft(a).getString("words", ""));
    }

    private static void save(Context c, Pages.Nav nav, String words) {
        if (!app.openring.data.FoodPhotos.log(c, words)) Food.add(c, words);
        draft(c).edit().clear().apply();
        logged(c, nav);
    }

    /** Says what was logged, with its calories when they are known already. */
    private static void logged(final Context c, final Pages.Nav nav) {
        final FoodLog.Entry e = Food.last(c);
        share(c, nav);
        if (e == null) return;
        String what = e.said.equals(FoodLog.PHOTO) ? "Photo logged. The calories follow from your Mac." : e.known() ? "Food logged: " + FoodLog.span(e.low, e.high) + " kcal." : "Food logged. The calories follow from your Mac.";
        Snack.saved(c, nav, what, new Runnable() {
            @Override
            public void run() {
                Food.forget(c, e.id);
                said(c, nav, "Taken back.", null);
            }
        }, Pages.FOOD);
    }

    private static void said(Context c, Pages.Nav nav, String text, Runnable undo) {
        share(c, nav);
        Snack.saved(c, nav, text, undo, -1);
    }

    /** Deletes a note; one with a photo cannot come back, because the photo is gone. */
    private static void delete(final Context c, final Pages.Nav nav, final FoodLog.Entry e) {
        Food.change(c, e, null);
        said(c, nav, "Deleted from your food log.", e.said.equals(FoodLog.PHOTO) ? null : new Runnable() {
            @Override
            public void run() {
                Food.restore(c, e);
                said(c, nav, "It is back in your log.", null);
            }
        });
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
                        if (!((Activity) c).isDestroyed()) nav.reload();
                    }
                });
            }
        }).start();
        nav.redraw();
    }

    /** Write or dictate it, and add a photo when you like: one note. */
    static void write(Activity a, Pages.Nav nav) {
        app.openring.data.FoodPhotos.clear(a); // a photo that was taken but never logged
        write(a, nav, "");
    }

    /** One text field for both: the keyboard types, and its own microphone key takes speech for as long as it needs. */
    private static void write(final Activity a, final Pages.Nav nav, String words) {
        final LinearLayout row = Ui.hbox(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final EditText in = TrainPage.field(a, "Chicken burger and a flat white", words, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setSelection(in.length());
        final Runnable[] draw = new Runnable[1];
        draw[0] = new Runnable() {
            @Override
            public void run() {
                row.removeAllViews();
                android.graphics.Bitmap pic = app.openring.data.FoodPhotos.taken(a);
                final boolean have = pic != null;
                if (have) {
                    android.widget.ImageView v = picture(a, pic, 72);
                    row.addView(v);
                }
                TextView b = Ui.smallButton(a, have ? "Remove photo" : "Add a photo", COLOR);
                b.setTag(Sheet.CHOICE);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (have) {
                            app.openring.data.FoodPhotos.clear(a);
                            draw[0].run();
                        } else if (Prefs.of(a).demo()) {
                            row.addView(Ui.text(a, "  Not in the demo", 12, Ui.TEXT_3, Ui.REGULAR));
                        } else if (!shoot(a, in.getText().toString())) {
                            row.addView(Ui.text(a, "  No camera app could be opened", 12, Ui.TEXT_3, Ui.REGULAR));
                        }
                    }
                });
                row.addView(b);
            }
        };
        draw[0].run();
        refresh = draw[0];
        open = form(a, "Log food or drink", "Counted from now, unless you say a time like \u201cat 1pm\u201d.", in, true, "Log", row, new Typed() {
            @Override
            public boolean done(String text) {
                String said = FoodLog.clean(text);
                if (said.isEmpty() && app.openring.data.FoodPhotos.taken(a) == null || Cards.demo(a)) return false;
                save(a, nav, said);
                return true;
            }
        });
        open.setOwnerActivity(a);
        if (!words.isEmpty() || app.openring.data.FoodPhotos.taken(a) != null) ((Sheet.Held) open).unsaved(); // back from the camera
    }

    private static android.widget.ImageView picture(Context c, android.graphics.Bitmap pic, int dp) {
        android.widget.ImageView v = new android.widget.ImageView(c);
        v.setImageBitmap(pic);
        v.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        v.setBackground(Ui.rounded(Ui.TEXT_3, Ui.dp(c, 10)));
        v.setClipToOutline(true);
        v.setContentDescription("Photo of this food");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, dp), Ui.dp(c, dp));
        lp.rightMargin = Ui.dp(c, 12);
        v.setLayoutParams(lp);
        return v;
    }

    private interface Typed {
        /** False keeps the form open. */
        boolean done(String text);
    }

    private static void form(Context c, String title, String sub, String hint, int type, Typed then) {
        form(c, title, sub, TrainPage.field(c, hint, "", type), (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT, "Save", null, then);
    }

    private static Dialog form(Context c, String title, String sub, final EditText in, boolean words, String button, View extra, final Typed then) {
        LinearLayout box = Ui.vbox(c);
        TextView save = Ui.button(c, button, COLOR, true);
        if (words) box.addView(Sheet.head(c, title, sub, save), Ui.matchWrap());
        else {
            box.addView(Ui.h2(c, title));
            box.addView(Ui.text(c, sub, 13, Ui.TEXT_2, Ui.REGULAR));
        }
        box.addView(Ui.gap(c, 14));
        in.setContentDescription(title);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setHorizontallyScrolling(false); // a long note wraps, the keyboard keeps its Done key
        if (words) Sheet.big(in);
        else in.setMaxLines(6);
        box.addView(in, Ui.matchWrap());
        final Dictation ears = words ? new Dictation(c, in) : null;
        if (words) {
            box.addView(Ui.gap(c, 12));
            box.addView(ears, Ui.matchWrap());
        }
        if (extra != null) {
            box.addView(Ui.gap(c, 12));
            box.addView(extra, Ui.matchWrap());
        }
        if (!words) {
            box.addView(Ui.gap(c, 12));
            box.addView(save, Ui.matchWrap());
        }
        final Dialog d = Sheet.form(c, box);
        final Runnable go = new Runnable() {
            @Override
            public void run() {
                if (ears != null && ears.listening()) {
                    ears.stop(this);
                    return;
                }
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
        keyboard(d, in);
        return d;
    }

    /** Shows a sheet with the keyboard open and the cursor in this field. */
    static void keyboard(Dialog d, EditText in) {
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        d.show();
        in.requestFocus();
    }

    // ------------------------------------------------- page

    /** Today's total. {@code log}: with a button to log, where the floating button is not that already. */
    static View card(final Activity a, final Pages.Nav nav, List<FoodLog.Entry> all, boolean log) {
        LinearLayout card = Ui.card(a);
        card.addView(Ui.caption(a, "Food today"));
        card.addView(Ui.gap(a, 6));
        long from = Food.dayStart(0);
        double[] sum = FoodLog.sum(Food.eaten(a, all, false), from, Long.MAX_VALUE);
        int waiting = 0;
        for (FoodLog.Entry e : all) if (e.at >= from && !e.known()) waiting++;
        card.addView(Ui.text(a, sum == null ? (waiting > 0 ? "No estimate yet" : "Nothing logged yet") : "About " + FoodLog.span(sum[0], sum[1]) + " kcal", 20, Ui.TEXT, Ui.MEDIUM));
        if (waiting > 0) card.addView(Ui.text(a, waiting + (waiting == 1 ? " entry waits" : " entries wait") + " for an estimate from your Mac.", 12, Ui.TEXT_2, Ui.REGULAR));
        card.addView(Ui.gap(a, 12));
        if (log) {
            TextView write = Ui.button(a, "Log food or drink", COLOR, true);
            write.setContentDescription("Log food or drink, written, spoken or with a photo");
            write.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    write(a, nav);
                }
            });
            card.addView(write, Ui.matchWrap());
        }
        return card;
    }

    /** Entries that look like one meal logged more than once, each with a button to remove it. */
    private static View same(final Context c, final Pages.Nav nav, final List<FoodLog.Entry> group) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Same meal?"));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "These " + group.size() + " entries look alike", 18, Ui.TEXT, Ui.MEDIUM));
        double low = 0, high = 0;
        for (FoodLog.Entry e : group) {
            low += e.known() ? e.low : 0;
            high += e.known() ? e.high : 0;
        }
        card.addView(Ui.gap(c, 4));
        card.addView(Ui.body(c, "Together they count as " + FoodLog.span(low, high) + " kcal. Remove what is double."));
        card.addView(Ui.gap(c, 6));
        for (final FoodLog.Entry e : group) {
            LinearLayout row = Ui.hbox(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            LinearLayout words = Ui.vbox(c);
            words.addView(Ui.text(c, e.said.equals(FoodLog.PHOTO) && !e.foods.isEmpty() ? e.foods : e.said, 15, Ui.TEXT, Ui.REGULAR));
            words.addView(Ui.text(c, MainActivity.dateTitle(Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).toLocalDate()) + ", " + NorthStar.clock(Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60)
                    + (e.known() ? ", " + FoodLog.span(e.low, e.high) + " kcal" : ""), 12, Ui.TEXT_3, Ui.REGULAR));
            row.addView(words, Ui.weight(1));
            TextView remove = Ui.smallButton(c, "Remove", Ui.HEART);
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (Cards.demo(c)) return;
                    delete(c, nav, e);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(c, 12);
            row.addView(remove, lp);
            card.addView(row, Ui.matchWrap());
        }
        card.addView(Ui.gap(c, 8));
        TextView keep = Ui.button(c, "Keep them all", Ui.TEXT_2, false);
        keep.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Cards.demo(c)) return;
                Food.apart(c, group);
                said(c, nav, "Kept them all.", null);
            }
        });
        card.addView(keep, Ui.matchWrap());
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
            card.addView(Ui.text(c, m.what + (m.protein > 0 ? ", about " + m.protein + " g of protein and " + m.fibre + " g of fibre" : m.fibre > 0 ? ", about " + m.fibre + " g of fibre" : "") + ".", 13, Ui.TEXT_2, Ui.REGULAR));
            card.addView(Ui.text(c, m.done ? "Logged" : "For example " + m.ideas, 12, m.done ? COLOR : Ui.TEXT_3, Ui.REGULAR));
        }
        card.addView(Ui.gap(c, 14));
        int[] p = f.protein();
        card.addView(Ui.text(c, (p == null ? "Log your weight on the Body page to see how much protein fits you." : "About " + p[0] + " g of protein over the day fits your weight of " + p[1] + " kg and your strength training.")
                + (Prefs.of(c).lowBp() ? " You tend to have low blood pressure, so smaller meals more often may suit you better than big ones." : "") + " Times follow your sleep, bedtime goal and training days. This is general advice for healthy adults. With a medical condition, an allergy or a diet from your doctor, follow that instead.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    /** Deficit or excess, and the habits to watch, inside the page's North Star. */
    static View eating(Context c, app.openring.core.analysis.Eating.Summary s) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.divider(c));
        box.addView(Ui.text(c, "Calories this week", 13, Ui.TEXT, Ui.MEDIUM));
        box.addView(Ui.gap(c, 4));
        box.addView(Ui.text(c, s.title, 17, Ui.TEXT, Ui.MEDIUM));
        box.addView(Ui.gap(c, 4));
        box.addView(Ui.body(c, s.why));
        box.addView(Ui.gap(c, 6));
        box.addView(Ui.body(c, s.todo));
        box.addView(Ui.gap(c, 14));
        box.addView(Ui.text(c, "Habits to watch", 13, Ui.TEXT, Ui.MEDIUM));
        for (String h : s.habits) box.addView(Cards.bullet(c, h, COLOR), Ui.matchWrap());
        return box;
    }

    /** Fibre of one day against the target, and today a hint for the rest. */
    private static View fibre(Context c, double grams, boolean today, int goal) {
        double now = Double.isNaN(grams) ? 0 : grams, left = goal - now;
        LinearLayout card = Ui.card(c);
        card.addView(Ui.stat(c, today ? "Fibre today" : "Fibre", String.valueOf(Math.round(now)), "of " + goal + " g, roughly", 0));
        card.addView(Ui.gap(c, 10));
        android.widget.ProgressBar bar = new android.widget.ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(goal);
        bar.setProgress((int) Math.min(goal, Math.round(now)));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(FIBRE));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT_3));
        bar.setContentDescription("Fibre");
        card.addView(bar, Ui.sized(c, -1, 8));
        if (today) {
            card.addView(Ui.gap(c, 10));
            card.addView(Ui.body(c, left >= 1 ? "About " + Math.round(left) + " g to go. That is roughly " + NorthStar.fibreIdea(left) + "." : "Target reached. Keep drinking water with it."));
        }
        return card;
    }

    private static void fibreWeeks(Context c, LinearLayout root, List<FoodLog.Entry> all, app.openring.data.Facts facts) {
        double[] about = facts.fibreAverage(c), days = new double[14];
        String[] labels = new String[14];
        LocalDate today = Instant.ofEpochSecond(Food.dayStart(0)).atZone(ZoneId.systemDefault()).toLocalDate();
        for (int i = 0; i < 14; i++) {
            int back = 13 - i;
            double g = FoodLog.fibre(all, Food.dayStart(back), back == 0 ? Long.MAX_VALUE : Food.dayStart(back - 1));
            days[i] = Double.isNaN(g) ? 0 : g;
            labels[i] = String.valueOf(today.minusDays(back).getDayOfMonth());
        }
        root.addView(Pages.chartCard(c, "Last 14 days, g of fibre", new Charts.BarChart(c, days, labels, FIBRE).target((int) about[1]),
                (Double.isNaN(about[0]) ? "" : "Your complete days average " + Math.round(about[0]) + " g. ") + "Raise it by about 5 g a day each week, with plenty of water. Grams are estimates, like the calories."));
    }

    private static int milk(List<FoodLog.Entry> all, String[] d) {
        return app.openring.core.analysis.CaffeineLog.milk(all, Long.parseLong(d[0]), Integer.parseInt(d[1]), d[2]);
    }

    /** A drink of the caffeine log between the meals, with the calories of its milk. For one named in a food note only the milk. */
    private static View drink(Context c, final Pages.Nav nav, String[] d, int milk) {
        boolean noted = d[2].endsWith(app.openring.core.analysis.CaffeineLog.FROM_FOOD);
        String with = app.openring.core.analysis.CaffeineLog.MILK;
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        row.setBackground(Ui.touch(c, 10));
        LinearLayout words = Ui.vbox(c);
        words.addView(Ui.text(c, noted ? with : d[2], 15, Ui.TEXT, Ui.REGULAR));
        words.addView(Ui.text(c, Instant.ofEpochSecond(Long.parseLong(d[0])).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
                + (noted ? ", with your double espresso" : milk > 0 ? ", with " + with.toLowerCase(Locale.US) + ", " + d[1] + " mg of caffeine" : ", from your caffeine log"), 12, Ui.TEXT_3, Ui.REGULAR));
        row.addView(words, Ui.weight(1));
        TextView mg = Ui.text(c, milk > 0 ? milk + " kcal" : d[1] + " mg", 14, milk > 0 ? COLOR : Pages.CAFFEINE_COLOR, Ui.REGULAR);
        mg.setPadding(Ui.dp(c, 12), 0, 0, 0);
        row.addView(mg);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nav.go(Pages.CAFFEINE);
            }
        });
        return row;
    }

    /** The day of food that a date on the page stands for: days start at 4 am. */
    private static int back(LocalDate date) {
        return (int) Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(date, Instant.ofEpochSecond(Food.dayStart(0)).atZone(ZoneId.systemDefault()).toLocalDate()));
    }

    static boolean isToday(LocalDate date) {
        return back(date) == 0;
    }

    /** One day at a time. The last two weeks are behind a button. */
    static View build(final Activity a, Pages.Nav nav, final app.openring.data.Facts facts, LocalDate date) {
        LinearLayout root = Ui.vbox(a);
        final List<FoodLog.Entry> all = Food.entries(a);
        int back = back(date);
        boolean today = back == 0;
        long from = Food.dayStart(back), to = today ? Long.MAX_VALUE : Food.dayStart(back - 1);
        List<FoodLog.Entry> mine = new ArrayList<FoodLog.Entry>();
        mine.addAll(within(all, from, to));
        for (List<FoodLog.Entry> g : Food.repeats(a, all)) if (g.get(0).at >= from && g.get(0).at < to) root.addView(same(a, nav, g));
        if (today) root.addView(card(a, nav, all, false));
        root.addView(entries(a, nav, all, mine, from, to, today));
        if (!today && !mine.isEmpty() && facts != null) root.addView(went(a, mine, within(Food.eaten(a, all, false), from, to), facts));
        if (facts != null && (today || !mine.isEmpty())) root.addView(fibre(a, FoodLog.fibre(all, from, to), today, (int) facts.fibreAverage(a)[1]));
        if (today) {
            if (facts != null) root.addView(menu(a, facts));
            if (Prefs.of(a).demo() || Prefs.of(a).syncDir() != null) root.addView(received(a, nav, all));
            else {
                LinearLayout hint = Ui.card(a);
                hint.addView(Ui.body(a, "Your notes are only on this phone. Choose a sync folder in Settings to copy them to Healthbase on your computer, which also works out the calories."));
                root.addView(hint);
            }
        }
        TextView weeks = Ui.button(a, "Last 14 days", COLOR, false);
        weeks.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                LinearLayout box = Ui.vbox(a);
                calories(a, box, Food.eaten(a, all, false));
                if (facts != null) fibreWeeks(a, box, all, facts);
                Sheet.form(a, box).show();
            }
        });
        root.addView(weeks, Ui.matchWrap());
        root.addView(Ui.gap(a, 16));
        return root;
    }

    private static List<FoodLog.Entry> within(List<FoodLog.Entry> all, long from, long to) {
        List<FoodLog.Entry> out = new ArrayList<FoodLog.Entry>();
        for (FoodLog.Entry e : all) if (e.at >= from && e.at < to) out.add(e);
        return out;
    }

    /** How an earlier day went, from its own meals. */
    private static View went(Context c, List<FoodLog.Entry> mine, List<FoodLog.Entry> eaten, app.openring.data.Facts facts) {
        List<double[]> meals = new ArrayList<double[]>();
        for (FoodLog.Entry e : eaten) meals.add(new double[] {Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60, e.known() ? (e.low + e.high) / 2 : Double.NaN});
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "How this day went"));
        card.addView(Ui.gap(c, 4));
        for (String x : facts.foodDay(meals, FoodLog.fibre(mine, 0, Long.MAX_VALUE))) card.addView(Cards.bullet(c, x, COLOR), Ui.matchWrap());
        return card;
    }

    private static void calories(Context a, LinearLayout root, List<FoodLog.Entry> all) {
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
    }

    /** What was eaten and drunk that day, newest first. */
    private static View entries(Activity a, Pages.Nav nav, List<FoodLog.Entry> all, List<FoodLog.Entry> mine, long from, long to, boolean today) {
        LinearLayout list = Ui.card(a);
        list.addView(Ui.caption(a, "Entries"));
        if (!today) {
            double[] sum = FoodLog.sum(Food.eaten(a, all, true), from, to);
            list.addView(Ui.gap(a, 6));
            list.addView(Ui.text(a, sum == null ? mine.isEmpty() ? "Nothing logged on this day" : "No estimate yet" : "About " + FoodLog.span(sum[0], sum[1]) + " kcal", 20, Ui.TEXT, Ui.MEDIUM));
        }
        java.util.Set<String> waits = Food.received(a).waiting;
        List<String[]> drinks = new ArrayList<String[]>(); // newest first, like the notes; those named in a note are there already
        for (String[] d : app.openring.data.Caffeine.recent(a, 200)) {
            long at = Long.parseLong(d[0]);
            if ((!d[2].endsWith(app.openring.core.analysis.CaffeineLog.FROM_FOOD) || milk(all, d) > 0) && at >= from && at < to) drinks.add(d);
        }
        int next = 0;
        for (int i = 0; i < mine.size() || next < drinks.size(); ) {
            boolean cup = i >= mine.size() || next < drinks.size() && Long.parseLong(drinks.get(next)[0]) > mine.get(i).at;
            if (cup) list.addView(drink(a, nav, drinks.get(next), milk(all, drinks.get(next++))), Ui.matchWrap());
            else {
                FoodLog.Entry e = mine.get(i++);
                list.addView(line(a, nav, e, waits.contains(e.id)), Ui.matchWrap());
            }
        }
        if (mine.isEmpty() && drinks.isEmpty() && today) list.addView(Ui.body(a, "Nothing logged yet. Take a photo of your food, or say or type it in your own words."));
        if (!mine.isEmpty()) {
            list.addView(Ui.gap(a, 10));
            list.addView(Ui.text(a, "Calories are rough: portions are a guess. Tap an entry to change its time, type in the calories yourself or delete it.", 12, Ui.TEXT_3, Ui.REGULAR));
        }
        return list;
    }

    private static boolean how;

    /** Did everything reach the computer? While something waits the answer is looked up again every few seconds. */
    private static View received(final Activity a, final Pages.Nav nav, List<FoodLog.Entry> all) {
        final Receipts.Food f = Food.received(a);
        final LinearLayout card = Ui.card(a);
        card.addView(Ui.caption(a, "Copy on your computer"));
        card.addView(Ui.gap(a, 6));
        card.addView(Ui.text(a, (f.safe() ? "\u2713 " : "") + f.title(all.size()), 17, f.safe() ? FIBRE : Ui.TEXT, Ui.MEDIUM));
        if (f.at > 0) card.addView(Ui.text(a, "Confirmed " + AutoExport.when(f.at), 13, Ui.TEXT_2, Ui.REGULAR));
        card.addView(Ui.gap(a, 4));
        card.addView(Ui.body(a, f.text(System.currentTimeMillis() / 1000)));
        if (how) {
            card.addView(Ui.gap(a, 8));
            String[] steps = {"What you log is saved on this phone first, also without internet.", "It is written to the sync folder at once, and Syncthing copies that to your computer within seconds when both are on.",
                    "Healthbase looks there every 15 seconds, adds what is new and sends a receipt back.", "Only that receipt puts the tick here. Usually that takes less than a minute.", "Your entries stay on this phone too, so there are always two copies."};
            for (int i = 0; i < steps.length; i++) {
                TextView t = Ui.text(a, (i + 1) + ". " + steps[i], 13, Ui.TEXT_2, Ui.REGULAR);
                t.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
                card.addView(t);
            }
        }
        card.addView(Ui.gap(a, 10));
        LinearLayout row = Ui.hbox(a);
        TextView check = Ui.smallButton(a, f.safe() ? "Check now" : "Send now", COLOR), more = Ui.smallButton(a, how ? "Hide how it works" : "How it works", Ui.TEXT_2);
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!Cards.demo(a)) look(a, nav, true);
            }
        });
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                how = !how;
                nav.redraw();
            }
        });
        row.addView(check);
        row.addView(Ui.gap(a, 0), new LinearLayout.LayoutParams(Ui.dp(a, 8), 1));
        row.addView(more);
        card.addView(row);
        boolean demo = Prefs.of(a).demo();
        if (!f.safe() && !demo) app.openring.data.Syncthing.waiting(a);
        if (!f.safe() && !demo && f.since < System.currentTimeMillis() / 1000 - 180 && app.openring.data.Syncthing.installed(a)) {
            card.addView(Ui.gap(a, 12));
            card.addView(Ui.text(a, "Still waiting? Syncthing on this phone is probably asleep. Opening it sends everything. So that Healthbase can wake it by itself, turn on Service Control by Broadcast there once, under Settings, Experimental.", 13, Ui.TEXT_2, Ui.REGULAR));
            card.addView(Ui.gap(a, 8));
            TextView wake = Ui.smallButton(a, "Open Syncthing", COLOR);
            wake.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    app.openring.data.Syncthing.open(a);
                }
            });
            card.addView(wake, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        if (!f.safe()) card.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!card.isAttachedToWindow() || !a.hasWindowFocus()) {
                    if (card.isAttachedToWindow()) card.postDelayed(this, 8000);
                    return;
                }
                look(a, nav, false);
                card.postDelayed(this, 8000);
            }
        }, 8000);
        return card;
    }

    /** Writes what is new to the folder and reads the computer's answer. */
    private static void look(final Activity a, final Pages.Nav nav, final boolean asked) {
        final int before = Food.received(a).waiting.size();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String err = asked ? AutoExport.send(a) : null;
                Food.take(a);
                final Receipts.Food f = Food.received(a);
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isDestroyed()) return;
                        if (err != null) Snack.show(a, Snack.ERROR, "The sync folder could not be written. Choose it again in Settings.");
                        else if (asked) Snack.show(a, f.safe() ? Snack.OK : Snack.INFO, f.safe() ? "Everything is on your computer." : "Sent. This page keeps looking for the answer.");
                        if (asked || f.safe() || f.waiting.size() != before) nav.reload();
                    }
                });
            }
        }).start();
    }

    private static View line(final Context c, final Pages.Nav nav, final FoodLog.Entry e, boolean waits) {
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
        row.setBackground(Ui.touch(c, 10));
        android.graphics.Bitmap pic = app.openring.data.FoodPhotos.small(c, e.id);
        if (pic != null) {
            row.addView(picture(c, pic, 52));
        }
        boolean named = e.said.equals(FoodLog.PHOTO) && !e.foods.isEmpty(); // a photo is called what is on it
        LinearLayout words = Ui.vbox(c);
        words.addView(Ui.text(c, named ? e.foods : e.said, 15, Ui.TEXT, Ui.REGULAR));
        String time = Instant.ofEpochSecond(e.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()));
        words.addView(Ui.text(c, time + ", " + (named ? "from your photo" : e.known() ? e.foods.isEmpty() ? "your number" : e.foods : e.problem.isEmpty() ? "waiting for your Mac" : e.problem), 12, Ui.TEXT_3, Ui.REGULAR));
        if (waits) words.addView(Ui.text(c, "Saved here, not on your computer yet", 12, COLOR, Ui.REGULAR));
        row.addView(words, Ui.weight(1));
        TextView kcal = Ui.text(c, e.known() ? FoodLog.span(e.low, e.high) + " kcal" + (e.fibre >= 1 ? "\n" + Math.round(e.fibre) + " g fibre" : "") : "", 14, Ui.TEXT_2, Ui.REGULAR);
        kcal.setPadding(Ui.dp(c, 12), 0, 0, 0);
        kcal.setGravity(Gravity.END);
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
                            Snack.show(c, Snack.WARN, "That is still to come. Pick an earlier time.");
                            return;
                        }
                        final long was = e.at;
                        Food.move(c, e, eaten);
                        said(c, nav, "Moved to " + d.atTime(m / 60, m % 60).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.getDefault())) + ".", new Runnable() {
                            @Override
                            public void run() {
                                Food.move(c, e, was);
                                said(c, nav, "Moved back.", null);
                            }
                        });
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
                            Snack.show(c, Snack.WARN, "Type a number from 0 to 10000.");
                            return false;
                        }
                        Food.change(c, e, Integer.valueOf(text));
                        said(c, nav, "Saved: " + text + " kcal.", null);
                        return true;
                    }
                });
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Delete", null, null, new Runnable() {
            @Override
            public void run() {
                delete(c, nav, e);
            }
        }));
        Sheet.pick(c, e.said, null, items, false);
    }
}
