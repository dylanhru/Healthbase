package app.openring.ui;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.openring.R;
import app.openring.core.analysis.NorthStar;
import app.openring.core.analysis.TS;
import app.openring.core.training.Training;
import app.openring.data.AutoExport;
import app.openring.data.Photos;
import app.openring.data.Undo;
import app.openring.data.Workouts;

/** Skill goals, what to train next, calendar and progress. The workout with its warm-up and the exercise library are views of their own. */
final class TrainPage {
    private TrainPage() {}

    static final int COLOR = Ui.GOOD;
    /** Lifts with their own progress tile. */
    private static final String[] KEY_LIFTS = {"pullup", "dip", "pseudo", "pike", "lsit", "squat", "rdl", "frontlever"};
    /** The session picked by hand, null for the suggested one. */
    private static String picked;

    /** Numbers changed but not saved yet, so they survive when the page is drawn again. */
    private static final Map<String, String> DRAFTS = new HashMap<String, String>();
    /** Rows of the warm-up that show their drills. */
    private static final Set<String> OPEN = new java.util.HashSet<String>();
    /** Month opened in the history, null for this month. */
    private static YearMonth month;
    /** The day of the open workout: null for today, else one that is over or one that is planned. */
    private static LocalDate on;
    static final String WARM = "warm", EXERCISES = "exercises";

    /** The page itself, the workout, or the exercise library. */
    static final int MAIN = 0, WORKOUT = 1, LIBRARY = 2;
    private static int view = MAIN;
    private static boolean opening;

    /** Opens a view of this page from its top. */
    private static void open(Pages.Nav nav, int which) {
        view = which;
        opening = true;
        nav.go(Pages.TRAIN);
    }

    /** Every tap on a tab leads to the page itself; only {@link #open} leads to a view. */
    static void entered() {
        if (!opening) {
            view = MAIN;
            if (on != null) picked = null;
            on = null;
        }
        opening = false;
    }

    /** What is open here, for the back and forward arrows. */
    static Object[] state() {
        return new Object[] {view, on, picked};
    }

    static void restore(Object[] s) {
        view = (Integer) s[0];
        on = (LocalDate) s[1];
        picked = (String) s[2];
    }

    /** For the screen test: {@code day} opens the workout of that day. */
    static void show(int which, LocalDate day) {
        view = which;
        on = day;
        picked = null;
    }

