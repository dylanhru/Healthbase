package app.openring.ui;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Bitmap;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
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

    /** Sets still to do, each with its weight, so changes survive when the page is drawn again. */
    private static final Map<String, List<One>> LEFT = new HashMap<String, List<One>>();
    private static final Map<String, Integer> LEFT_AT = new HashMap<String, Integer>();
    /** The data on screen; a sheet may stay open while the page behind it is loaded again. */
    private static DayData shown;
    /** Something was ticked off since the page was loaded. */
    private static boolean dirty;
    /** Rows of the warm-up that show their drills. */
    private static final Set<String> OPEN = new java.util.HashSet<String>();
    /** Month opened in the history, null for this month. */
    private static YearMonth month;
    /** The day of the open workout: null for today, else one that is over or one that is planned. */
    private static LocalDate on;

    /** The page itself, the workout, the exercise library, or everything about the goal. */
    static final int MAIN = 0, WORKOUT = 1, LIBRARY = 2, GOAL = 3;
    /** The goal was opened from a workout, so Back leads there. */
    private static boolean fromWorkout;
    private static int view = MAIN;
    private static boolean opening;

    /** Opens a view of this page from its top. */
    private static void open(Pages.Nav nav, int which) {
        open(nav, which, AUTO);
    }

    private static void open(Pages.Nav nav, int which, int at) {
        view = which;
        page = at;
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
        return new Object[] {view, on, picked, page};
    }

    static void restore(Object[] s) {
        view = (Integer) s[0];
        on = (LocalDate) s[1];
        picked = (String) s[2];
        page = (Integer) s[3];
    }

    /** For the screen test: {@code day} opens the workout of that day, {@code at} one of its pages. */
    static void show(int which, LocalDate day, int at) {
        view = which;
        page = at;
        on = day;
        picked = null;
    }

    /** The open view's name for the header, null for the page itself. */
    static String title() {
        if (view == LIBRARY) return "Exercise library";
        if (view == GOAL) return "My goal";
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

    /** A button of this page: the main one above the footer, or a page of the open workout in the footer. */
    static final class Act {
        final int icon, color;
        final String label;
        final Runnable run;
        /** This page is the open one. */
        boolean on;

        Act(int icon, String label, int color, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.color = color;
            this.run = run;
        }
    }

    /** The pages of a workout, one at a time. AUTO: the one to start with. */
    static final int AUTO = -1, SUMMARY = 0, WARM = 1, EXERCISES = 2;
    private static int page = AUTO;

    /** The pages of the open workout or the library, in the order of the footer. */
    private static int[] pages(Context c, DayData d) {
        if (view == LIBRARY) return new int[] {EXERCISES, WARM};
        boolean warm = day().equals(LocalDate.now()) && !Training.warmup(session(c, d)).isEmpty();
        return warm ? new int[] {SUMMARY, WARM, EXERCISES} : new int[] {SUMMARY, EXERCISES};
    }

    /** The open page. Today starts with the warm-up until it is done or something is logged; any other day opens on its exercises. */
    private static int page(Context c, DayData d) {
        boolean warm = false;
        for (int p : pages(c, d)) warm |= p == WARM;
        if (page == AUTO && warm && view == WORKOUT) {
            String s = session(c, d);
            boolean ready = true;
            Set<String> done = Workouts.warmed(c);
            for (Training.Drill x : Training.warmup(s)) ready &= done.contains(x.id);
            page = ready || !logged(d.workouts, day(), s).isEmpty() ? EXERCISES : WARM;
        }
        if (page == AUTO || page == WARM && !warm || page == SUMMARY && view == LIBRARY) page = EXERCISES;
        return page;
    }

    static void settle(Context c, DayData d) {
        if (view == WORKOUT || view == LIBRARY) page(c, d);
    }

    /** The footer of an open workout or the library moves between its pages; null where the tabs stay. */
    static List<Act> footer(final Context c, final DayData d, final Pages.Nav nav) {
        if (view != WORKOUT && view != LIBRARY) return null;
        List<Act> out = new ArrayList<Act>();
        int open = page(c, d);
        for (final int p : pages(c, d)) {
            Act a = new Act(p == SUMMARY ? R.drawable.ic_combined : p == WARM ? R.drawable.ic_activity : R.drawable.ic_train, p == SUMMARY ? "Summary" : p == WARM ? "Warm-up" : "Exercises",
                    p == SUMMARY ? Ui.TEXT : p == WARM ? Ui.ACTIVE : COLOR, new Runnable() {
                @Override
                public void run() {
                    if (p != page) open(nav, view, p);
                }
            });
            a.on = p == open;
            out.add(a);
        }
        return out;
    }

    /** The one main action of the open page, for the button above the footer. */
    static Act main(final Context c, final DayData d, final Pages.Nav nav) {
        if (view == LIBRARY || view == GOAL) return null;
        final LocalDate day = day();
        final String session = session(c, d);
        if (view == MAIN || day.isAfter(LocalDate.now())) {
            return new Act(R.drawable.ic_play, view == MAIN ? "Start workout" : "Do it today", COLOR, new Runnable() {
                @Override
                public void run() {
                    open(nav, LocalDate.now(), session);
                }
            });
        }
        return new Act(R.drawable.ic_add, "Add exercise", COLOR, new Runnable() {
            @Override
            public void run() {
                add(c, nav, day, session);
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
                    all.add(new Sheet.Item(R.drawable.ic_train, COLOR, s[1], Training.about(g, s[0]), null, new Runnable() {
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
        if (view == GOAL && fromWorkout) {
            open(nav, WORKOUT, EXERCISES);
            return true;
        }
        if (on != null) picked = null;
        on = null;
        open(nav, MAIN);
        if (dirty) nav.reload();
        dirty = false;
        return true;
    }

    static View build(final Context c, DayData d, final Pages.Nav nav) {
        LinearLayout root = Ui.vbox(c);
        root.setFocusableInTouchMode(true); // the keyboard waits until a number is tapped
        shown = d;
        List<Training.Entry> log = d.workouts;
        Training.Goal g = Workouts.goal(c);
        Map<String, Integer> best = Training.bests(log, Long.MAX_VALUE);
        if (view != MAIN) {
            LocalDate day = day(), today = LocalDate.now();
            if (view == GOAL) {
                root.addView(goals(c, nav, g, best));
                root.addView(goal(c, nav, g, best));
                root.addView(steps(c, nav, g, best));
                root.addView(way(c, log, g));
            } else if (view == LIBRARY) {
                root.addView(page(c, d) == WARM ? drills(c) : library(c, nav));
            } else if (day.isBefore(today)) {
                past(c, root, nav, log, day, session(c, d), page(c, d));
            } else if (day.isAfter(today)) {
                planned(c, root, nav, log, g, day, session(c, d), page(c, d));
            } else {
                String show = session(c, d);
                int at = page(c, d);
                boolean first = at == (Training.warmup(show).isEmpty() ? EXERCISES : WARM);
                if (first && app.openring.data.Prefs.of(c).lowBp()) root.addView(careful(c));
                if (at == SUMMARY) {
                    root.addView(sessions(c, nav, log, show));
                    root.addView(summary(c, nav, log, day, show));
                } else root.addView(at == WARM ? warmup(c, nav, log, show) : workout(c, nav, log, g, show, false));
            }
            root.setKeepScreenOn(view == WORKOUT && day.equals(today)); // a workout is read from the floor, between sets
            return root;
        }
        Training.Plan p = plan(c, d);
        root.addView(star(c, nav, p));
        // on the page itself, not under the goal's Why and how
        TextView other = Ui.button(c, "Choose another workout", COLOR, false);
        other.setOnClickListener(chooser(c, nav, log, p.session));
        LinearLayout.LayoutParams below = Ui.matchWrap();
        below.bottomMargin = Ui.dp(c, 12);
        root.addView(other, below);
        root.addView(review(c, nav, log));
        root.addView(link(c, nav, g, best));
        root.addView(history(c, nav, log, g, p, d.facts == null ? null : d.facts.gym));
        progress(c, root, log);
        LinearLayout lib = Ui.card(c);
        lib.addView(Ui.h2(c, "Exercise library \u203a"));
        lib.addView(Ui.body(c, Training.all().size() + " exercises and " + Training.drills().size() + " warm-up drills from pull-ups to swimming, with form cues and videos"));
        lib.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(nav, LIBRARY);
            }
        });
        root.addView(lib);
        return root;
    }

    /** One line about the goal; everything about it is on its own page, as its step is part of the workouts. */
    private static View link(Context c, final Pages.Nav nav, Training.Goal g, Map<String, Integer> best) {
        int step = Training.currentStep(g, best), n = g.steps.length;
        LinearLayout card = Ui.card(c);
        card.addView(Ui.h2(c, "My goal: " + g.name + ", " + Math.round(Training.progress(g, best)) + "% \u203a"));
        card.addView(Ui.gap(c, 6));
        card.addView(new Ui.Bar(c, Training.progress(g, best) / 100, COLOR), Ui.sized(c, -1, 6));
        card.addView(Ui.gap(c, 8));
        card.addView(Ui.body(c, (step == n ? "Goal reached" : "Step " + (step + 1) + " of " + n + ": " + g.steps[step].x.name)
                + ". It is the first exercise of your workouts. Open for every step, a test or another goal."));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                fromWorkout = false;
                open(nav, GOAL);
            }
        });
        return card;
    }

    /** What last week showed and what this week does with it. */
    private static View review(Context c, final Pages.Nav nav, List<Training.Entry> log) {
        Training.Review r = Training.review(log, LocalDate.now(), ZoneId.systemDefault());
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Weekly review"));
        card.addView(Ui.gap(c, 4));
        card.addView(Ui.h2(c, r.goal));
        card.addView(Ui.gap(c, 4));
        card.addView(Ui.body(c, r.why));
        if (r.rows.isEmpty()) return card;
        final String key = "weekly review";
        boolean open = OPEN.contains(key);
        TextView more = Ui.text(c, r.rows.size() + (r.rows.size() == 1 ? " exercise" : " exercises") + ", one by one  " + (open ? "\u25b4" : "\u25be"), 14, COLOR, Ui.MEDIUM);
        more.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 8));
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!OPEN.remove(key)) OPEN.add(key);
                nav.redraw();
            }
        });
        card.addView(more, Ui.matchWrap());
        if (open) for (Training.Change ch : r.rows) {
            LinearLayout row = Ui.hbox(c);
            row.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 8));
            int color = ch.gain == 1 ? COLOR : ch.gain == -1 ? Ui.HEART : Ui.TEXT_2;
            row.addView(Ui.text(c, ch.gain == 1 ? "\u2191" : ch.gain == -1 ? "\u2193" : ch.gain == 0 ? "\u2192" : "\u2022", 20, color, Ui.MEDIUM), Ui.sized(c, 30, -2));
            LinearLayout text = Ui.vbox(c);
            text.addView(Ui.text(c, ch.x.name, 15, Ui.TEXT, Ui.MEDIUM));
            text.addView(Ui.text(c, (ch.before == null ? "First time" : ch.before.text()) + " \u2192 " + ch.after.text(), 13, Ui.TEXT_2, Ui.REGULAR));
            text.addView(Ui.text(c, ch.x.min && ch.step > 0 ? "A little more" : Training.stepText(ch.step), 13, color, Ui.REGULAR));
            row.addView(text, Ui.weight(1));
            card.addView(row, Ui.matchWrap());
        }
        return card;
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

    /** The open workout in short: what it is for, how much is done, and the way to delete it. */
    private static View summary(Context c, Pages.Nav nav, List<Training.Entry> log, LocalDate day, String session) {
        LinearLayout card = Ui.card(c);
        List<Training.Entry> mine = logged(log, day, session);
        Set<String> did = new HashSet<String>();
        for (Training.Entry e : mine) did.add(e.exercise);
        card.addView(Ui.caption(c, "This workout"));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, mine.isEmpty() ? "Nothing logged yet" : did.size() + (did.size() == 1 ? " exercise" : " exercises") + " logged", 20, Ui.TEXT, Ui.MEDIUM));
        for (String[] s : Training.sessions()) if (s[0].equals(session)) card.addView(Ui.body(c, s[2]));
        if (day.equals(LocalDate.now())) finish(c, nav, card, log, session);
        if (!mine.isEmpty()) delete(c, nav, card, mine, day, session);
        return card;
    }

    private static void delete(final Context c, final Pages.Nav nav, LinearLayout card, final List<Training.Entry> mine, final LocalDate day, final String session) {
        TextView b = Ui.button(c, "Delete this workout", Ui.HEART, false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteAll(c, nav, mine, day, session);
            }
        });
        card.addView(Ui.gap(c, 14));
        card.addView(b, Ui.matchWrap());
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
            boolean photo = Photos.get(c, d.id, 1, false) != null;
            if (photo || !d.figure.isEmpty()) out.add(new Gallery.Shot(d.id, photo ? 1 : 0, d.name, d.amount + ". " + d.cue, photo ? null : d.figure, watch(c, d.video, d.start)));
        }
        return out;
    }

    /** A drill's photo or drawing, null when it has neither. */
    private static View drillPicture(Context c, Training.Drill d, List<Gallery.Shot> set) {
        Bitmap b = Photos.get(c, d.id, 1, false);
        if (b == null && d.figure.isEmpty()) return null;
        return opens(b == null ? new Figure(c, d.figure, COLOR) : photo(c, b, ImageView.ScaleType.CENTER_CROP), d.name, d.id, b == null ? 0 : 1, set);
    }

    /** Null without a video. */
    private static Runnable watch(final Context c, final String video, final int start) {
        return video.isEmpty() ? null : new Runnable() {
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
        return Training.unit(x, n);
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
        card.addView(Ui.text(c, "An estimate that compares your best holds with the full goal. Your next step is part of every workout, as its first exercise. Finishing a session does not raise it, a longer or harder hold does. Expect months to years.", 12, Ui.TEXT_3, Ui.REGULAR));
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
        TextView which = Ui.button(c, Training.sessionName(show) + "  \u25be", COLOR, false);
        which.setContentDescription(Training.sessionName(show) + ", choose another workout");
        which.setOnClickListener(chooser(c, nav, log, show));
        card.addView(which, Ui.matchWrap());
        return card;
    }

    /** The open workout by name, with the way to another one beside it. */
    private static View which(Context c, Pages.Nav nav, List<Training.Entry> log, String show) {
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = Ui.vbox(c);
        words.addView(Ui.caption(c, "Workout today"));
        words.addView(Ui.h2(c, Training.sessionName(show)));
        row.addView(words, Ui.weight(1));
        TextView b = Ui.smallButton(c, "Change", COLOR);
        b.setContentDescription("Change to another workout");
        b.setOnClickListener(chooser(c, nav, log, show));
        row.addView(b);
        return row;
    }

    private static View.OnClickListener chooser(final Context c, final Pages.Nav nav, final List<Training.Entry> log, final String show) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choose(c, nav, log, show);
            }
        };
    }

    /** Every workout, those without gymnastic rings first. What is logged already stays where it is. */
    private static void choose(final Context c, final Pages.Nav nav, List<Training.Entry> log, final String show) {
        Training.Goal g = Workouts.goal(c);
        Map<String, String> picks = Workouts.picks(c);
        List<Sheet.Item> free = new ArrayList<Sheet.Item>(), rings = new ArrayList<Sheet.Item>();
        for (final String[] s : Training.sessions()) {
            boolean needs = Training.rings(s[0], Training.rows(log, s[0], picks, ZoneId.systemDefault()));
            (needs ? rings : free).add(new Sheet.Item(R.drawable.ic_train, COLOR, s[1], (s[0].equals(show) ? "Open now. " : "") + Training.about(g, s[0]), needs ? "With gymnastic rings" : "Without gymnastic rings", new Runnable() {
                @Override
                public void run() {
                    on = null;
                    picked = s[0];
                    open(nav, WORKOUT);
                }
            }));
        }
        free.addAll(rings);
        boolean any = !logged(log, LocalDate.now(), show).isEmpty();
        Sheet.pick(c, "Choose a workout", any ? "The sets you ticked in " + Training.sessionName(show) + " stay logged." : longDay(LocalDate.now()), free, true);
    }

    /** The end of a workout: what was done, and with exercises left the day counts as done all the same. */
    private static void finish(final Context c, final Pages.Nav nav, LinearLayout card, List<Training.Entry> log, final String session) {
        final List<Training.Entry> mine = logged(log, LocalDate.now(), session);
        if (mine.isEmpty()) return;
        TextView b = Ui.button(c, "Finish workout", COLOR, true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int sets = 0;
                Set<String> did = new HashSet<String>();
                for (Training.Entry e : mine) {
                    sets += e.sets.length;
                    did.add(e.exercise);
                }
                final int left = Training.items(session).length - Training.doneItems(session, Workouts.goal(c), did);
                final String sum = did.size() + (did.size() == 1 ? " exercise, " : " exercises, ") + sets + (sets == 1 ? " set" : " sets");
                LinearLayout box = Ui.vbox(c);
                box.addView(Ui.h1(c, "Finish workout?"));
                box.addView(Ui.gap(c, 6));
                box.addView(Ui.body(c, Training.sessionName(session) + ": " + sum + ". " + (left > 0 ? left + (left == 1 ? " exercise is" : " exercises are") + " left. Finish anyway and today counts as done." : "Everything is done. Well done.")));
                box.addView(Ui.gap(c, 16));
                final Dialog dlg = sheet(c, box);
                TextView yes = Ui.button(c, "Finish", COLOR, true), no = Ui.button(c, "Keep training", Ui.TEXT_2, false);
                yes.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg.dismiss();
                        finished(c, nav, left > 0, sum);
                    }
                });
                no.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg.dismiss();
                    }
                });
                box.addView(yes, Ui.matchWrap());
                box.addView(Ui.gap(c, 10));
                box.addView(no, Ui.matchWrap());
                dlg.show();
            }
        });
        card.addView(Ui.gap(c, 12));
        card.addView(b, Ui.matchWrap());
    }

    private static void finished(final Context c, final Pages.Nav nav, boolean early, String sum) {
        if (Cards.demo(c)) return;
        final app.openring.data.Prefs p = app.openring.data.Prefs.of(c);
        final int was = p.restDay();
        // the same mark as Not training today: the plan moves on, and what was logged counts
        if (early) p.setRestDay((int) LocalDate.now().toEpochDay());
        AutoExport.logsSoon(c);
        picked = null;
        dirty = false;
        open(nav, MAIN);
        nav.reload();
        Snack.saved(c, nav, "Workout finished: " + sum + ".", !early ? null : new Runnable() {
            @Override
            public void run() {
                p.setRestDay(was);
                AutoExport.logsSoon(c);
                nav.reload();
            }
        }, -1);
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
        View pic = drillPicture(c, d, set);
        if (pic != null) {
            LinearLayout.LayoutParams lp = Ui.sized(c, 96, 64);
            lp.setMargins(0, 0, Ui.dp(c, 12), 0);
            row.addView(pic, lp);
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
    private static View warmup(final Context c, final Pages.Nav nav, List<Training.Entry> log, String session) {
        LinearLayout card = Ui.card(c);
        card.addView(which(c, nav, log, session), Ui.matchWrap());
        card.addView(Ui.gap(c, 14));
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
        card.addView(Ui.body(c, ticked == blocks.size() ? "Warm. Your exercises are next."
                : "About " + Math.round(Training.warmup(session).size() * 0.65) + " min. Move slowly, stop at pain." + (ticked > 0 ? " " + ticked + " of " + blocks.size() + " done." : "")));
        for (View r : rows) card.addView(r);
        TextView next = Ui.button(c, "Go to the exercises", COLOR, true);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(nav, WORKOUT, EXERCISES);
            }
        });
        card.addView(Ui.gap(c, 14));
        card.addView(next, Ui.matchWrap());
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
        View pic = drillPicture(c, first, set);
        if (pic != null) head.addView(pic, Ui.sized(c, 96, 64));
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
        // on the left, where the floating buttons never cover it
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(all ? tick(c, nav, b.drills, "Undo", b.name(), false, Ui.TEXT_3, false) : tick(c, nav, b.drills, n == 1 ? "Done" : "All done", b.name(), true, COLOR, true));
        LinearLayout.LayoutParams beside = Ui.weight(1);
        beside.leftMargin = Ui.dp(c, 14);
        line.addView(Ui.text(c, all ? "\u2713 Done" : ticked > 0 ? ticked + " of " + n + " done" : "", all ? 16 : 13, all ? COLOR : Ui.TEXT_2, Ui.MEDIUM), beside);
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

    private static View workout(final Context c, final Pages.Nav nav, List<Training.Entry> log, Training.Goal g, final String show, boolean planned) {
        LinearLayout card = Ui.card(c);
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        long midnight = today.atStartOfDay(z).toEpochSecond();
        boolean easy = Training.easyWeek(log, today, z);
        String note = "";
        for (String[] s : Training.sessions()) if (s[0].equals(show)) note = s[2];
        if (planned) card.addView(Ui.caption(c, Training.sessionName(show)));
        else card.addView(which(c, nav, log, show), Ui.matchWrap());
        card.addView(Ui.gap(c, 10));
        String[][] items = Training.items(show);
        List<View> rows = new ArrayList<View>();
        Training.Review rev = Training.review(log, today, z);
        int ticked = 0, number = 0;
        double full = 0;
        String at = "";
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        final String[] ids = Training.rows(log, show, Workouts.picks(c), z);
        for (String id : ids) xs.add("skill".equals(id) ? Training.today(g, log, show, today, z).x : Training.exercise(id));
        List<Training.Exercise> pictures = new ArrayList<Training.Exercise>(xs);
        if (!planned) for (Training.Entry e : logged(log, today, show)) if (!xs.contains(Training.exercise(e.exercise))) pictures.add(Training.exercise(e.exercise));
        List<Gallery.Shot> set = shots(c, pictures);
        for (int k = 0; k < items.length; k++) {
            String[] it = items[k];
            final Training.Exercise x;
            Runnable how = null;
            String plan, badge = null, here;
            Training.Target t;
            if ("skill".equals(it[0])) {
                Training.Step s = Training.today(g, log, show, today, z);
                x = s.x;
                here = Training.skillArea(show);
                Training.Entry last = Training.last(log, x.id, midnight);
                int[] sets = Training.skillSets(s, Training.best(Training.bests(log, midnight), x.id), last == null ? null : last.sets, easy, Training.stepOf(log, today, rev, x.id, z));
                t = new Training.Target(sets, 0, false);
                plan = sets.length + (sets.length == 1 ? " set of " : " sets of ") + sets[0] + " " + unit(x, sets[0]) + ", rest 2 to 3 min. Do this first, while fresh. "
                        + s.target + " " + unit(x, s.target) + " in one set brings you to the next step.";
                badge = "Step " + (java.util.Arrays.asList(g.steps).indexOf(s) + 1) + " of " + g.steps.length + " to " + g.name + " \u203a";
            } else {
                x = Training.exercise(ids[k]);
                here = Training.area(show, x);
                final List<Training.Exercise> versions = Training.versions(show, k, ids);
                if (versions.size() > 1) {
                    final String slot = it[0];
                    badge = "Version " + (versions.indexOf(x) + 1) + " of " + versions.size() + ", easier or harder \u203a";
                    how = new Runnable() {
                        @Override
                        public void run() {
                            versions(c, nav, show, slot, x, versions);
                        }
                    };
                }
                Training.Entry last = Training.last(log, x.id, midnight);
                int move = Training.stepOf(log, today, rev, x.id, z);
                t = Training.targets(x, Integer.parseInt(it[1]), Integer.parseInt(it[2]), Integer.parseInt(it[3]), last, easy, move);
                plan = t.sets.length + (t.sets.length == 1 ? " set of " : " sets of ") + (it[2].equals(it[3]) ? it[2] : it[2] + " to " + it[3]) + " " + unit(x, 2);
                if (t.ready) plan += how == null ? ". You are at the top: try a harder version." : ". You are at the top: tap Version and swipe to a harder one.";
                else if (x.load && last == null && !x.min) {
                    plan += BODYWEIGHT.contains(x.id) ? ". Start without added weight." : ". Pick a weight that leaves two reps in reserve.";
                }
                if (last != null && move != 1 && !x.min) plan += (plan.endsWith(".") ? "" : ".") + " Weekly review: " + Training.stepText(move).toLowerCase(Locale.US) + ".";
            }
            Row row = new Row(c, nav, today, show, x, t);
            Training.Entry done = planned ? null : row.entry();
            if (done != null) {
                ticked++;
                full += Math.min(1, (double) done.sets.length / t.sets.length);
            }
            if (!here.equals(at)) rows.add(area(c, at = here));
            rows.add(row(row, ++number, plan, badge, how, Training.last(log, x.id, midnight), done, set, planned));
        }
        if (planned) {
            for (View r : rows) card.addView(r);
            return card;
        }
        // what was added on top of the plan
        List<View> extra = new ArrayList<View>();
        for (Training.Entry e : logged(log, today, show)) if (!xs.contains(Training.exercise(e.exercise))) extra.add(did(c, nav, today, e, ++number, set));
        if (!extra.isEmpty()) {
            if (items.length > 0) rows.add(area(c, "Added by you"));
            rows.addAll(extra);
        }
        if (items.length > 0) card.addView(new Ui.Bar(c, full / items.length, COLOR), Ui.sized(c, -1, 6));
        card.addView(Ui.gap(c, 10));
        card.addView(Ui.body(c, items.length > 0 && full >= items.length ? "Workout complete. Well done."
                : note + (ticked > 0 ? " This workout: " + ticked + " of " + items.length + " exercises done." : "") + (easy ? " Easy week: half the sets, same quality." : "")));
        if (items.length > 0) {
            card.addView(Ui.text(c, "Tick each set when you finish it. Tap its number to change that set, also its weight. Everything you tick is saved at once.", 12, Ui.TEXT_3, Ui.REGULAR));
        }
        for (View r : rows) card.addView(r);
        card.addView(Ui.gap(c, 14));
        card.addView(addButton(c, nav, today, show), Ui.matchWrap());
        finish(c, nav, card, log, show);
        return card;
    }

    private static final Set<String> BODYWEIGHT = new HashSet<String>(java.util.Arrays.asList("dip", "pullup", "chinup", "splitsquat", "lunge"));

    /** One set: repetitions, seconds or minutes, and its weight. */
    private static final class One {
        final int n;
        final double kg;

        One(int n, double kg) {
            this.n = n;
            this.kg = kg;
        }
    }

    /** One exercise of a workout on one day, with its sets. Every change is stored at once. */
    private static final class Row {
        final Context c;
        final Pages.Nav nav;
        final LocalDate day;
        final String session, key;
        final Training.Exercise x;
        private final Training.Target plan;

        Row(Context c, Pages.Nav nav, LocalDate day, String session, Training.Exercise x, Training.Target plan) {
            this.c = c;
            this.nav = nav;
            this.day = day;
            this.session = session;
            this.x = x;
            this.plan = plan;
            key = day + " " + session + " " + x.id;
        }

        /** What is logged, or null. */
        Training.Entry entry() {
            Training.Entry found = null;
            for (Training.Entry e : logged(shown.workouts, day, session)) if (e.exercise.equals(x.id)) found = e;
            return found;
        }

        /** The finished sets. */
        List<One> got() {
            List<One> l = new ArrayList<One>();
            Training.Entry e = entry();
            if (e != null) for (int i = 0; i < e.sets.length; i++) l.add(new One(e.sets[i], e.kgAt(i)));
            return l;
        }

        /** The sets still to do. */
        List<One> left() {
            List<One> got = got();
            int n = got.size();
            List<One> l = LEFT.get(key);
            if (l != null && LEFT_AT.get(key) == n) return new ArrayList<One>(l);
            l = new ArrayList<One>();
            // with one weight planned for all, what was really used goes on
            for (int i = n; i < plan.sets.length; i++) l.add(new One(plan.sets[i], n > 0 && plan.kgs == null ? got.get(n - 1).kg : plan.kgAt(i)));
            return l;
        }

        /** The weight for one more set. */
        double kg() {
            List<One> got = got();
            return got.isEmpty() ? plan.kg : got.get(got.size() - 1).kg;
        }

        private void keep(int done, List<One> left) {
            LEFT.put(key, left);
            LEFT_AT.put(key, done);
        }

        void store(List<One> sets, List<One> left) {
            if (Cards.demo(c)) return;
            if (sets.size() > 12) {
                Snack.show(c, Snack.WARN, "An exercise can have 12 sets at most.");
                return;
            }
            int[] n = new int[sets.size()];
            double[] kgs = new double[n.length];
            double kg = 0;
            for (int i = 0; i < n.length; i++) {
                n[i] = sets.get(i).n;
                kg = Math.max(kg, kgs[i] = sets.get(i).kg);
            }
            Training.Entry e = entry();
            if (e != null) Workouts.change(c, e, n.length == 0 ? null : n, kg, kgs);
            else if (n.length > 0 && day.equals(LocalDate.now())) Workouts.add(c, session, x.id, n, kg, kgs);
            else if (n.length > 0) Workouts.addOn(c, day.atTime(12, 0).atZone(ZoneId.systemDefault()).toEpochSecond(), session, x.id, n, kg, kgs);
            keep(n.length, left);
            Workouts.refresh(c, shown.workouts);
            AutoExport.logsSoon(c);
            if (view == WORKOUT) {
                picked = session;
                dirty = true; // the page itself is loaded again on the way back
                nav.redraw();
            } else {
                nav.reload();
            }
        }

        /** Ticks one set off, or takes its tick back. */
        void tick(int i) {
            List<One> got = got(), left = left();
            if (i < got.size()) left.add(0, got.remove(i));
            else got.add(left.remove(i - got.size()));
            store(got, left);
        }

        void all() {
            List<One> got = got();
            got.addAll(left());
            store(got, new ArrayList<One>());
        }

        /** One more finished set; it takes the place of the next one to do. */
        void did(int value) {
            List<One> got = got(), left = left();
            got.add(new One(value, left.isEmpty() ? kg() : left.get(0).kg));
            if (!left.isEmpty()) left.remove(0);
            store(got, left);
        }

        private int wheels() {
            return x.hold ? Pickers.SECONDS : x.min ? Pickers.MINUTES : Pickers.REPS;
        }

        /** Every set has its own weight; a distance belongs to the exercise as a whole. */
        boolean weighs() {
            return x.load && !x.min;
        }

        /** The numbers of one set on wheels, with its weight and which sets get that. */
        void change(final int i) {
            final int done = got().size(), all = done + left().size();
            One now = i < done ? got().get(i) : left().get(i - done);
            Pickers.set(c, x.name, "Set " + (i + 1) + (i < done ? ", done" : ""), wheels(), now.n, weighs() ? now.kg : -1, COLOR, Math.max(i + 1, done) < all, new Pickers.Set() {
                @Override
                public void picked(int n, double kg, boolean next) {
                    List<One> got = got(), left = left();
                    int at = i - got.size();
                    if (at >= left.size()) return;
                    double w = weighs() ? kg : at < 0 ? got.get(i).kg : left.get(at).kg;
                    if (next && weighs()) for (int k = Math.max(0, at); k < left.size(); k++) left.set(k, new One(left.get(k).n, w));
                    if (at < 0) {
                        got.set(i, new One(n, w));
                        store(got, left);
                    } else {
                        left.set(at, new One(n, w));
                        keep(got.size(), left);
                        nav.redraw();
                    }
                }
            }, null, null);
        }

        /** One more set, already done. */
        void more() {
            if (x.done) {
                if (entry() == null) did(1);
                return;
            }
            List<One> got = got();
            Training.Entry last = Training.last(shown.workouts, x.id, Long.MAX_VALUE);
            int now = !got.isEmpty() ? got.get(got.size() - 1).n : last != null ? last.best() : x.reps() ? 10 : 30;
            boolean timed = x.hold && day.equals(LocalDate.now());
            Pickers.set(c, x.name, "Set " + (got.size() + 1) + ", how " + (x.reps() ? "many reps" : "long") + "?", wheels(), now, weighs() ? kg() : -1, COLOR, false, new Pickers.Set() {
                @Override
                public void picked(int n, double kg, boolean next) {
                    List<One> done = got();
                    done.add(new One(n, weighs() ? kg : kg()));
                    store(done, left());
                }
            }, timed ? "Use the timer instead" : null, timed ? new Runnable() {
                @Override
                public void run() {
                    timer();
                }
            } : null);
        }

        /** How far, for all of it. */
        void distance() {
            Pickers.amount(c, x.name, "How far?", Pickers.KM, kg(), COLOR, new Pickers.Amount() {
                @Override
                public void picked(double v) {
                    List<One> got = got(), left = left();
                    for (int i = 0; i < got.size(); i++) got.set(i, new One(got.get(i).n, v));
                    for (int i = 0; i < left.size(); i++) left.set(i, new One(left.get(i).n, v));
                    if (!got.isEmpty()) store(got, left);
                    else {
                        keep(0, left);
                        nav.redraw();
                    }
                }
            }, null, null);
        }

        /** Times one set after the other, with the rest between them. The clock only fills in the wheel: what was really held is yours to say. */
        void timer() {
            final LinearLayout box = Ui.vbox(c), ask = Ui.vbox(c);
            box.addView(Ui.h1(c, x.name));
            final TextView say = Ui.body(c, "");
            box.addView(say);
            box.addView(Ui.gap(c, 12));
            final HoldTimer[] clock = new HoldTimer[1];
            // the next set; after one that was saved the rest starts by itself
            final class Next {
                void set(boolean rest) {
                    List<One> got = got(), left = left();
                    int n = got.size();
                    ask.removeAllViews();
                    ask.setVisibility(View.GONE);
                    clock[0].setVisibility(View.VISIBLE);
                    String before = n == 0 ? "" : "Set " + n + " is saved: " + got.get(n - 1).n + " s. ";
                    say.setText(before + (left.isEmpty() ? n == 0 ? "Set 1" : "All sets are done. You can still add one." : "Next is set " + (n + 1) + " of " + (n + left.size()) + ", aim for " + left.get(0).n + " s."));
                    clock[0].next("Start set " + (n + 1), left.isEmpty() ? 0 : left.get(0).n);
                    if (rest && !left.isEmpty()) clock[0].rest();
                }
            }
            final Next next = new Next();
            clock[0] = new HoldTimer(c, new HoldTimer.Done() {
                @Override
                public void held(int seconds) {
                    int n = got().size();
                    clock[0].setVisibility(View.GONE);
                    ask.setVisibility(View.VISIBLE);
                    say.setText("The timer ran " + seconds + " s. How long did you really hold set " + (n + 1) + "?");
                    final Pickers.Wheels w = new Pickers.Wheels(c, Pickers.SECONDS, seconds);
                    ask.addView(w, Ui.matchWrap());
                    TextView save = Ui.button(c, "Save set " + (n + 1) + (left().size() > 1 ? " and rest" : ""), COLOR, true), again = Ui.button(c, "Do not count it", Ui.TEXT_2, false);
                    save.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            did((int) w.value());
                            next.set(true);
                        }
                    });
                    again.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            next.set(false);
                        }
                    });
                    ask.addView(save, Ui.matchWrap());
                    ask.addView(Ui.gap(c, 10));
                    ask.addView(again, Ui.matchWrap());
                }
            });
            box.addView(clock[0], Ui.matchWrap());
            box.addView(ask, Ui.matchWrap());
            next.set(false);
            Dialog dlg = sheet(c, box);
            dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            dlg.show();
        }
    }

    /** One field per set: its number and weight open the wheels, its circle ticks it off. Below: distance, timer, and all at once. */
    private static View sets(final Row r) {
        final Context c = r.c;
        final List<One> got = r.got(), left = r.left(), all = new ArrayList<One>(got);
        all.addAll(left);
        int n = all.size(), cells = n + (r.x.done || n >= 12 ? 0 : 1);
        LinearLayout box = Ui.vbox(c), line = null;
        for (int k = 0; k < cells; k++) {
            if (k % 5 == 0) {
                line = Ui.hbox(c);
                line.setWeightSum(5);
                line.setGravity(Gravity.TOP);
                line.setPadding(0, 0, 0, Ui.dp(c, 8));
                box.addView(line, Ui.matchWrap());
            }
            final int i = k;
            final boolean plus = k == n, done = k < got.size();
            LinearLayout cell = Ui.vbox(c);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView val = Ui.text(c, plus ? "+" : r.x.done ? "\u2022" : String.valueOf(all.get(k).n), 19, plus ? Ui.OXY : Ui.TEXT, Ui.MEDIUM);
            String kg = plus || !r.weighs() ? "" : all.get(k).kg > 0 ? Training.kg(all.get(k).kg) + " kg" : "+ kg";
            if (!kg.isEmpty()) {
                android.text.SpannableString two = new android.text.SpannableString(val.getText() + "\n" + kg);
                int from = two.length() - kg.length();
                two.setSpan(new android.text.style.AbsoluteSizeSpan(12, true), from, two.length(), 0);
                two.setSpan(new android.text.style.ForegroundColorSpan(Ui.TEXT_2), from, two.length(), 0);
                val.setText(two);
            }
            val.setGravity(Gravity.CENTER);
            val.setBackground(Ui.input(c));
            val.setContentDescription(plus ? "Add a set of " + r.x.name : "Set " + (k + 1) + " of " + r.x.name + ": " + all.get(k).n + " " + unit(r.x, 2) + (all.get(k).kg > 0 && r.weighs() ? " with " + kg : "") + ", change");
            if (plus || !r.x.done) val.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (plus) r.more();
                    else r.change(i);
                }
            });
            cell.addView(val, Ui.sized(c, -1, r.weighs() ? 58 : 46));
            if (!plus) {
                TextView tick = Ui.text(c, "\u2713", 18, done ? Ui.BG : Ui.TEXT_3, Ui.MEDIUM);
                tick.setGravity(Gravity.CENTER);
                android.graphics.drawable.GradientDrawable round = Ui.rounded(done ? COLOR : 0, Ui.dp(c, 21));
                if (!done) round.setStroke(Ui.dp(c, 2), Ui.TEXT_3);
                tick.setBackground(round);
                tick.setContentDescription("Set " + (k + 1) + " of " + r.x.name + (done ? " is done" : ": done"));
                tick.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        r.tick(i);
                    }
                });
                LinearLayout.LayoutParams lp = Ui.sized(c, 42, 42);
                lp.setMargins(0, Ui.dp(c, 6), 0, 0);
                cell.addView(tick, lp);
            }
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.setMargins(0, 0, Ui.dp(c, 6), 0);
            line.addView(cell, lp);
        }
        LinearLayout act = Ui.hbox(c);
        if (r.x.load && r.x.min) {
            double km = all.isEmpty() ? r.kg() : all.get(0).kg;
            act.addView(small(c, km > 0 ? Training.kg(km) + " km" : "+ km", Ui.TEXT, "Distance of " + r.x.name, new Runnable() {
                @Override
                public void run() {
                    r.distance();
                }
            }));
        }
        if (r.x.hold && r.day.equals(LocalDate.now())) {
            act.addView(small(c, "Timer", Ui.TEXT, "Timer for " + r.x.name, new Runnable() {
                @Override
                public void run() {
                    r.timer();
                }
            }));
        }
        act.addView(new View(c), Ui.weight(1));
        final Training.Entry e = r.entry();
        if (e != null && got.size() >= r.plan.sets.length) {
            act.addView(small(c, "Delete", Ui.HEART, "Delete " + r.x.name, new Runnable() {
                @Override
                public void run() {
                    delete(c, r.nav, e, null);
                }
            }));
        }
        if (!left.isEmpty()) {
            TextView every = Ui.button(c, left.size() == 1 ? "Done" : "All done", COLOR, got.isEmpty());
            every.setContentDescription("All sets of " + r.x.name + " done");
            every.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    r.all();
                }
            });
            act.addView(every);
        }
        box.addView(act, Ui.matchWrap());
        return box;
    }

    private static TextView small(Context c, String word, int color, String label, final Runnable run) {
        TextView b = Ui.smallButton(c, word, color);
        b.setContentDescription(label);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                run.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, Ui.dp(c, 8), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** One exercise of the workout: what to do, how it went last time, and its sets. */
    private static View row(final Row r, int number, String plan, String badge, final Runnable versions, Training.Entry last, Training.Entry done, List<Gallery.Shot> set, boolean planned) {
        final Context c = r.c;
        final Training.Exercise x = r.x;
        LinearLayout all = Ui.vbox(c);
        all.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6));
        if (badge != null) {
            TextView b = Ui.text(c, badge, 13, COLOR, Ui.MEDIUM);
            b.setPadding(0, 0, 0, Ui.dp(c, 8));
            b.setContentDescription(versions == null ? badge + " Open my goal" : badge + " versions of " + x.name);
            if (versions != null) b.setBackground(Ui.touch(c, 10));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (versions != null) {
                        versions.run();
                        return;
                    }
                    fromWorkout = true;
                    open(r.nav, GOAL);
                }
            });
            all.addView(b, Ui.matchWrap());
        }
        LinearLayout head = Ui.hbox(c);
        head.setBackgroundResource(android.R.drawable.list_selector_background);
        head.addView(picture(c, x, x.photos, COLOR, false, set), Ui.sized(c, 96, 64));
        LinearLayout text = Ui.vbox(c);
        text.setPadding(Ui.dp(c, 12), 0, 0, 0);
        text.addView(Ui.text(c, number + ". " + x.name, 15, Ui.TEXT, Ui.MEDIUM));
        text.addView(Ui.text(c, plan, 13, Ui.TEXT_2, Ui.REGULAR));
        if (done != null) text.addView(Ui.text(c, "\u2713 " + done.text() + (done.mac ? ", on your Mac" : ""), 14, COLOR, Ui.MEDIUM));
        text.addView(Ui.text(c, (last == null ? "Not logged yet" : "Last: " + last.text()) + ". Tap for how to", 12, Ui.TEXT_3, Ui.REGULAR));
        head.addView(text, Ui.weight(1));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (versions != null) versions.run();
                else exercise(c, r.nav, x, false);
            }
        });
        all.addView(head);
        if (planned) return all;
        all.addView(Ui.gap(c, 10));
        all.addView(sets(r), Ui.matchWrap());
        return all;
    }

    /** One logged exercise: every set can still be changed, and more can be added. */
    private static View did(final Context c, final Pages.Nav nav, LocalDate day, Training.Entry e, int number, List<Gallery.Shot> set) {
        final Training.Exercise x = Training.exercise(e.exercise);
        LinearLayout all = Ui.vbox(c);
        all.setPadding(0, Ui.dp(c, 14), 0, Ui.dp(c, 6));
        LinearLayout head = Ui.hbox(c);
        head.addView(picture(c, x, x.photos, COLOR, false, set), Ui.sized(c, 96, 64));
        LinearLayout text = Ui.vbox(c);
        text.setPadding(Ui.dp(c, 12), 0, 0, 0);
        text.addView(Ui.text(c, number + ". " + x.name, 15, Ui.TEXT, Ui.MEDIUM));
        text.addView(Ui.text(c, "\u2713 " + e.text(), 15, COLOR, Ui.MEDIUM));
        text.addView(Ui.text(c, e.mac ? "Logged on your Mac" : "Logged on this phone", 12, Ui.TEXT_3, Ui.REGULAR));
        head.addView(text, Ui.weight(1));
        all.addView(head);
        all.addView(Ui.gap(c, 10));
        all.addView(sets(new Row(c, nav, day, e.session, x, new Training.Target(new int[0], e.kg, false))), Ui.matchWrap());
        return all;
    }

    /** The workout of a day that is over. */
    private static void past(final Context c, LinearLayout root, final Pages.Nav nav, List<Training.Entry> log, final LocalDate day, String show, int at) {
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
        if (at == SUMMARY) {
            if (!mine.isEmpty()) delete(c, nav, top, mine, day, show);
            root.addView(top);
            return;
        }
        LinearLayout card = Ui.card(c);
        if (!mine.isEmpty()) card.addView(Ui.caption(c, "What you did"));
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>();
        for (Training.Entry e : mine) xs.add(Training.exercise(e.exercise));
        List<Gallery.Shot> set = shots(c, xs);
        int n = 0;
        for (Training.Entry e : mine) card.addView(did(c, nav, day, e, ++n, set));
        if (mine.isEmpty()) card.addView(Ui.body(c, "Nothing logged yet. Tap Add exercise to log what you did. An empty day is not kept."));
        card.addView(Ui.gap(c, 12));
        card.addView(addButton(c, nav, day, show), Ui.matchWrap());
        root.addView(card);
    }

    /** What is suggested for a day to come: to read, nothing to tick. */
    private static void planned(Context c, LinearLayout root, Pages.Nav nav, List<Training.Entry> log, Training.Goal g, LocalDate day, String show, int at) {
        if (at == EXERCISES) {
            root.addView(workout(c, nav, log, g, show, true));
            return;
        }
        LinearLayout top = Ui.card(c);
        top.addView(Ui.caption(c, "Planned workout"));
        top.addView(Ui.h1(c, longDay(day)));
        top.addView(Ui.body(c, Training.sessionName(show) + ". You can tick exercises off on the day itself. To train now, tap Do it today."));
        root.addView(top);
    }

    /** Takes back what was stored last; null for a change to an entry of the Mac, which keeps its own log. */
    private static Runnable back;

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

    private static View way(Context c, List<Training.Entry> log, Training.Goal g) {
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
        return Pages.chartCard(c, "Way to: " + g.name, new Charts.LineChart(c, line, Double.NaN, Double.NaN, COLOR)
                .daily(today, 180).range(0, 100).unit("%").empty("Log your first hold for this goal to start this line"), null);
    }

    private static void progress(Context c, LinearLayout root, List<Training.Entry> log) {
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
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
            tiles.add(Ui.stat(c, x.name, top.kg > 0 ? Training.kg(top.kgAt(top.top())) : String.valueOf(top.best()),
                    top.kg > 0 ? "kg x " + top.sets[top.top()] : x.hold ? "s" : "reps", COLOR,
                    top == first ? "Best set so far" : "First: " + (first.kg > 0 ? Training.kg(first.kgAt(first.top())) + " kg x " + first.sets[first.top()] : String.valueOf(first.best()))));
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
        int t = e.top();
        return e.kg > 0 ? 1000 + e.kgAt(t) * (1 + e.sets[t] / 30.0) : e.best();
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

        if (s.cardio > 0) card.addView(Ui.statRow(c, Ui.stat(c, "Cardio and sport", String.valueOf(s.cardio), "min", COLOR)));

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
        List<Training.Exercise> sorted = new ArrayList<Training.Exercise>();
        for (String[] a : Training.areas()) for (Training.Exercise x : Training.all()) if (x.area.equals(a[0])) sorted.add(x);
        List<Gallery.Shot> set = shots(c, sorted);
        String at = "";
        for (final Training.Exercise x : sorted) {
            String here = Training.area("", x);
            if (!here.equals(at)) card.addView(area(c, at = here));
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

    /** Opens in Brave. Healthbase itself has no internet access; without Brave, whatever opens links. */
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
        if (!x.video.isEmpty()) {
            box.addView(Ui.gap(c, 12));
            box.addView(video(c, x.video, x.start, x.by), Ui.matchWrap());
        }
        if (!x.photoBy.isEmpty() && Photos.get(c, x.id, 1, false) != null) {
            box.addView(Ui.gap(c, 8));
            box.addView(Ui.text(c, "Photo: " + x.photoBy, 12, Ui.TEXT_3, Ui.REGULAR));
        }
    }

    /** The pictures of an exercise, large. */
    private static void pictures(Context c, LinearLayout box, Training.Exercise x) {
        for (int n = 1; n <= x.photos; n++) {
            boolean photo = Photos.get(c, x.id, n, false) != null;
            if (photo && x.photos == 2) box.addView(Ui.caption(c, n == 1 ? "Start" : "End"));
            box.addView(picture(c, x, n, COLOR, true, shots(c, java.util.Collections.singletonList(x))), Ui.sized(c, -1, 200));
            box.addView(Ui.gap(c, 8));
            if (!photo) break; // one drawing holds both positions
        }
    }

    /** The easier and harder versions of an exercise, one at a time: swipe or use the arrows, then choose the one to do. */
    private static void versions(final Context c, final Pages.Nav nav, final String session, final String slot, final Training.Exercise now, final List<Training.Exercise> all) {
        final LinearLayout page = Ui.vbox(c);
        final int[] at = {all.indexOf(now)};
        final Dialog[] dlg = new Dialog[1];
        final class Show {
            void draw() {
                final Training.Exercise x = all.get(at[0]);
                page.removeAllViews();
                LinearLayout head = Ui.hbox(c);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(arrow("\u2039", "Easier version", -1), Ui.sized(c, 48, 48));
                TextView where = Ui.text(c, "Version " + (at[0] + 1) + " of " + all.size() + (at[0] == 0 ? ", the easiest" : at[0] == all.size() - 1 ? ", the hardest" : ""), 14, Ui.TEXT_2, Ui.MEDIUM);
                where.setGravity(Gravity.CENTER);
                head.addView(where, Ui.weight(1));
                head.addView(arrow("\u203a", "Harder version", 1), Ui.sized(c, 48, 48));
                page.addView(head, Ui.matchWrap());
                page.addView(Ui.h1(c, x.name));
                Training.Entry last = Training.last(shown.workouts, x.id, Long.MAX_VALUE);
                page.addView(Ui.text(c, last == null ? "Not logged yet" : "Last: " + last.text(), 13, Ui.TEXT_2, Ui.REGULAR));
                page.addView(Ui.gap(c, 10));
                pictures(c, page, x);
                TextView use = Ui.button(c, x == now ? "\u2713 This is your version" : "Do this version", COLOR, x != now);
                use.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg[0].dismiss();
                        if (x == now) return;
                        Workouts.pick(c, session, slot, x.id);
                        nav.redraw();
                    }
                });
                page.addView(use, Ui.matchWrap());
                page.addView(Ui.gap(c, 12));
                page.addView(Ui.text(c, "Swipe left for harder, right for easier. Your choice stays for this workout until you change it.", 12, Ui.TEXT_3, Ui.REGULAR));
                page.addView(Ui.gap(c, 8));
                addHowTo(c, page, x);
            }

            void turn(int by) {
                int to = at[0] + by;
                if (to < 0 || to >= all.size()) return;
                at[0] = to;
                draw();
            }

            private TextView arrow(String sign, String label, final int by) {
                boolean can = at[0] + by >= 0 && at[0] + by < all.size();
                TextView b = Ui.text(c, sign, 28, can ? COLOR : Ui.TEXT_3, Ui.REGULAR);
                b.setGravity(Gravity.CENTER);
                b.setBackground(Ui.touch(c, 24));
                b.setContentDescription(label);
                b.setEnabled(can);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        turn(by);
                    }
                });
                return b;
            }
        }
        final Show show = new Show();
        show.draw();
        dlg[0] = sheet(c, new Swipe(c, page, page, new Swipe.Turn() {
            @Override
            public boolean can(int by) {
                return at[0] + by >= 0 && at[0] + by < all.size();
            }

            @Override
            public void turn(int by) {
                show.turn(by);
            }
        }));
        dlg[0].show();
    }

    /** How an exercise is done and, for the steps of a goal, a place to log a best set. */
    private static void exercise(final Context c, final Pages.Nav nav, final Training.Exercise x, boolean log) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h1(c, x.name));
        box.addView(Ui.gap(c, 8));
        pictures(c, box, x);
        final Dialog dlg = sheet(c, box);
        if (log) {
            final Row row = new Row(c, nav, LocalDate.now(), "skill", x, new Training.Target(new int[0], 0, false));
            if (x.hold) {
                TextView time = Ui.button(c, "Use the timer", COLOR, true);
                time.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dlg.dismiss();
                        row.timer();
                    }
                });
                box.addView(time, Ui.matchWrap());
                box.addView(Ui.gap(c, 10));
            }
            TextView pick = Ui.button(c, x.hold ? "Choose seconds" : "Choose reps", COLOR, !x.hold);
            pick.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dlg.dismiss();
                    row.more();
                }
            });
            box.addView(pick, Ui.matchWrap());
            box.addView(Ui.gap(c, 16));
        }
        addHowTo(c, box, x);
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
                Workouts.change(c, e, null, 0, null);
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
                    Workouts.change(c, e, null, 0, null);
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
                    Training.Entry last = Training.last(shown.workouts, x.id, Long.MAX_VALUE);
                    new Row(c, nav, day, session, x, new Training.Target(new int[0], last == null || x.min ? 0 : last.kg, false)).more();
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

    private static void add(Context c, Pages.Nav nav, LocalDate day, String session) {
        List<Training.Exercise> xs = new ArrayList<Training.Exercise>(Training.all());
        List<Training.Entry> has = new ArrayList<Training.Entry>();
        for (Training.Exercise x : xs) {
            Training.Entry e = null;
            for (Training.Entry l : logged(shown.workouts, day, session)) if (l.exercise.equals(x.id)) e = l;
            has.add(e);
        }
        Sheet.pick(c, "Add an exercise", longDay(day) + ", " + Training.sessionName(session), items(c, nav, day, session, xs, has), true);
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

    /** The clearly visible way to log something that is not in the plan. */
    private static View addButton(final Context c, final Pages.Nav nav, final LocalDate day, final String session) {
        TextView b = Ui.button(c, "+ Add another exercise", Ui.OXY, false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                add(c, nav, day, session);
            }
        });
        return b;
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