    /** The open view's name for the header, null for the page itself. */
    static String title() {
        if (view == LIBRARY) return "Exercise library";
        if (view != WORKOUT) return null;
        LocalDate d = day();
        return d.equals(LocalDate.now()) ? "Workout today" : (d.isAfter(LocalDate.now()) ? "Plan, " : "Workout, ") + d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()));
    }

    private static LocalDate day() {
        return on == null ? LocalDate.now() : on;
    }

    private static String longDay(LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()));
    }

    /** Opens the workout of a day: today's, one that is over, or the plan for a day to come. */
    private static void open(Pages.Nav nav, LocalDate d, String session) {
        on = d.equals(LocalDate.now()) ? null : d;
        picked = session;
        open(nav, WORKOUT);
    }

    /** One place in the footer of a page inside Train: it runs something, or scrolls to the part with a tag. */
    static final class Act {
        final int icon, color;
        final String label, tag;
        final Runnable run;

        Act(int icon, String label, int color, String tag, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.color = color;
            this.tag = tag;
            this.run = run;
        }
    }

    /** The footer of an open workout or the library holds only what belongs to it; null on the page itself. */
    static List<Act> footer(final Context c, final DayData d, final Pages.Nav nav) {
        if (view == MAIN) return null;
        List<Act> out = new ArrayList<Act>();
        out.add(new Act(R.drawable.ic_back, "Back", Ui.TEXT, null, new Runnable() {
            @Override
            public void run() {
                back(nav);
            }
        }));
        if (view == LIBRARY) {
            out.add(new Act(R.drawable.ic_train, "Exercises", COLOR, EXERCISES, null));
            out.add(new Act(R.drawable.ic_activity, "Warm-up", Ui.ACTIVE, WARM, null));
            return out;
        }
        final LocalDate day = day(), today = LocalDate.now();
        final String session = session(c, d);
        if (day.isAfter(today)) {
            out.add(new Act(R.drawable.ic_train, "Exercises", COLOR, EXERCISES, null));
            return out;
        }
        if (day.equals(today)) {
            out.add(new Act(R.drawable.ic_activity, "Warm-up", Ui.ACTIVE, WARM, null));
            out.add(new Act(R.drawable.ic_train, "Exercises", COLOR, EXERCISES, null));
        }
        if (day.isBefore(today) && logged(d.workouts, day, session).isEmpty()) return out;
        out.add(new Act(R.drawable.ic_edit, "Edit", Ui.SLEEP, null, new Runnable() {
            @Override
            public void run() {
                edit(c, nav, d.workouts, day, session);
            }
        }));
        if (day.isBefore(today)) {
            out.add(new Act(R.drawable.ic_delete, "Delete", Ui.HEART, null, new Runnable() {
                @Override
                public void run() {
                    deleteAll(c, nav, logged(d.workouts, day, session), day, session);
                }
            }));
        }
        return out;
    }

    /** The one main action of the open page, for the button above the footer. */
    static Act main(final Context c, final DayData d, final Pages.Nav nav) {
        if (view == LIBRARY) return null;
        final LocalDate day = day();
        final String session = session(c, d);
        if (view == MAIN || day.isAfter(LocalDate.now())) {
            return new Act(R.drawable.ic_play, view == MAIN ? "Start workout" : "Do it today", COLOR, null, new Runnable() {
                @Override
                public void run() {
                    open(nav, LocalDate.now(), session);
                }
            });
        }
        return new Act(R.drawable.ic_add, "Add exercise", COLOR, null, new Runnable() {
            @Override
            public void run() {
                add(c, nav, d.workouts, day, session);
            }
        });
    }

    /** What can be done with a day of the calendar. Nothing is kept for a day until an exercise is logged on it. */
    private static void dayActions(final Context c, final Pages.Nav nav, List<Training.Entry> log, final Training.Goal g, final LocalDate d, final String soon) {
        final boolean ahead = d.isAfter(LocalDate.now());
        List<Sheet.Item> items = new ArrayList<Sheet.Item>(), gone = new ArrayList<Sheet.Item>();
        Set<String> done = new java.util.LinkedHashSet<String>();
        for (Training.Entry e : logged(log, d, null)) done.add(e.session);
        for (final String s : done) {
            final List<Training.Entry> w = logged(log, d, s);
            items.add(new Sheet.Item(R.drawable.ic_train, COLOR, "Open " + Training.sessionName(s), w.size() + (w.size() == 1 ? " exercise" : " exercises") + " logged", null, new Runnable() {
                @Override
                public void run() {
                    open(nav, d, s);
                }
            }));
            gone.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Delete " + Training.sessionName(s), null, null, new Runnable() {
                @Override
                public void run() {
                    deleteAll(c, nav, w, d, s);
                }
            }));
        }
        if (soon != null && !done.contains(soon)) {
            items.add(new Sheet.Item(R.drawable.ic_play, COLOR, "Open " + Training.sessionName(soon), "Suggested for this day", null, new Runnable() {
                @Override
                public void run() {
                    open(nav, d, soon);
                }
            }));
        }
        items.add(new Sheet.Item(R.drawable.ic_add, Ui.OXY, ahead ? "Look at another workout" : "New workout", ahead ? "You can log it on the day itself" : "Choose what you trained", null, new Runnable() {
            @Override
            public void run() {
                List<Sheet.Item> all = new ArrayList<Sheet.Item>();
                for (final String[] s : Training.sessions()) {
                    all.add(new Sheet.Item(R.drawable.ic_train, COLOR, s[1], Training.helps(g, s[0]), null, new Runnable() {
                        @Override
                        public void run() {
                            open(nav, d, s[0]);
                        }
                    }));
                }
                Sheet.pick(c, "Choose a workout", longDay(d), all, true);
            }
        }));
        if (d.equals(LocalDate.now())) {
            final boolean marked = app.openring.data.Facts.rests(c);
            items.add(new Sheet.Item(marked ? R.drawable.ic_train : R.drawable.ic_sleep, marked ? COLOR : Ui.SLEEP, Cards.markLabel(true, marked), marked ? null : "The next workout moves to your next training day", null, new Runnable() {
                @Override
                public void run() {
                    Cards.mark(c, nav, true, !marked);
                }
            }));
        }
        items.addAll(gone);
        Sheet.pick(c, longDay(d), d.equals(LocalDate.now()) ? "Today" : done.isEmpty() ? ahead ? "Still to come" : "Nothing logged" : null, items, false);
    }

    /** The session of the open workout: the picked one, else the day's first, else the suggested one. */
    private static String session(Context c, DayData d) {
        if (picked != null) return picked;
        if (on != null) for (Training.Entry e : d.workouts) if (Training.day(e, ZoneId.systemDefault()).equals(on)) return e.session;
        return plan(c, d).session;
    }

    /** What was logged on a day, for one session or (null) all of them. */
    private static List<Training.Entry> logged(List<Training.Entry> log, LocalDate day, String session) {
        List<Training.Entry> out = new ArrayList<Training.Entry>();
        for (Training.Entry e : log) if ((session == null || e.session.equals(session)) && Training.day(e, ZoneId.systemDefault()).equals(day)) out.add(e);
        return out;
    }

    /** Back from a view to the page; false when the page itself is open. */
    static boolean back(Pages.Nav nav) {
        if (view == MAIN) return false;
        if (on != null) picked = null;
        on = null;
        open(nav, MAIN);
        return true;
    }

    static View build(final Context c, DayData d, final Pages.Nav nav) {
        LinearLayout root = Ui.vbox(c);
        root.setFocusableInTouchMode(true); // the keyboard waits until a number is tapped
        List<Training.Entry> log = d.workouts;
        Training.Goal g = Workouts.goal(c);
        if (view != MAIN) {
            LocalDate day = day(), today = LocalDate.now();
            if (view == LIBRARY) {
                root.addView(tagged(library(c, nav), EXERCISES));
                root.addView(tagged(drills(c), WARM));
            } else if (day.isBefore(today)) {
                past(c, root, nav, log, day, session(c, d));
            } else if (day.isAfter(today)) {
                planned(c, root, nav, log, g, day, session(c, d));
            } else {
                String show = session(c, d);
                if (app.openring.data.Prefs.of(c).lowBp()) root.addView(careful(c));
                root.addView(sessions(c, nav, log, show));
                root.addView(tagged(warmup(c, nav, show), WARM));
                root.addView(tagged(workout(c, nav, log, g, show, false), EXERCISES));
            }
            return root;
        }
        Map<String, Integer> best = Training.bests(log, Long.MAX_VALUE);
        Training.Plan p = plan(c, d);
        root.addView(goals(c, nav, g, best));
        root.addView(star(c, nav, p));
        root.addView(history(c, nav, log, g, p, d.facts == null ? null : d.facts.gym));
        root.addView(goal(c, nav, g, best));
        root.addView(steps(c, nav, g, best));
        progress(c, root, log, g);
        LinearLayout lib = Ui.card(c);
        lib.addView(Ui.h2(c, "Exercise library \u203a"));
        lib.addView(Ui.body(c, Training.all().size() + " exercises and " + Training.drills().size() + " warm-up drills with form cues and videos"));
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(nav, LIBRARY);
            }
        });
        root.addView(lib);
        return root;
    }

    private static View careful(Context c) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Low blood pressure"));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.body(c, "Drink a glass or two of water and have a small snack before you start. Breathe out on every effort and keep breathing in holds. Come down from handstands slowly, kneel for a moment, and sit before you stand up from the floor."));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "Stop if you feel dizzy. See your doctor if you are dizzy often or have fainted. Fainting during exercise, or with chest pain or a racing heart, is an emergency.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    private static View tagged(View v, String tag) {
        v.setTag(tag);
        return v;
    }

    /** What to train next for the picked goal, from the log and last night. */
    static Training.Plan plan(Context c, DayData d) {
        return Training.recommend(d.workouts, LocalDate.now(), Workouts.goal(c), d.facts != null && d.facts.tired, d.facts == null ? null : d.facts.gym,
                java.time.LocalTime.now().toSecondOfDay() / 60, ZoneId.systemDefault(), app.openring.data.Facts.rests(c));
    }

    private static void start(Pages.Nav nav, String session) {
        open(nav, LocalDate.now(), session);
    }

    private static View star(Context c, final Pages.Nav nav, final Training.Plan p) {
        String name = Training.sessionName(p.session);
        TextView go = Ui.button(c, p.state == Training.Plan.GO ? "Start " + name : p.state == Training.Plan.LIGHT ? "Do " + name + " instead" : "See today's workout", COLOR, p.state == Training.Plan.GO);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                start(nav, p.session);
            }
        });
        LinearLayout both = Ui.vbox(c);
        both.addView(go, Ui.matchWrap());
        if (p.state == Training.Plan.GO || p.skipped) {
            both.addView(Ui.gap(c, 10));
            both.addView(Cards.markButton(c, nav, true), Ui.matchWrap());
        }
        return Cards.north(c, new NorthStar.Star(p.goal, p.why, p.week, 0), p.week, COLOR, both);
    }

    /** The photo from the Mac, else the drawing. A tap opens it full screen, with the other pictures of {@code set}. */
    private static View picture(final Context c, final Training.Exercise x, final int n, int color, boolean large, final List<Gallery.Shot> set) {
        Bitmap b = Photos.get(c, x.id, n, large);
        View v = b == null ? new Figure(c, x.figure, color) : photo(c, b, ImageView.ScaleType.FIT_CENTER);
        return opens(v, x.name, x.id, n, set);
    }

    private static View opens(View v, String name, final String id, final int n, final List<Gallery.Shot> set) {
        v.setContentDescription("Open photo: " + name);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Gallery.open(v.getContext(), set, id, n);
            }
        });
        return v;
    }

    /** The pictures of exercises for the gallery: start and end, or the drawing that holds both. */
    private static List<Gallery.Shot> shots(Context c, List<Training.Exercise> xs) {
        List<Gallery.Shot> out = new ArrayList<Gallery.Shot>();
        for (final Training.Exercise x : xs) {
            StringBuilder cues = new StringBuilder();
            for (String cue : x.cues) cues.append(cues.length() == 0 ? "" : " ").append(cue);
            for (int n = 1; n <= x.photos; n++) {
                if (Photos.get(c, x.id, n, false) == null) continue;
                out.add(new Gallery.Shot(x.id, n, x.name + (x.photos == 1 ? "" : n == 1 ? ", start" : ", end"), cues.toString(), null, watch(c, x.video, x.start)));
            }
            if (out.isEmpty() || !out.get(out.size() - 1).id.equals(x.id)) out.add(new Gallery.Shot(x.id, 0, x.name, cues.toString(), x.figure, watch(c, x.video, x.start)));
        }
        return out;
    }

    private static List<Gallery.Shot> drillShots(Context c, List<Training.Drill> ds) {
        List<Gallery.Shot> out = new ArrayList<Gallery.Shot>();
        for (Training.Drill d : ds) {
            if (Photos.get(c, d.id, 1, false) != null) out.add(new Gallery.Shot(d.id, 1, d.name, d.amount + ". " + d.cue, null, watch(c, d.video, d.start)));
        }
        return out;
    }

    private static Runnable watch(final Context c, final String video, final int start) {
        return new Runnable() {
            @Override
            public void run() {
                openVideo(c, Training.videoUrl(video, start));
            }
        };
    }

    /** The line above the rows of one place in the gym. */
    private static View area(Context c, String name) {
        TextView t = Ui.text(c, name, 13, COLOR, Ui.MEDIUM);
        t.setPadding(0, Ui.dp(c, 18), 0, 0);
        return t;
    }

    private static String unit(Training.Exercise x, int n) {
        return x.hold ? "s" : n == 1 ? "rep" : "reps";
    }

    private static HorizontalScrollView chips(Context c, List<TextView> chips) {
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.hbox(c);
        for (TextView chip : chips) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dp(c, 8), 0);
            row.addView(chip, lp);
        }
        sv.addView(row);
        return sv;
    }

    private static View goals(final Context c, final Pages.Nav nav, Training.Goal on, Map<String, Integer> best) {
        List<TextView> chips = new ArrayList<TextView>();
        for (final Training.Goal g : Training.goals()) {
            TextView chip = Ui.smallButton(c, g.name + "  " + Math.round(Training.progress(g, best)) + "%", g == on ? COLOR : Ui.TEXT_3);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Workouts.setGoal(c, g.id);
                    AutoExport.logsSoon(c);
                    nav.redraw();
                }
            });
            chips.add(chip);
        }
        View sv = chips(c, chips);
        sv.setPadding(0, 0, 0, Ui.dp(c, 12));
        return sv;
    }

    private static View goal(final Context c, final Pages.Nav nav, Training.Goal g, Map<String, Integer> best) {
        LinearLayout card = Ui.card(c);
        int step = Training.currentStep(g, best), n = g.steps.length;
        final Training.Step s = g.steps[Math.min(step, n - 1)];
        card.addView(Ui.caption(c, "My goal"));
        card.addView(Ui.h1(c, g.name));
        card.addView(Ui.gap(c, 8));
        card.addView(picture(c, g.photo, g.photo.photos, COLOR, true, shots(c, java.util.Collections.singletonList(g.photo))), Ui.sized(c, -1, 190));
        LinearLayout pct = Ui.hbox(c);
        pct.setGravity(Gravity.BOTTOM);
        TextView num = Ui.text(c, String.valueOf(Math.round(Training.progress(g, best))), 52, Ui.TEXT, Ui.LIGHT);
        pct.addView(num);
        TextView word = Ui.text(c, "% of the way to the goal", 14, Ui.TEXT_2, Ui.REGULAR);
        word.setPadding(Ui.dp(c, 4), 0, 0, Ui.dp(c, 10));
        pct.addView(word);
        card.addView(pct);
        card.addView(new Ui.Bar(c, Training.progress(g, best) / 100, COLOR), Ui.sized(c, -1, 8));
        card.addView(Ui.gap(c, 8));
        card.addView(Ui.text(c, "An estimate that compares your best holds with the full goal. It is not today\u2019s workout: finishing a session does not raise it, a longer or harder hold does. Expect months to years.", 12, Ui.TEXT_3, Ui.REGULAR));
        card.addView(Ui.gap(c, 10));
        card.addView(Ui.h2(c, step == n ? "Goal reached" : "Step " + (step + 1) + " of " + n + ": " + s.x.name));
        int have = Training.best(best, s.x.id);
        String want = s.target + " " + unit(s.x, s.target);
        card.addView(Ui.body(c, step == n ? g.reached
                : have > 0 ? "Your best is " + have + " " + unit(s.x, have) + ". Reach " + want + " for the next step."
                : "Test your best clean set and log it. " + want + " brings you to the next step."));
        card.addView(Ui.gap(c, 12));
        TextView b = Ui.button(c, s.x.hold ? "Time and log a best" : "Log a best", COLOR, false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exercise(c, nav, s.x, true);
            }
        });
        card.addView(b, Ui.matchWrap());
        return card;
    }

    /** Which session to do. */
    private static View sessions(final Context c, final Pages.Nav nav, List<Training.Entry> log, String show) {
        LinearLayout card = Ui.card(c);
        int days = (int) Training.daysPerWeek(log, LocalDate.now(), ZoneId.systemDefault(), 1)[0];
        card.addView(Ui.caption(c, "Today's workout, " + days + (days == 1 ? " day" : " days") + " trained this week"));
        card.addView(Ui.h1(c, longDay(LocalDate.now())));
        card.addView(Ui.gap(c, 10));
        // the name of the open session; a tap lists the others
        TextView which = Ui.button(c, Training.sessionName(show) + "  \u25be", COLOR, false);
        which.setContentDescription(Training.sessionName(show) + ", choose another workout");
        which.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<Sheet.Item> all = new ArrayList<Sheet.Item>();
                Training.Goal g = Workouts.goal(c);
                for (final String[] s : Training.sessions()) {
                    all.add(new Sheet.Item(R.drawable.ic_train, COLOR, s[1], Training.helps(g, s[0]), null, new Runnable() {
                        @Override
                        public void run() {
                            picked = s[0];
                            nav.redraw();
                        }
                    }));
                }
                Sheet.pick(c, "Choose a workout", longDay(LocalDate.now()), all, true);
            }
        });
        card.addView(which, Ui.matchWrap());
        return card;
    }

    private static ImageView photo(Context c, Bitmap b, ImageView.ScaleType fit) {
        ImageView v = new ImageView(c);
        v.setImageBitmap(b);
        v.setScaleType(fit);
        v.setBackground(Ui.rounded(0xFF0C0C0E, Ui.dp(c, 12)));
        v.setClipToOutline(true);
        return v;
    }

    /** A drill's row: picture, name, amount, cue and its video. */
    private static LinearLayout drill(final Context c, final Training.Drill d, int color, List<Gallery.Shot> set) {
        LinearLayout row = Ui.hbox(c);
        row.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 4));
        Bitmap b = Photos.get(c, d.id, 1, false);
        if (b != null) {
            LinearLayout.LayoutParams lp = Ui.sized(c, 96, 64);
            lp.setMargins(0, 0, Ui.dp(c, 12), 0);
            row.addView(opens(photo(c, b, ImageView.ScaleType.CENTER_CROP), d.name, d.id, 1, set), lp);
        }
        LinearLayout text = Ui.vbox(c);
        text.addView(Ui.text(c, d.name + ", " + d.amount, 15, color, Ui.MEDIUM));
        text.addView(Ui.text(c, d.cue, 13, Ui.TEXT_2, Ui.REGULAR));
        row.addView(text, Ui.weight(1));
        return row;
    }

    private static TextView video(final Context c, final String video, final int start, String by) {
        String at = start > 0 ? " at " + start / 60 + ":" + String.format(Locale.US, "%02d", start % 60) : "";
        TextView v = Ui.smallButton(c, "\u25b6 Video" + at + (by == null ? "" : ", by " + by), Ui.OXY);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                openVideo(c, Training.videoUrl(video, start));
            }
        });
        return v;
    }

    /** Rows like the workout's: drills done together share one. The ticks last for the day. */
    private static View warmup(final Context c, final Pages.Nav nav, String session) {
        LinearLayout card = Ui.card(c);
        List<Training.Block> blocks = Training.warmupBlocks(session);
        Set<String> done = Workouts.warmed(c);
        int ticked = 0;
        String at = "";
        List<Gallery.Shot> set = drillShots(c, Training.warmup(session));
        List<View> rows = new ArrayList<View>();
        for (Training.Block b : blocks) {
            int n = 0;
            for (Training.Drill d : b.drills) if (done.contains(d.id)) n++;
            if (n == b.drills.size()) ticked++;
            if (!b.area().equals(at)) rows.add(area(c, at = b.area()));
            rows.add(block(c, nav, b, n, done, set));
        }
        card.addView(Ui.caption(c, "Warm-up"));
        card.addView(Ui.gap(c, 10));
        card.addView(new Ui.Bar(c, (double) ticked / Math.max(1, blocks.size()), COLOR), Ui.sized(c, -1, 6));
        card.addView(Ui.gap(c, 8));
        card.addView(Ui.body(c, ticked == blocks.size() ? "Warm. Start with the first exercise below."
                : "About " + Math.round(Training.warmup(session).size() * 0.65) + " min. Move slowly, stop at pain." + (ticked > 0 ? " " + ticked + " of " + blocks.size() + " done." : "")));
        for (View r : rows) card.addView(r);
        return card;
    }

    /** One row of the warm-up; a tap shows its drills, each with its video and its own tick. */
    private static View block(final Context c, final Pages.Nav nav, final Training.Block b, int ticked, Set<String> done, List<Gallery.Shot> set) {
        final int n = b.drills.size();
        final boolean all = ticked == n, open = OPEN.contains(b.id);
        final Training.Drill first = b.drills.get(0);
        LinearLayout box = Ui.vbox(c);
        box.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6));
        LinearLayout head = Ui.hbox(c);
        head.setBackground(Ui.touch(c, 12));
        Bitmap pic = Photos.get(c, first.id, 1, false);
        if (pic != null) head.addView(opens(photo(c, pic, ImageView.ScaleType.CENTER_CROP), first.name, first.id, 1, set), Ui.sized(c, 96, 64));
        LinearLayout text = Ui.vbox(c);
        text.setPadding(pic == null ? 0 : Ui.dp(c, 12), 0, 0, 0);
        text.addView(Ui.text(c, b.name(), 15, Ui.TEXT, Ui.MEDIUM));
        text.addView(Ui.text(c, n == 1 ? first.amount : n + " drills in a row, about " + Math.max(1, Math.round(n * 0.65)) + " min", 13, Ui.TEXT_2, Ui.REGULAR));
        StringBuilder names = new StringBuilder();
        for (Training.Drill d : b.drills) names.append(names.length() == 0 ? "" : ", ").append(d.name);
        text.addView(Ui.text(c, n == 1 ? "Tap for how to" : names + ". Tap to " + (open ? "close" : "see each"), 12, Ui.TEXT_3, Ui.REGULAR));
        head.addView(text, Ui.weight(1));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!OPEN.remove(b.id)) OPEN.add(b.id);
                nav.redraw();
            }
        });
        box.addView(head);
        if (open) for (final Training.Drill d : b.drills) {
            final boolean on = done.contains(d.id);
            LinearLayout part = Ui.vbox(c);
            part.setPadding(0, Ui.dp(c, 12), 0, 0);
            if (n > 1) part.addView(drill(c, d, on ? COLOR : Ui.TEXT, set));
            else part.addView(Ui.text(c, d.cue, 13, Ui.TEXT_2, Ui.REGULAR));
            part.addView(Ui.gap(c, 6));
            LinearLayout act = Ui.hbox(c);
            act.addView(video(c, d.video, d.start, null));
            act.addView(new View(c), Ui.weight(1));
            if (n > 1) act.addView(tick(c, nav, java.util.Collections.singletonList(d), on ? "\u2713 Done" : "Done", d.name, !on, on ? COLOR : Ui.TEXT, false));
            part.addView(act, Ui.matchWrap());
            box.addView(part);
        }
        LinearLayout line = Ui.hbox(c);
        line.setPadding(0, Ui.dp(c, 8), 0, 0);
        line.addView(Ui.text(c, all ? "\u2713 Done" : ticked > 0 ? ticked + " of " + n + " done" : "", all ? 16 : 13, all ? COLOR : Ui.TEXT_2, Ui.MEDIUM), Ui.weight(1));
        line.addView(all ? tick(c, nav, b.drills, "Undo", b.name(), false, Ui.TEXT_3, false) : tick(c, nav, b.drills, n == 1 ? "Done" : "All done", b.name(), true, COLOR, true));
        box.addView(line, Ui.matchWrap());
        return box;
    }

    private static TextView tick(final Context c, final Pages.Nav nav, final List<Training.Drill> drills, String word, String name, final boolean done, int color, boolean filled) {
        TextView b = filled ? Ui.button(c, word, color, true) : Ui.smallButton(c, word, color);
        b.setContentDescription(word + ": " + name);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Workouts.warm(c, drills, done);
                AutoExport.logsSoon(c);
                nav.redraw();
            }
        });
        return b;
    }

    private static View drills(Context c) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Warm-up drills"));
        List<Gallery.Shot> set = drillShots(c, Training.drills());
        for (Training.Drill d : Training.drills()) {
            card.addView(drill(c, d, Ui.TEXT, set));
            card.addView(video(c, d.video, d.start, d.by), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    private static View workout(final Context c, final Pages.Nav nav, List<Training.Entry> log, Training.Goal g, String show, boolean planned) {
        LinearLayout card = Ui.card(c);
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        long midnight = today.atStartOfDay(z).toEpochSecond();
        boolean easy = Training.easyWeek(log, today, z);
        String note = "";
        for (String[] s : Training.sessions()) if (s[0].equals(show)) note = s[2];
        card.addView(Ui.caption(c, Training.sessionName(show)));
        card.addView(Ui.gap(c, 10));
        String[][] items = Training.items(show);
        List<View> rows = new ArrayList<View>();
        int ticked = 0, number = 0;
        String at = "";
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        for (String[] it : items) xs.add("skill".equals(it[0]) ? Training.today(g, log, show, today, z).x : Training.exercise(it[0]));
        List<Gallery.Shot> set = shots(c, xs);
        for (String[] it : items) {
            final Training.Exercise x;
            String plan;
            Training.Target t;
            if ("skill".equals(it[0])) {
                Training.Step s = Training.today(g, log, show, today, z);
                x = s.x;
                Training.Entry last = Training.last(log, x.id, midnight);
                int[] sets = Training.skillSets(s, Training.best(Training.bests(log, midnight), x.id), last == null ? null : last.sets, easy);
                t = new Training.Target(sets, 0, false);
                plan = sets.length + " sets of " + sets[0] + " " + unit(x, sets[0]) + ", rest 2 to 3 min. Do this first, while fresh.";
            } else {
                x = Training.exercise(it[0]);
                Training.Entry last = Training.last(log, x.id, midnight);
                t = Training.targets(x, Integer.parseInt(it[1]), Integer.parseInt(it[2]), Integer.parseInt(it[3]), last, easy);
                plan = t.sets.length + (t.sets.length == 1 ? " set of " : " sets of ") + (it[2].equals(it[3]) ? it[2] : it[2] + " to " + it[3]) + " " + unit(x, 2);
                if (t.ready) plan += ". You are at the top: try a harder version.";
                else if (x.load && last == null) {
                    plan += "squat".equals(x.id) || "rdl".equals(x.id) ? ". Pick a weight that leaves two reps in reserve." : ". Start without added weight.";
                }
            }
            Training.Entry done = null;
            if (!planned) for (Training.Entry e : log) if (e.exercise.equals(x.id) && e.session.equals(show) && Training.day(e, z).equals(today)) done = e;
            if (done != null) ticked++;
            String here = Training.area(show, x);
            if (!here.equals(at)) rows.add(area(c, at = here));
            rows.add(row(c, nav, x, ++number, plan, t, Training.last(log, x.id, midnight), done, show, set, planned));
        }
        if (planned) {
            for (View r : rows) card.addView(r);
            return card;
        }
        // what was added on top of the plan
        List<View> extra = new ArrayList<View>();
        for (Training.Entry e : logged(log, today, show)) if (!xs.contains(Training.exercise(e.exercise))) extra.add(did(c, nav, e, ++number, set));
        if (!extra.isEmpty()) {
            rows.add(area(c, "Added by you"));
            rows.addAll(extra);
        }
        card.addView(new Ui.Bar(c, (double) ticked / items.length, COLOR), Ui.sized(c, -1, 6));
        card.addView(Ui.gap(c, 10));
        card.addView(Ui.body(c, ticked == items.length ? "Workout complete. Well done."
                : note + (ticked > 0 ? " This workout: " + ticked + " of " + items.length + " exercises done." : "") + (easy ? " Easy week: half the sets, same quality." : "")));
        card.addView(Ui.text(c, "The boxes hold what to aim for today. Change a number if you did more or less, empty a box for a set you skipped, then tap Done.",
                12, Ui.TEXT_3, Ui.REGULAR));
        for (View r : rows) card.addView(r);
        return card;
    }

    private static EditText box(Context c, final String key, String value, int type, String label) {
        String draft = DRAFTS.get(key);
        EditText e = field(c, "0", draft == null ? value : draft, type);
        e.setGravity(Gravity.CENTER);
        e.setSelectAllOnFocus(true);
        e.setContentDescription(label);
        int v = Ui.dp(c, 10), h = Ui.dp(c, 4);
        e.setPadding(h, v, h, v);
        e.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int n) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int n) {}

            @Override
            public void afterTextChanged(Editable s) {
                DRAFTS.put(key, s.toString());
            }
        });
        return e;
    }

    private static void forget(String prefix) {
        for (String k : new ArrayList<String>(DRAFTS.keySet())) if (k.startsWith(prefix)) DRAFTS.remove(k);
    }

    /** One exercise of the workout: what to do, a box per set with today's numbers, and Done. */
    private static View row(final Context c, final Pages.Nav nav, final Training.Exercise x, int number, String plan, final Training.Target t,
            Training.Entry last, final Training.Entry done, final String session, List<Gallery.Shot> set, boolean planned) {
        LinearLayout all = Ui.vbox(c);
        all.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6));
        LinearLayout head = Ui.hbox(c);
        head.setBackgroundResource(android.R.drawable.list_selector_background);
        head.addView(picture(c, x, x.photos, COLOR, false, set), Ui.sized(c, 96, 64));
        LinearLayout text = Ui.vbox(c);
        text.setPadding(Ui.dp(c, 12), 0, 0, 0);
        text.addView(Ui.text(c, number + ". " + x.name, 15, Ui.TEXT, Ui.MEDIUM));
        text.addView(Ui.text(c, plan, 13, Ui.TEXT_2, Ui.REGULAR));
        text.addView(Ui.text(c, (last == null ? "Not logged yet" : "Last: " + last.text()) + ". Tap for how to", 12, Ui.TEXT_3, Ui.REGULAR));
        head.addView(text, Ui.weight(1));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exercise(c, nav, x, false);
            }
        });
        all.addView(head);
        if (planned) return all;
        all.addView(Ui.gap(c, 10));
        LinearLayout line = Ui.hbox(c);
        if (done != null) {
            line.addView(Ui.text(c, "\u2713 " + done.text() + (done.mac ? " (on your Mac)" : ""), 16, COLOR, Ui.MEDIUM), Ui.weight(1));
            addChange(c, nav, line, done);
            all.addView(line);
            return all;
        }
        final String key = LocalDate.now() + " " + session + " " + x.id + " ";
        final List<EditText> boxes = new ArrayList<EditText>();
        for (int i = 0; i < t.sets.length; i++) {
            EditText e = box(c, key + i, String.valueOf(t.sets[i]), InputType.TYPE_CLASS_NUMBER, x.name + ", set " + (i + 1) + (x.hold ? ", seconds" : ", reps"));
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.setMargins(0, 0, Ui.dp(c, 6), 0);
            line.addView(e, lp);
            boxes.add(e);
        }
        line.addView(Ui.text(c, unit(x, 2), 13, Ui.TEXT_2, Ui.REGULAR));
        all.addView(line, Ui.matchWrap());
        all.addView(Ui.gap(c, 8));
        LinearLayout act = Ui.hbox(c);
        final EditText kg = x.load ? box(c, key + "kg", t.kg > 0 ? Training.kg(t.kg) : "",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, x.name + ", added weight in kg") : null;
        if (kg != null) {
            act.addView(Ui.text(c, "+ ", 15, Ui.TEXT_2, Ui.REGULAR));
            act.addView(kg, new LinearLayout.LayoutParams(Ui.dp(c, 72), ViewGroup.LayoutParams.WRAP_CONTENT));
            act.addView(Ui.text(c, " kg", 13, Ui.TEXT_2, Ui.REGULAR));
        }
        if (x.hold) {
            TextView timer = Ui.smallButton(c, "Timer", Ui.TEXT);
            timer.setContentDescription("Timer for " + x.name);
            timer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    timer(c, nav, x, key, t.sets.length);
                }
            });
            act.addView(timer);
        }
        act.addView(new View(c), Ui.weight(1));
        TextView save = Ui.button(c, "Done", COLOR, true);
        save.setContentDescription("Done: " + x.name);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                for (EditText e : boxes) sb.append(e.getText()).append(' ');
                if (log(c, session, x, sb.toString(), kg == null ? "" : kg.getText().toString())) {
                    forget(key);
                    saved(c, nav, session, x.name + " saved.");
                }
            }
        });
        act.addView(save);
        all.addView(act, Ui.matchWrap());
        return all;
    }

    /** The two buttons of a logged exercise. */
    private static void addChange(final Context c, final Pages.Nav nav, LinearLayout line, final Training.Entry e) {
        String name = Training.exercise(e.exercise).name;
        TextView change = Ui.smallButton(c, "Change", Ui.TEXT), delete = Ui.smallButton(c, "Delete", Ui.HEART);
        change.setContentDescription("Change " + name);
        delete.setContentDescription("Delete " + name);
        change.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editor(c, nav, day(), e.session, Training.exercise(e.exercise), e);
            }
        });
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                delete(c, nav, e, null);
            }
        });
        line.addView(change);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 8), 0, 0, 0);
        line.addView(delete, lp);
    }

    /** One logged exercise: its picture, what was done, and its buttons. */
    private static View did(final Context c, final Pages.Nav nav, Training.Entry e, int number, List<Gallery.Shot> set) {
        final Training.Exercise x = Training.exercise(e.exercise);
        LinearLayout all = Ui.vbox(c);
        all.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6));
        LinearLayout head = Ui.hbox(c);
        head.addView(picture(c, x, x.photos, COLOR, false, set), Ui.sized(c, 96, 64));
        LinearLayout text = Ui.vbox(c);
        text.setPadding(Ui.dp(c, 12), 0, 0, 0);
        text.addView(Ui.text(c, number + ". " + x.name, 15, Ui.TEXT, Ui.MEDIUM));
        text.addView(Ui.text(c, e.text() + (x.hold ? "" : e.kg > 0 ? "" : " reps"), 16, COLOR, Ui.MEDIUM));
        if (e.mac) text.addView(Ui.text(c, "Logged on your Mac", 12, Ui.TEXT_3, Ui.REGULAR));
        head.addView(text, Ui.weight(1));
        all.addView(head);
        all.addView(Ui.gap(c, 8));
        LinearLayout line = Ui.hbox(c);
        line.addView(new View(c), Ui.weight(1));
        addChange(c, nav, line, e);
        all.addView(line, Ui.matchWrap());
        return all;
    }

    /** The workout of a day that is over. */
    private static void past(final Context c, LinearLayout root, final Pages.Nav nav, List<Training.Entry> log, final LocalDate day, String show) {
        List<Training.Entry> mine = logged(log, day, show);
        int sets = 0;
        for (Training.Entry e : mine) sets += e.sets.length;
        LinearLayout top = Ui.card(c);
        top.addView(Ui.caption(c, mine.isEmpty() ? "New workout" : "Workout you did"));
        top.addView(Ui.h1(c, longDay(day)));
        top.addView(Ui.body(c, Training.sessionName(show) + ", " + mine.size() + (mine.size() == 1 ? " exercise, " : " exercises, ") + sets + (sets == 1 ? " set" : " sets")));
        Set<String> others = new java.util.LinkedHashSet<String>();
        for (Training.Entry e : logged(log, day, null)) others.add(e.session);
        others.add(show);
        if (others.size() > 1) {
            List<TextView> chips = new ArrayList<TextView>();
            for (final String s : others) {
                TextView chip = Ui.smallButton(c, Training.sessionName(s), s.equals(show) ? COLOR : Ui.TEXT_3);
                chip.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        picked = s;
                        nav.redraw();
                    }
                });
                chips.add(chip);
            }
            top.addView(Ui.gap(c, 10));
            top.addView(chips(c, chips));
        }
        root.addView(top);
        LinearLayout card = Ui.card(c);
        if (!mine.isEmpty()) card.addView(Ui.caption(c, "What you did"));
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        for (Training.Entry e : mine) xs.add(Training.exercise(e.exercise));
        List<Gallery.Shot> set = shots(c, xs);
        int n = 0;
        for (Training.Entry e : mine) card.addView(did(c, nav, e, ++n, set));
        if (mine.isEmpty()) card.addView(Ui.body(c, "Nothing logged yet. Tap Add exercise to log what you did. An empty day is not kept."));
        root.addView(card);
    }

    /** What is suggested for a day to come: to read, nothing to tick. */
    private static void planned(Context c, LinearLayout root, Pages.Nav nav, List<Training.Entry> log, Training.Goal g, LocalDate day, String show) {
        LinearLayout top = Ui.card(c);
        top.addView(Ui.caption(c, "Planned workout"));
        top.addView(Ui.h1(c, longDay(day)));
        top.addView(Ui.body(c, Training.sessionName(show) + ". You can tick exercises off on the day itself. To train now, tap Do it today."));
        root.addView(top);
        root.addView(tagged(workout(c, nav, log, g, show, true), EXERCISES));
    }

    /** Takes back what was stored last; null for a change to an entry of the Mac, which keeps its own log. */
    private static Runnable back;

    /** Checks and stores one exercise; says what is wrong and returns false when it cannot. */
    private static boolean log(Context c, String session, Training.Exercise x, String sets, String kg) {
        int[] n = Training.parseSets(sets);
        double w = Training.parseKg(kg);
        if (!good(c, n, w) || Cards.demo(c)) return false;
        back = Undo.of(c, Undo.WORKOUTS);
        Workouts.add(c, session, x.id, n, w);
        return true;
    }

    private static boolean good(Context c, int[] sets, double kg) {
        if (sets == null) Snack.show(c, Snack.WARN, "Fill in at least one set, from 1 to 600.");
        else if (Double.isNaN(kg)) Snack.show(c, Snack.WARN, "Weight must be between 0 and 500 kg.");
        return sets != null && !Double.isNaN(kg);
    }

    private static View steps(final Context c, final Pages.Nav nav, Training.Goal g, Map<String, Integer> best) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Steps to your goal"));
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        for (Training.Step s : g.steps) if (!xs.contains(s.x)) xs.add(s.x);
        List<Gallery.Shot> set = shots(c, xs);
        int step = Training.currentStep(g, best);
        boolean[] done = Training.stepsDone(g, best);
        for (int i = 0; i < done.length; i++) {
            final Training.Step s = g.steps[i];
            boolean lit = done[i] || i == step;
            int have = Training.best(best, s.x.id);
            LinearLayout row = Ui.hbox(c);
            row.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            View pic = picture(c, s.x, s.x.photos, lit ? COLOR : Ui.TEXT_3, false, set);
            pic.setAlpha(lit ? 1f : 0.55f);
            row.addView(pic, Ui.sized(c, 96, 64));
            LinearLayout text = Ui.vbox(c);
            text.setPadding(Ui.dp(c, 12), 0, 0, 0);
            text.addView(Ui.text(c, s.x.name, 15, lit ? Ui.TEXT : Ui.TEXT_2, Ui.MEDIUM));
            text.addView(Ui.text(c, done[i] ? "\u2713 Done" + (have > 0 ? ", best " + have + " " + unit(s.x, have) : "")
                    : (have > 0 ? "Best " + have + " of " : "Goal ") + s.target + " " + unit(s.x, s.target), 13, done[i] ? COLOR : Ui.TEXT_2, Ui.REGULAR));
            if (!done[i]) {
                LinearLayout.LayoutParams lp = Ui.sized(c, -1, 5);
                lp.setMargins(0, Ui.dp(c, 6), 0, 0);
                text.addView(new Ui.Bar(c, (double) have / s.target, COLOR), lp);
            }
            row.addView(text, Ui.weight(1));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    exercise(c, nav, s.x, true);
                }
            });
            card.addView(row);
        }
        card.addView(Ui.text(c, "Tap a step to log a best. The percentage is an estimate: every step counts by roughly how long it takes to reach, so the first ones are small and the last ones large. A harder step covers the easier ones. "
                + "Coaches differ on the exact seconds. Stay on a step while your elbows or wrists complain.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    private static void progress(Context c, LinearLayout root, List<Training.Entry> log, Training.Goal g) {
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        TS line = new TS();
        LocalDate prev = null;
        for (Training.Entry e : log) {
            LocalDate day = Training.day(e, z);
            boolean hold = false;
            for (Training.Step s : g.steps) hold |= s.x.id.equals(e.exercise);
            if (!hold || day.equals(prev)) continue;
            prev = day;
            long end = day.plusDays(1).atStartOfDay(z).toEpochSecond();
            line.add(day.atTime(12, 0).atZone(z).toEpochSecond(), Training.progress(g, Training.bests(log, end)));
        }
        root.addView(Pages.chartCard(c, "Way to: " + g.name, new Charts.LineChart(c, line, Double.NaN, Double.NaN, COLOR)
                .daily(today, 180).range(0, 100).unit("%").empty("Log your first hold for this goal to start this line"), null));

        String[] labels = new String[8];
        for (int i = 0; i < 8; i++) labels[i] = Training.monday(today).minusWeeks(7 - i).format(DateTimeFormatter.ofPattern("d/M", Locale.getDefault()));
        root.addView(Pages.chartCard(c, "Training days a week", new Charts.BarChart(c, Training.daysPerWeek(log, today, z, 8), labels, COLOR),
                "One to three gym sessions a week is the plan. Any session counts."));

        List<View> tiles = new ArrayList<View>();
        for (String id : KEY_LIFTS) {
            Training.Exercise x = Training.exercise(id);
            Training.Entry first = null, top = null;
            for (Training.Entry e : log) {
                if (!e.exercise.equals(id)) continue;
                if (first == null) first = e;
                if (top == null || strength(e) > strength(top)) top = e;
            }
            if (top == null) continue;
            tiles.add(Ui.stat(c, x.name, top.kg > 0 ? Training.kg(top.kg) : String.valueOf(top.best()),
                    top.kg > 0 ? "kg x " + top.best() : x.hold ? "s" : "reps", COLOR,
                    top == first ? "Best set so far" : "First: " + (first.kg > 0 ? Training.kg(first.kg) + " kg x " : "") + first.best()));
        }
        if (tiles.isEmpty()) return;
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Strength, best sets"));
        for (int i = 0; i < tiles.size(); i += 2) {
            card.addView(Ui.statRow(c, tiles.get(i), i + 1 < tiles.size() ? tiles.get(i + 1) : Ui.vbox(c)));
        }
        root.addView(card);
    }

    /** Compares sets with different weights (estimated one rep strength) or the plain count. */
    private static double strength(Training.Entry e) {
        return e.kg > 0 ? 1000 + e.kg * (1 + e.best() / 30.0) : e.best();
    }

    private static TextView move(final Context c, final Pages.Nav nav, String sign, String label, final YearMonth to, boolean on) {
        TextView b = Ui.text(c, sign, 26, on ? Ui.TEXT : Ui.TEXT_3, Ui.REGULAR);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label);
        b.setEnabled(on);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                month = to;
                nav.redraw();
            }
        });
        return b;
    }

    /** One month: its training days on a calendar, totals, the goal's progress and every workout. */
    private static View history(final Context c, final Pages.Nav nav, List<Training.Entry> log, Training.Goal g, Training.Plan p, NorthStar.Gym gym) {
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        YearMonth now = YearMonth.from(today), first = log.isEmpty() ? now : YearMonth.from(Training.day(log.get(0), z));
        YearMonth last = now.plusMonths(12), m = month == null || month.isAfter(last) ? now : month;
        if (first.isAfter(now.minusMonths(12))) first = now.minusMonths(12);
        LocalDate from = m.atDay(1), to = m.plusMonths(1).atDay(1);
        LinearLayout card = Ui.card(c);
        LinearLayout head = Ui.hbox(c);
        LinearLayout title = Ui.vbox(c);
        title.addView(Ui.caption(c, "Calendar"));
        title.addView(Ui.h2(c, m.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault()))));
        head.addView(title, Ui.weight(1));
        head.addView(move(c, nav, "\u2039", "Month before", m.minusMonths(1), m.isAfter(first)), Ui.sized(c, 48, 48));
        head.addView(move(c, nav, "\u203a", "Month after", m.plusMonths(1), m.isBefore(last)), Ui.sized(c, 48, 48));
        card.addView(head);

        Set<LocalDate> trained = new HashSet<LocalDate>();
        for (Training.Entry e : log) trained.add(Training.day(e, z));
        LinearLayout week = null;
        LocalDate day = Training.monday(from);
        LinearLayout names = Ui.hbox(c);
        for (int i = 0; i < 7; i++) {
            TextView t = Ui.text(c, from.with(java.time.DayOfWeek.of(i + 1)).format(DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault())), 11, Ui.TEXT_3, Ui.REGULAR);
            t.setGravity(Gravity.CENTER);
            names.addView(t, Ui.weight(1));
        }
        card.addView(names, Ui.matchWrap());
        for (; day.isBefore(to); day = day.plusDays(1)) {
            if (day.getDayOfWeek() == java.time.DayOfWeek.MONDAY) {
                week = Ui.hbox(c);
                card.addView(week, Ui.matchWrap());
            }
            week.addView(day(c, nav, log, g, day, !day.isBefore(from), trained.contains(day), day.equals(today), p.days.contains(day) ? p.sessions.get(p.days.indexOf(day)) : null), Ui.weight(1));
        }
        // fill the last week, so its days stay under their names
        for (; day.getDayOfWeek() != java.time.DayOfWeek.MONDAY; day = day.plusDays(1)) week.addView(new View(c), Ui.weight(1));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "Filled: trained. Green outline: suggested for " + g.name.toLowerCase(Locale.getDefault()) + ". Grey outline: today. Tap any day to open, log or delete a workout.", 12, Ui.TEXT_3, Ui.REGULAR));
        card.addView(Ui.gap(c, 14));
        card.addView(Ui.caption(c, "Suggested for you"));
        for (int i = 0; i < p.days.size(); i++) {
            final String session = p.sessions.get(i);
            final LocalDate d = p.days.get(i);
            int ahead = (int) java.time.temporal.ChronoUnit.DAYS.between(today, d), bed = gym == null ? NorthStar.NEVER : gym.bedBefore(ahead);
            LinearLayout row = Ui.hbox(c);
            row.setPadding(0, Ui.dp(c, 9), 0, Ui.dp(c, 9));
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            row.addView(Ui.text(c, d.equals(today) ? "Today" : d.equals(today.plusDays(1)) ? "Tomorrow" : d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), 14, COLOR, Ui.MEDIUM),
                    new LinearLayout.LayoutParams(Ui.dp(c, 96), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout what = Ui.vbox(c);
            what.addView(Ui.text(c, Training.sessionName(session), 15, Ui.TEXT, Ui.MEDIUM));
            if (ahead > 0 && gym != null) what.addView(Ui.text(c, NorthStar.clock(gym.start) + (bed == NorthStar.NEVER ? "" : ", in bed by " + NorthStar.clock(bed) + " the night before"), 13, Ui.TEXT_2, Ui.REGULAR));
            what.addView(Ui.text(c, Training.helps(g, session), 12, Ui.TEXT_3, Ui.REGULAR));
            row.addView(what, Ui.weight(1));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(nav, d, session);
                }
            });
            card.addView(row, Ui.matchWrap());
        }
        if (p.days.isEmpty()) card.addView(Ui.body(c, "Rest for now. New days show up here tomorrow."));
        else card.addView(Ui.text(c, "Monday, Wednesday and Friday mornings between 6 and 7 am. The start moves with your bedtime goal, so you still get 7h 30m of sleep.", 12, Ui.TEXT_3, Ui.REGULAR));

        Training.Sum s = Training.sum(log, from, to, z), before = Training.sum(log, from.minusMonths(1), from, z);
        long start = Math.round(Training.progress(g, Training.bests(log, from.atStartOfDay(z).toEpochSecond())));
        long end = Math.round(Training.progress(g, Training.bests(log, to.atStartOfDay(z).toEpochSecond())));
        card.addView(Ui.gap(c, 12));
        card.addView(Ui.statRow(c, Ui.stat(c, "Training days", String.valueOf(s.days), "", COLOR, "Month before: " + before.days),
                Ui.stat(c, "Way to goal", String.valueOf(end), "%", COLOR, end > start ? "Up " + (end - start) + (end - start == 1 ? " point" : " points") : "No change this month")));
        card.addView(Ui.statRow(c, Ui.stat(c, "Sets", String.valueOf(s.sets), "", 0), Ui.stat(c, "Reps", String.valueOf(s.reps), "", 0),
                Ui.stat(c, "In holds", s.hold / 60 + ":" + String.format(Locale.US, "%02d", s.hold % 60), "min", 0)));

        boolean any = false;
        Set<String> listed = new HashSet<String>();
        for (int i = log.size() - 1; i >= 0; i--) {
            final LocalDate d = Training.day(log.get(i), z);
            final String session = log.get(i).session;
            if (d.isBefore(from) || !d.isBefore(to) || !listed.add(d + session)) continue;
            if (!any) {
                card.addView(Ui.gap(c, 16));
                card.addView(Ui.caption(c, "Workouts you did"));
            }
            any = true;
            List<Training.Entry> w = logged(log, d, session);
            int sets = 0;
            for (Training.Entry e : w) sets += e.sets.length;
            LinearLayout row = Ui.hbox(c);
            row.setPadding(0, Ui.dp(c, 9), 0, Ui.dp(c, 9));
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            row.addView(Ui.text(c, d.equals(today) ? "Today" : d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())), 14, COLOR, Ui.MEDIUM),
                    new LinearLayout.LayoutParams(Ui.dp(c, 96), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout what = Ui.vbox(c);
            what.addView(Ui.text(c, Training.sessionName(session), 15, Ui.TEXT, Ui.MEDIUM));
            what.addView(Ui.text(c, w.size() + (w.size() == 1 ? " exercise, " : " exercises, ") + sets + (sets == 1 ? " set" : " sets"), 13, Ui.TEXT_2, Ui.REGULAR));
            row.addView(what, Ui.weight(1));
            row.addView(Ui.text(c, "\u203a", 20, Ui.TEXT_3, Ui.REGULAR));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(nav, d, session);
                }
            });
            card.addView(row, Ui.matchWrap());
        }
        if (!any) card.addView(Ui.body(c, "No training logged this month. Finish an exercise in a workout and its day lights up."));
        final YearMonth oldest = first, newest = last, here = m;
        return new Swipe(c, card, card, new Swipe.Turn() {
            @Override
            public boolean can(int by) {
                return !here.plusMonths(by).isBefore(oldest) && !here.plusMonths(by).isAfter(newest);
            }

            @Override
            public void turn(int by) {
                YearMonth to = here.plusMonths(by);
                if (to.isBefore(oldest) || to.isAfter(newest)) return;
                month = to;
                nav.redraw();
            }
        });
    }

    private static View day(final Context c, final Pages.Nav nav, final List<Training.Entry> log, final Training.Goal g, final LocalDate d, boolean inMonth, final boolean trained, boolean today, final String soon) {
        LinearLayout cell = Ui.vbox(c);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(0, Ui.dp(c, 3), 0, Ui.dp(c, 3));
        if (!inMonth) return cell;
        TextView t = Ui.text(c, String.valueOf(d.getDayOfMonth()), 14, trained ? Ui.BG : Ui.TEXT_2, trained ? Ui.MEDIUM : Ui.REGULAR);
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(trained ? COLOR : 0, Ui.dp(c, 19));
        if (soon != null && !trained) {
            bg.setStroke(Ui.dp(c, 2), COLOR);
            t.setTextColor(COLOR);
        } else if (today) {
            bg.setStroke(Ui.dp(c, 2), Ui.TEXT_2);
        }
        t.setBackground(bg);
        cell.addView(t, Ui.sized(c, 38, 38));
        t.setContentDescription(longDay(d) + (trained ? ", trained" : soon != null ? ", training suggested" : ""));
        cell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dayActions(c, nav, log, g, d, soon);
            }
        });
        return cell;
    }

    private static View library(final Context c, final Pages.Nav nav) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "All exercises"));
        List<Gallery.Shot> set = shots(c, new ArrayList<Training.Exercise>(Training.all()));
        for (final Training.Exercise x : Training.all()) {
            LinearLayout row = Ui.hbox(c);
            row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            row.addView(picture(c, x, x.photos, COLOR, false, set), Ui.sized(c, 84, 56));
            TextView t = Ui.text(c, x.name, 15, Ui.TEXT, Ui.REGULAR);
            t.setPadding(Ui.dp(c, 12), 0, 0, 0);
            row.addView(t, Ui.weight(1));
            row.addView(Ui.text(c, "How to", 13, Ui.OXY, Ui.MEDIUM));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    exercise(c, nav, x, false);
                }
            });
            card.addView(row);
        }
        return card;
    }

    // ------------------------------------------------------------------- dialogs

    private static Dialog sheet(Context c, View content) {
        return Sheet.form(c, content);
    }

    /** Opens in Brave. Open Ring itself has no internet access; without Brave, whatever opens links. */
    private static void openVideo(Context c, String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        try {
            c.startActivity(new Intent(i).setPackage("com.brave.browser"));
        } catch (ActivityNotFoundException noBrave) {
            try {
                c.startActivity(i);
            } catch (ActivityNotFoundException e) {
                Snack.show(c, Snack.WARN, "No app on this phone can open the video.");
            }
        }
    }

    private static void addHowTo(final Context c, LinearLayout box, final Training.Exercise x) {
        for (String cue : x.cues) {
            TextView t = Ui.body(c, "\u2022  " + cue);
            t.setPadding(0, Ui.dp(c, 4), 0, 0);
            box.addView(t);
        }
        box.addView(Ui.gap(c, 12));
        box.addView(video(c, x.video, x.start, x.by), Ui.matchWrap());
        if (Photos.get(c, x.id, 1, false) != null) {
            box.addView(Ui.gap(c, 8));
            box.addView(Ui.text(c, "Photo: " + x.photoBy, 12, Ui.TEXT_3, Ui.REGULAR));
        }
    }

    /** How an exercise is done and, for the steps of a goal, a place to log a best set. */
    private static void exercise(final Context c, final Pages.Nav nav, final Training.Exercise x, boolean log) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h1(c, x.name));
        box.addView(Ui.gap(c, 8));
        for (int n = 1; n <= x.photos; n++) {
            boolean photo = Photos.get(c, x.id, n, false) != null;
            if (photo && x.photos == 2) box.addView(Ui.caption(c, n == 1 ? "Start" : "End"));
            box.addView(picture(c, x, n, COLOR, true, shots(c, java.util.Collections.singletonList(x))), Ui.sized(c, -1, 200));
            box.addView(Ui.gap(c, 8));
            if (!photo) break; // one drawing holds both positions
        }
        final Dialog dlg = sheet(c, box);
        if (log) {
            final EditText sets = field(c, "0", "", InputType.TYPE_CLASS_NUMBER);
            if (x.hold) {
                box.addView(new HoldTimer(c, new HoldTimer.Done() {
                    @Override
                    public void held(int seconds) {
                        sets.setText(String.valueOf(seconds));
                    }
                }));
                box.addView(Ui.gap(c, 12));
            }
            box.addView(Ui.caption(c, x.hold ? "Your best hold in seconds" : "Your best reps in one set"));
            box.addView(Ui.gap(c, 6));
            box.addView(sets, Ui.matchWrap());
            box.addView(Ui.gap(c, 12));
            TextView save = Ui.button(c, "Save", COLOR, true);
            save.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!log(c, "skill", x, sets.getText().toString(), "")) return;
                    dlg.dismiss();
                    saved(c, nav, picked, x.name + " saved.");
                }
            });
            box.addView(save, Ui.matchWrap());
            box.addView(Ui.gap(c, 16));
        }
        addHowTo(c, box, x);
        dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dlg.show();
    }

    private static void ask(Context c, String title, String word, final Runnable yes) {
        new android.app.AlertDialog.Builder(c, android.R.style.Theme_Material_Dialog_Alert).setTitle(title).setNegativeButton("Keep", null)
                .setPositiveButton(word, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        yes.run();
                    }
                }).show();
    }

    private static void delete(final Context c, final Pages.Nav nav, final Training.Entry e, final Dialog open) {
        if (Cards.demo(c)) return;
        ask(c, "Delete " + Training.exercise(e.exercise).name + " of " + longDay(day()) + "?", "Delete", new Runnable() {
            @Override
            public void run() {
                back = e.mac ? null : Undo.of(c, Undo.WORKOUTS);
                Workouts.change(c, e, null, 0);
                if (open != null) open.dismiss();
                saved(c, nav, e.session, Training.exercise(e.exercise).name + " deleted.");
            }
        });
    }

    private static void deleteAll(final Context c, final Pages.Nav nav, final List<Training.Entry> all, LocalDate day, final String session) {
        if (all.isEmpty()) {
            Snack.show(c, Snack.WARN, "Nothing is logged on this day.");
            return;
        }
        if (Cards.demo(c)) return;
        ask(c, "Delete the whole workout of " + longDay(day) + " (" + all.size() + (all.size() == 1 ? " exercise" : " exercises") + ")?", "Delete", new Runnable() {
            @Override
            public void run() {
                back = Undo.of(c, Undo.WORKOUTS);
                for (Training.Entry e : all) {
                    if (e.mac) back = null;
                    Workouts.change(c, e, null, 0);
                }
                saved(c, nav, session, "Workout deleted.");
            }
        });
    }

    /** The exercises to choose from, by their place in the gym; {@code entries} holds what is logged in the same place, or null. */
    private static List<Sheet.Item> items(final Context c, final Pages.Nav nav, final LocalDate day, final String session, List<Training.Exercise> xs, List<Training.Entry> entries) {
        java.util.Map<String, List<Sheet.Item>> by = new java.util.LinkedHashMap<String, List<Sheet.Item>>();
        List<Gallery.Shot> set = shots(c, xs);
        for (int i = 0; i < xs.size(); i++) {
            final Training.Exercise x = xs.get(i);
            final Training.Entry e = entries.get(i);
            String area = Training.area("", x);
            Sheet.Item it = new Sheet.Item(0, COLOR, x.name, e == null ? null : "Logged: " + e.text(), area, new Runnable() {
                @Override
                public void run() {
                    editor(c, nav, day, session, x, e);
                }
            });
            it.art = picture(c, x, x.photos, COLOR, false, set);
            it.art.setOnClickListener(null);
            it.art.setClickable(false);
            if (!by.containsKey(area)) by.put(area, new ArrayList<Sheet.Item>());
            by.get(area).add(it);
        }
        List<Sheet.Item> out = new ArrayList<Sheet.Item>();
        for (List<Sheet.Item> l : by.values()) out.addAll(l);
        return out;
    }

    private static void add(Context c, Pages.Nav nav, List<Training.Entry> log, LocalDate day, String session) {
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>(Training.all());
        List<Training.Entry> has = new ArrayList<Training.Entry>();
        for (Training.Exercise x : xs) {
            Training.Entry e = null;
            for (Training.Entry l : logged(log, day, session)) if (l.exercise.equals(x.id)) e = l;
            has.add(e);
        }
        Sheet.pick(c, "Add an exercise", longDay(day) + ", " + Training.sessionName(session), items(c, nav, day, session, xs, has), true);
    }

    private static void edit(final Context c, final Pages.Nav nav, List<Training.Entry> log, final LocalDate day, final String session) {
        final List<Training.Entry> has = logged(log, day, session);
        if (has.isEmpty()) {
            Snack.show(c, Snack.WARN, "Nothing to change yet. Log an exercise first.");
            return;
        }
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        for (Training.Entry e : has) xs.add(Training.exercise(e.exercise));
        List<Sheet.Item> items = items(c, nav, day, session, xs, has);
        items.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Delete whole workout", null, "Everything on this day", new Runnable() {
            @Override
            public void run() {
                deleteAll(c, nav, has, day, session);
            }
        }));
        Sheet.pick(c, "Change an exercise", longDay(day) + ", " + Training.sessionName(session), items, true);
    }

    /** The numbers of one exercise on one day: new ones, or those of {@code old} to change or delete. */
    private static void editor(final Context c, final Pages.Nav nav, final LocalDate day, final String session, final Training.Exercise x, final Training.Entry old) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h1(c, x.name));
        box.addView(Ui.body(c, longDay(day) + ", " + Training.sessionName(session)));
        box.addView(Ui.gap(c, 14));
        box.addView(Ui.caption(c, x.hold ? "Seconds in each set" : "Reps in each set"));
        box.addView(Ui.gap(c, 6));
        final List<EditText> boxes = new ArrayList<EditText>();
        final LinearLayout grid = Ui.vbox(c);
        box.addView(grid);
        final Runnable more = new Runnable() {
            @Override
            public void run() {
                int i = boxes.size();
                if (i % 4 == 0) {
                    LinearLayout row = Ui.hbox(c);
                    row.setWeightSum(4);
                    row.setPadding(0, 0, 0, Ui.dp(c, 6));
                    grid.addView(row, Ui.matchWrap());
                }
                EditText e = field(c, "0", old != null && i < old.sets.length ? String.valueOf(old.sets[i]) : "", InputType.TYPE_CLASS_NUMBER);
                e.setGravity(Gravity.CENTER);
                e.setSelectAllOnFocus(true);
                e.setContentDescription(x.name + ", set " + (i + 1));
                LinearLayout.LayoutParams lp = Ui.weight(1);
                lp.setMargins(0, 0, Ui.dp(c, 6), 0);
                ((LinearLayout) grid.getChildAt(i / 4)).addView(e, lp);
                boxes.add(e);
            }
        };
        for (int i = 0; i < (old == null ? 3 : old.sets.length); i++) more.run();
        final TextView plus = Ui.smallButton(c, "Add a set", Ui.OXY);
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                more.run();
                boxes.get(boxes.size() - 1).requestFocus();
                if (boxes.size() >= 12) plus.setVisibility(View.GONE);
            }
        });
        box.addView(plus, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(Ui.gap(c, 4));
        box.addView(Ui.text(c, "Empty a box to remove that set.", 12, Ui.TEXT_3, Ui.REGULAR));
        final EditText kg = x.load || (old != null && old.kg > 0)
                ? field(c, "0", old != null && old.kg > 0 ? Training.kg(old.kg) : "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL) : null;
        if (kg != null) {
            box.addView(Ui.gap(c, 14));
            box.addView(Ui.caption(c, "Added weight in kg"));
            box.addView(Ui.gap(c, 6));
            kg.setContentDescription(x.name + ", added weight in kg");
            box.addView(kg, Ui.matchWrap());
        }
        box.addView(Ui.gap(c, 16));
        final Dialog dlg = sheet(c, box);
        TextView save = Ui.button(c, old == null ? "Add to " + (day.equals(LocalDate.now()) ? "today" : day.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()))) : "Save", COLOR, true);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                for (EditText e : boxes) sb.append(e.getText()).append(' ');
                String w = kg == null ? "" : kg.getText().toString();
                if (old == null && day.equals(LocalDate.now())) {
                    if (!log(c, session, x, sb.toString(), w)) return;
                } else {
                    int[] n = Training.parseSets(sb.toString());
                    double k = Training.parseKg(w);
                    if (!good(c, n, k) || Cards.demo(c)) return;
                    back = old != null && old.mac ? null : Undo.of(c, Undo.WORKOUTS);
                    if (old != null) Workouts.change(c, old, n, k);
                    else Workouts.addOn(c, day.atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond(), session, x.id, n, k);
                }
                dlg.dismiss();
                saved(c, nav, session, x.name + " saved.");
            }
        });
        box.addView(save, Ui.matchWrap());
        if (old != null) {
            box.addView(Ui.gap(c, 10));
            TextView del = Ui.button(c, "Delete this exercise", Ui.HEART, false);
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    delete(c, nav, old, dlg);
                }
            });
            box.addView(del, Ui.matchWrap());
        }
        dlg.show();
    }

    /** Times one set after the other into the boxes of an exercise. */
    private static void timer(Context c, final Pages.Nav nav, Training.Exercise x, final String key, final int sets) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h1(c, x.name));
        final TextView say = Ui.body(c, "Set 1 of " + sets);
        box.addView(say);
        box.addView(Ui.gap(c, 12));
        final int[] at = {0};
        box.addView(new HoldTimer(c, new HoldTimer.Done() {
            @Override
            public void held(int seconds) {
                if (at[0] >= sets) return;
                DRAFTS.put(key + at[0], String.valueOf(seconds));
                at[0]++;
                say.setText("Set " + at[0] + ": " + seconds + " s noted. " + (at[0] < sets ? "Next is set " + (at[0] + 1) + " of " + sets + "." : "Close this and tap Done."));
            }
        }));
        Dialog dlg = sheet(c, box);
        dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dlg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                if (at[0] > 0) nav.redraw();
            }
        });
        dlg.show();
    }

    static EditText field(Context c, String hint, String value, int type) {
        EditText e = new EditText(c);
        e.setBackground(Ui.input(c));
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.TEXT_3);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setInputType(type);
        int p = Ui.dp(c, 14);
        e.setPadding(p, p, p, p);
        return e;
    }

    private static void saved(final Context c, final Pages.Nav nav, final String session, String said) {
        final Runnable undo = back;
        back = null;
        picked = session;
        new Thread(new Runnable() {
            @Override
            public void run() {
                AutoExport.runLogs(c);
            }
        }).start();
        nav.reload();
        Snack.saved(c, nav, said, undo == null ? null : new Runnable() {
            @Override
            public void run() {
                undo.run();
                saved(c, nav, session, "Taken back.");
            }
        }, -1);
    }
}
