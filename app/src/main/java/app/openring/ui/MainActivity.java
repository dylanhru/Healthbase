package app.openring.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

import app.openring.R;
import app.openring.ble.RingManager;
import app.openring.core.analysis.NorthStar;
import app.openring.data.Prefs;
import app.openring.sync.SyncJob;
import app.openring.sync.SyncService;

/** Home: date navigation, the tabs (the later ones behind More) and the sync status strip. */
public final class MainActivity extends Activity implements RingManager.Listener, Pages.Nav {
    private LocalDate date = LocalDate.now();
    int tab = Pages.TODAY;
    /** Whether the person started the sync that runs, and the last one that was told about. */
    private boolean asked;
    private long toldSync;
    /** What was there at the last look, for the message about what came in. Kept while the app is. */
    private static java.util.Map<String, String[]> seenLogs;
    private static java.util.List<app.openring.core.analysis.FoodLog.Entry> seenNotes;
    private ScrollView scroll;
    private Pull pull;
    private TextView pageLabel, dateLabel, statusText;
    private ImageView before, after, back, forward;
    private ProgressBar statusBar;
    private LinearLayout statusStrip;
    private LinearLayout nav;
    private boolean wasBusy;
    private DayData data;
    private int loadToken;
    private boolean askedPermissions;
    /** True until the person picks a date: the screen then follows the newest day with data. */
    private boolean autoDate = true;

    private static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_sleep, R.drawable.ic_readiness, R.drawable.ic_activity, R.drawable.ic_heart, R.drawable.ic_screen, R.drawable.ic_combined,
            R.drawable.ic_caffeine, R.drawable.ic_live, R.drawable.ic_train, R.drawable.ic_food, R.drawable.ic_feedback};
    private static final String[] LABELS = {"Overview", "Sleep", "Ready", "Activity", "Body", "Screen Time", "All", "Caffeine", "Live data", "Train", "Food", "Feedback"};
    private static final int[] COLORS = {Ui.TEXT, Ui.SLEEP, Ui.READY, Ui.ACTIVE, Ui.HEART, Ui.OXY, Ui.TEXT, Pages.CAFFEINE_COLOR, Ui.HEART, TrainPage.COLOR, FoodPage.COLOR, FeedbackPage.COLOR};
    /** The order they are shown in: the footer first, then the More sheet; the numbers stay because the screen test opens tabs by them. */
    private static final int[] ORDER = {Pages.TODAY, Pages.TRAIN, Pages.FOOD, Pages.SLEEP, Pages.LIVE, Pages.CAFFEINE, Pages.READINESS, Pages.ACTIVITY, Pages.BODY, Pages.SCREEN, Pages.COMBINED, Pages.FEEDBACK};
    /** How many of them have their own place in the footer; the rest are listed in the More sheet. */
    private static final int FOOTER_TABS = 4;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Object last = getLastNonConfigurationInstance();
        // recreated without the state handed over: Android ended the app in the meantime
        boolean restored = b != null && !(last instanceof DemoRun);
        if (last instanceof DemoRun) demoRun = (DemoRun) last;
        demoRun.owner = this;
        if (b != null) {
            tab = b.getInt("tab", Pages.TODAY);
            String d = b.getString("date");
            if (d != null) date = LocalDate.parse(d);
            autoDate = b.getBoolean("auto", true);
        } else {
            // only on a fresh start: a turned screen keeps its tab and date and does not start
            // the demo or open Settings again (issue #29)
            handleExtras(getIntent());
        }
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);

        LinearLayout root = Ui.vbox(this);
        root.setBackgroundColor(Ui.BG);

        // header: date navigation; Sync and Settings are in the More sheet
        LinearLayout header = Ui.hbox(this);
        int p = Ui.dp(this, 12);
        header.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 4));
        // the pages you came from on the left, the days on the right
        LinearLayout hops = Ui.hbox(this);
        hops.setBackground(Ui.rounded(Ui.alpha(0xFFFFFFFF, 0.08f), Ui.dp(this, 21)));
        hops.addView(back = (ImageView) iconButton(R.drawable.ic_back, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (trail.older()) hop(-1);
                else TrainPage.back(MainActivity.this);
            }
        }));
        hops.addView(forward = (ImageView) iconButton(R.drawable.ic_back, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hop(1);
            }
        }));
        back.setContentDescription("Back to the page before");
        forward.setContentDescription("Forward to the next page");
        forward.setScaleX(-1);
        header.addView(hops);
        header.addView(before = (ImageView) iconButton(R.drawable.ic_chevron_left, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stepDay(date.minusDays(1));
            }
        }));
        LinearLayout titles = Ui.vbox(this); // the page, and under it the day
        pageLabel = Ui.text(this, "", 20, Ui.TEXT, Ui.MEDIUM);
        pageLabel.setGravity(Gravity.CENTER);
        pageLabel.setSingleLine(true);
        titles.addView(pageLabel, Ui.matchWrap());
        LinearLayout dates = Ui.hbox(this);
        dates.setGravity(Gravity.CENTER);
        dateLabel = Ui.text(this, "", 13, Ui.TEXT_2, Ui.REGULAR);
        dateLabel.setSingleLine(true);
        dateLabel.setPadding(Ui.dp(this, 8), Ui.dp(this, 5), Ui.dp(this, 8), Ui.dp(this, 5));
        dateLabel.setBackground(Ui.touch(this, 10));
        dateLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (subPage() != null) return;
                Pickers.day(MainActivity.this, "Go to a day", date.isAfter(LocalDate.now()) ? LocalDate.now() : date, LocalDate.now(), tab == Pages.TODAY || tab == Pages.COMBINED ? Ui.OXY : COLORS[tab], new Pickers.Day() {
                    @Override
                    public void picked(LocalDate d) {
                        if (d.equals(LocalDate.now())) toToday();
                        else if (!d.equals(date)) stepDay(d);
                    }
                });
            }
        });
        dates.addView(dateLabel);
        toToday = Ui.text(this, "Today", 12, Ui.OXY, Ui.MEDIUM);
        toToday.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        toToday.setBackground(Ui.rounded(Ui.alpha(Ui.OXY, 0.16f), Ui.dp(this, 13)));
        toToday.setContentDescription("Go to today");
        toToday.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toToday();
            }
        });
        dates.addView(toToday);
        titles.addView(dates, Ui.matchWrap());
        header.addView(titles, Ui.weight(1));
        header.addView(after = (ImageView) iconButton(R.drawable.ic_chevron_right, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!date.isBefore(LocalDate.now())) return;
                stepDay(date.plusDays(1));
            }
        }));
        root.addView(header);

        // status strip
        statusStrip = Ui.vbox(this);
        statusStrip.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 6));
        statusText = Ui.text(this, "", 12, Ui.TEXT_2, Ui.REGULAR);
        statusText.setGravity(Gravity.CENTER);
        statusStrip.addView(statusText);
        statusBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        statusBar.setProgressTintList(ColorStateList.valueOf(Ui.SLEEP));
        statusBar.setProgressBackgroundTintList(ColorStateList.valueOf(Ui.LINE));
        statusBar.setMax(1000);
        statusStrip.addView(statusBar, Ui.sized(this, -1, 4));
        root.addView(statusStrip);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        pull = new Pull(this, scroll, new Runnable() {
            @Override
            public void run() {
                sync();
            }
        });
        root.addView(pull, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // the footer floats over the page as a glass pill; on a tablet it stays as wide as on a phone
        final android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        // a swipe presses the arrow of that side; a page inside a tab has no arrows
        Swipe days = new Swipe(this, root, scroll, new Swipe.Turn() {
            @Override
            public void turn(int by) {
                swiped = true;
                (by > 0 ? after : before).performClick();
                swiped = false;
            }

            @Override
            public boolean can(int by) {
                return dated() && (by < 0 || date.isBefore(LocalDate.now()));
            }
        });
        frame.addView(days, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        nav = new GlassBar(this, scroll);
        int side = Ui.dp(this, 6);
        nav.setPadding(side, side, side, side);
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24), Ui.dp(this, 480)),
                Ui.dp(this, 66), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        np.bottomMargin = Ui.dp(this, 10);
        frame.addView(nav, np);
        fab = Ui.hbox(this);
        fab.setClipToOutline(true); // each half lights up inside the round ends
        dock = Ui.hbox(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setClipChildren(false);
        dock.setClipToPadding(false);
        dock.addView(fab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 52)));
        ImageView mic = Dictation.button(this, 60);
        mic.setElevation(Ui.dp(this, 10));
        mic.setContentDescription("Speak");
        mic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TellCard.open(MainActivity.this, MainActivity.this, true);
            }
        });
        ((LinearLayout.LayoutParams) mic.getLayoutParams()).leftMargin = Ui.dp(this, 10);
        dock.addView(mic);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        fp.setMargins(0, 0, Ui.dp(this, 16), Ui.dp(this, 84));
        frame.addView(dock, fp);
        footer();
        scroll.getViewTreeObserver().addOnScrollChangedListener(new android.view.ViewTreeObserver.OnScrollChangedListener() {
            @Override
            public void onScrollChanged() {
                movedAt = android.os.SystemClock.uptimeMillis();
                narrow();
            }
        });
        setContentView(frame);
        // while the keyboard is open the footer would cover the box being typed in
        frame.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                android.graphics.Rect r = new android.graphics.Rect();
                frame.getWindowVisibleDisplayFrame(r);
                int want = frame.getRootView().getHeight() - r.bottom > Ui.dp(MainActivity.this, 160) ? View.GONE : View.VISIBLE;
                if (nav.getVisibility() != want) {
                    nav.setVisibility(want);
                    dock.setVisibility(want);
                }
            }
        });
        if (demoRun.running) {
            // a preparation started before the phone was turned: show its progress again
            preparingDemo = true;
            showDemoDialog();
        } else if (restored && Prefs.of(this).demo()) {
            startDemo(false);
        }
    }

    /**
     * Demo preparation that outlives a turned screen (issue #29), handed to the new screen like
     * SetupActivity's restore. The task reports to whichever screen is attached now.
     */
    static final class DemoRun {
        MainActivity owner;
        /** Message shown now, null while nothing needs to be shown. */
        String step;
        boolean running;
    }

    private DemoRun demoRun = new DemoRun();
    private android.app.ProgressDialog demoDialog;

    @Override
    public Object onRetainNonConfigurationInstance() {
        return demoRun;
    }

    @Override
    protected void onDestroy() {
        if (demoDialog != null) {
            demoDialog.dismiss();
            demoDialog = null;
        }
        if (demoRun.owner == this) demoRun.owner = null;
        super.onDestroy();
    }

    private boolean preparingDemo;
    /** Scroll position to return to while stepping through days, -1 when none is pending. */
    private int wantedY = -1;
    /** The page's one main action and the plus, and the row above the footer with these and the microphone. */
    private LinearLayout fab, dock;
    /** Where the Train page was left for a page inside it, and whether one is open. */
    private int trainY;
    private boolean insideTab;

    /** Only there on another day. */
    private TextView toToday;
    /** The newest day with data, as text. */
    private String newestDay;

    private void toToday() {
        LocalDate now = LocalDate.now();
        stepDay(now);
        if (now.toString().equals(newestDay)) autoDate = true; // then the page may follow the newest day again
    }

    void stepDay(LocalDate d) {
        leaving();
        if (wantedY < 0) wantedY = scroll.getScrollY();
        autoDate = false;
        if (!d.equals(date)) changing(d.isAfter(date) ? 1 : -1);
        setDate(d);
    }

    // ---- from one day to the next: never old numbers under a new date

    /** Set while a swipe turns the page, which then moves by itself. */
    private boolean swiped;
    /** The side the new day comes from, 0 when no day is being changed. */
    private int coming;
    private long skeletonAt;
    private final Runnable skeleton = new Runnable() {
        @Override
        public void run() {
            skeletonAt = android.os.SystemClock.uptimeMillis();
            LinearLayout page = Ui.vbox(MainActivity.this);
            int p = Ui.dp(MainActivity.this, 16);
            page.setPadding(p, Ui.dp(MainActivity.this, 4), p, 0);
            for (int h : new int[] {190, 120, 260, 120, 190}) {
                LinearLayout card = Ui.card(MainActivity.this);
                View a = new View(MainActivity.this), b = new View(MainActivity.this);
                a.setBackground(Ui.rounded(Ui.alpha(0xFFFFFFFF, 0.10f), Ui.dp(MainActivity.this, 7)));
                b.setBackground(Ui.rounded(Ui.alpha(0xFFFFFFFF, 0.06f), Ui.dp(MainActivity.this, 12)));
                card.addView(a, Ui.sized(MainActivity.this, 120, 14));
                card.addView(Ui.gap(MainActivity.this, 14));
                card.addView(b, Ui.sized(MainActivity.this, -1, h - 60));
                page.addView(card);
            }
            page.setContentDescription("Loading this day");
            scroll.removeAllViews();
            scroll.addView(page);
            scroll.scrollTo(0, 0);
            if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
            android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(page, "alpha", 1f, 0.45f);
            pulse.setDuration(1000);
            pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            pulse.setRepeatCount(9); // twenty seconds at most
            pulse.start();
        }
    };

    private void changing(int from) {
        coming = from;
        scroll.removeCallbacks(skeleton);
        skeletonAt = 0;
        if (swiped) {
            skeleton.run(); // the old day has just left the screen
            return;
        }
        View old = scroll.getChildAt(0);
        if (old != null) old.animate().alpha(0).translationX(-from * Ui.dp(this, 30)).setDuration(90).start();
        scroll.postDelayed(skeleton, 200);
    }

    /** The new day slides in from its side, or fades in over the grey blocks. */
    private void arrive(View content) {
        scroll.removeCallbacks(skeleton);
        if (coming == 0) return;
        content.setAlpha(0);
        if (skeletonAt == 0) content.setTranslationX(coming * Ui.dp(this, 30));
        content.animate().alpha(1).translationX(0).setDuration(skeletonAt == 0 ? 210 : 150).setInterpolator(Swipe.SETTLE).start();
        coming = 0;
        skeletonAt = 0;
    }

    /**
     * Extras used by the setup screen and by the emulator screenshot test, read on a fresh start
     * and for a new intent, not when a turned screen is recreated:
     * demo (boolean) starts demo mode, tab (int) opens a tab, train_view (int) a view of the Train page, analysis (boolean) unfolds
     * Further analysis on the Sleep page, period (int) picks its range, day (yyyy-mm-dd) a date,
     * food (boolean) opens the Food page and its form, finder (boolean) opens Find my ring, finder_turn (boolean) with it shows the demo's turn on the
     * spot instead of its walk.
     */
    void handleExtras(Intent i) {
        if (i == null) return;
        if (i.hasExtra("tab")) tab = i.getIntExtra("tab", tab);
        if (i.getBooleanExtra("analysis", false)) Pages.analysisOpen = true;
        if (i.hasExtra("period")) Pages.analysisPeriod = i.getIntExtra("period", 1);
        String day = i.getStringExtra("day");
        if (day != null) {
            try {
                date = LocalDate.parse(day);
                autoDate = false;
            } catch (RuntimeException ignored) {
            }
        }
        TrainPage.show(i.getIntExtra("train_view", TrainPage.MAIN), day != null && i.hasExtra("train_view") ? date : null, i.getIntExtra("train_page", TrainPage.AUTO));
        if (i.getBooleanExtra("demo", false)) startDemo(true);
        // the shortcut on the app icon; taken out so a turned screen does not open it again
        if (i.getBooleanExtra("tell", false)) {
            i.removeExtra("tell");
            tab = Pages.TODAY;
            TellCard.open(this, this, false);
        }
        // the shortcut, the tile and the notification button
        if (i.getBooleanExtra("speak", false)) {
            i.removeExtra("speak");
            tab = Pages.TODAY;
            TellCard.open(this, this, true);
        }
        if (i.getBooleanExtra("food", false)) {
            i.removeExtra("food");
            tab = Pages.FOOD;
            FoodPage.write(this, this);
        }
        // screen test: open Settings at a card ("stages")
        String section = i.getStringExtra("settings");
        if (section != null) startActivity(new Intent(this, SettingsActivity.class).putExtra("section", section));
        // screen test: open Find my ring (issue #74)
        if (i.getBooleanExtra("finder", false)) {
            startActivity(new Intent(this, FinderActivity.class).putExtra("demo_turn", i.getBooleanExtra("finder_turn", false)));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent d) {
        super.onActivityResult(request, result, d);
        if (request == FoodPage.SHOOT) FoodPage.shot(this, this);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleExtras(i);
        // while the demo is prepared the database is half written; the task loads when it is done
        if (scroll != null && !preparingDemo) {
            scroll.scrollTo(0, 0);
            load();
        }
    }

    /**
     * Prepares the demo in the background. {@code fresh}: the person asked for it (build it unless
     * that was done today, with progress shown at once); otherwise only finish a demo that was cut
     * off, and show progress only if there is work to do.
     */
    void startDemo(boolean fresh) {
        preparingDemo = true;
        if (demoRun.running) return; // one preparation at a time (issue #29)
        demoRun.running = true;
        demoRun.step = fresh ? "Preparing demo data" : null;
        showDemoDialog();
        new DemoTask(getApplicationContext(), demoRun, fresh).executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    /** Holds only the application and the hand over state, never a screen, so a turned screen can go. */
    private static final class DemoTask extends AsyncTask<Void, String, Integer> {
        static final int FAILED = -1, KEPT = 0, BUILT = 1;
        private final android.content.Context ctx;
        private final DemoRun run;
        private final boolean fresh;

        DemoTask(android.content.Context ctx, DemoRun run, boolean fresh) {
            this.ctx = ctx;
            this.run = run;
            this.fresh = fresh;
        }

        @Override
        protected Integer doInBackground(Void... v) {
            app.openring.data.Demo.Progress p = new app.openring.data.Demo.Progress() {
                @Override
                public void step(String what) {
                    publishProgress(what);
                }
            };
            try {
                boolean built = fresh ? app.openring.data.Demo.enter(ctx, p) : app.openring.data.Demo.complete(ctx, p);
                return built ? BUILT : KEPT;
            } catch (RuntimeException e) {
                android.util.Log.w("OpenRing", "demo: preparing the demo data failed", e);
                // back to the person's own data (or Setup), so the demo can be started again
                try {
                    app.openring.data.Demo.leave(ctx);
                } catch (RuntimeException ignored) {
                }
                return FAILED;
            }
        }

        @Override
        protected void onProgressUpdate(String... s) {
            run.step = s[0];
            if (run.owner != null) run.owner.showDemoDialog();
        }

        @Override
        protected void onPostExecute(Integer r) {
            run.running = false;
            run.step = null;
            MainActivity a = run.owner;
            if (a != null && !a.isDestroyed()) a.demoReady(r == FAILED, fresh || r == BUILT);
        }
    }

    void showDemoDialog() {
        if (demoRun.step == null || isDestroyed()) return;
        if (demoDialog == null) {
            demoDialog = new android.app.ProgressDialog(this);
            demoDialog.setCancelable(false);
        }
        demoDialog.setMessage(demoRun.step);
        if (!demoDialog.isShowing()) demoDialog.show();
    }

    /**
     * The preparation ended. {@code newest}: show the newest day (the demo was just asked for or
     * built); otherwise keep the date the screen had before Android ended the app.
     */
    void demoReady(boolean failed, boolean newest) {
        preparingDemo = false;
        if (demoDialog != null) {
            demoDialog.dismiss();
            demoDialog = null;
        }
        if (failed) {
            Snack.show(this, Snack.ERROR, "Demo data could not be prepared. Please try again.");
            Prefs prefs = Prefs.of(this);
            if (!prefs.setupDone() || !prefs.hasKey()) {
                startActivity(new Intent(this, SetupActivity.class));
                return;
            }
        }
        if (newest) {
            autoDate = true;
            date = LocalDate.now();
        }
        load();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putString("date", date.toString());
        out.putBoolean("auto", autoDate);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs prefs = Prefs.of(this);
        if (preparingDemo) return;
        if (!prefs.demo() && (!prefs.setupDone() || !prefs.hasKey())) {
            startActivity(new Intent(this, SetupActivity.class));
            return;
        }
        if (!prefs.demo() && !Permissions.granted(this) && !askedPermissions) {
            askedPermissions = true;
            Permissions.request(this);
        }
        SyncJob.schedule(this);
        app.openring.sync.WatchService.start(this);
        app.openring.sync.Car.watch(this);
        RingManager.get(this).addListener(this);
        wasBusy = RingManager.get(this).busy();
        toldSync = Prefs.of(this).lastSync();
        updateStatus();
        load();
        scroll.removeCallbacks(refreshLive);
        scroll.postDelayed(refreshLive, 60000);
        long since = System.currentTimeMillis() / 1000 - Math.max(prefs.lastSync(), prefs.lastAttempt());
        if (!prefs.demo() && since > 30 * 60 && !RingManager.get(this).busy() && Permissions.granted(this)) SyncService.start(this);
    }

    /** The Live page looks for new readings, and the Food page for calories from the Mac, every minute while it is open. */
    private final Runnable refreshLive = new Runnable() {
        @Override
        public void run() {
            // never under a finger or while the page still glides
            boolean still = !touching && android.os.SystemClock.uptimeMillis() - movedAt > 2000;
            if (still && (tab == Pages.LIVE || tab == Pages.FOOD) && !preparingDemo) {
                load();
                quiet = true;
            }
            scroll.postDelayed(this, still ? 60000 : 3000);
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        app.openring.data.AutoExport.logsSoon(this); // settings changed since, for the Mac
        scroll.removeCallbacks(refreshLive);
        RingManager.get(this).removeListener(this);
    }

    void setDate(LocalDate d) {
        date = d;
        load();
    }

    /** The running load only looks for news, nobody asked for it. */
    private boolean quiet;
    private boolean touching;
    private long movedAt;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        int a = e.getActionMasked();
        touching = a != android.view.MotionEvent.ACTION_UP && a != android.view.MotionEvent.ACTION_CANCEL;
        movedAt = android.os.SystemClock.uptimeMillis();
        return super.dispatchTouchEvent(e);
    }

    void load() {
        quiet = false;
        header();
        final int token = ++loadToken;
        final LocalDate d = date;
        new AsyncTask<Void, Void, DayData>() {
            String latest;

            @Override
            protected DayData doInBackground(Void... v) {
                try {
                    // the phone's time zone at every start (issue #22); a new zone analyses the nights since
                    // the last note again, so they count in the zone you woke up in. Demo mode notes nothing.
                    app.openring.data.Db db = app.openring.data.Db.get(MainActivity.this);
                    if (!app.openring.data.Prefs.of(MainActivity.this).demo()
                            && app.openring.data.Analyzer.noteZone(db, System.currentTimeMillis() / 1000.0, java.time.ZoneId.systemDefault(), Double.NaN)
                            && db.eventCount() > 0) {
                        app.openring.data.Analyzer.run(MainActivity.this, null);
                    }
                } catch (RuntimeException ignored) {
                }
                try {
                    // screen time is read on this phone (issue #13); the very first read also updates the
                    // nights of the week it brings in
                    boolean first = !app.openring.data.ScreenDays.any(app.openring.data.Db.get(MainActivity.this));
                    if (app.openring.data.ScreenUse.collect(MainActivity.this) > 0 && first) app.openring.data.Analyzer.run(MainActivity.this, null);
                } catch (RuntimeException ignored) {
                }
                latest = app.openring.data.Db.get(MainActivity.this).latestDay();
                DayData all = DayData.load(MainActivity.this, d);
                try {
                    app.openring.sync.BedReminder.plan(MainActivity.this, all.facts);
                } catch (RuntimeException ignored) {
                }
                return all;
            }

            @Override
            protected void onPostExecute(final DayData result) {
                // grey blocks that only flash by look like a fault
                long shown = android.os.SystemClock.uptimeMillis() - skeletonAt;
                if (skeletonAt == 0 || shown >= 400) show(result);
                else scroll.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        show(result);
                    }
                }, 400 - shown);
            }

            void show(DayData result) {
                if (token != loadToken || isFinishing()) return;
                newestDay = latest;
                // until the person picks a date, follow the newest day with data: today if it has
                // any, else the last one. A morning sync then moves the screen to last night.
                if (autoDate && tab != Pages.FOOD && latest != null && !latest.equals(d.toString())) {
                    LocalDate l = LocalDate.parse(latest);
                    boolean newer = l.isAfter(d) && !l.isAfter(LocalDate.now());
                    if (newer || (result.empty() && l.isBefore(d))) {
                        setDate(l);
                        return;
                    }
                }
                data = result;
                render();
                quiet = false;
                cameIn(result);
            }
        }.executeOnExecutor(AsyncTask.THREAD_POOL_EXECUTOR);
    }

    /** Whether the open page belongs to a day. */
    private boolean dated() {
        return subPage() == null && tab != Pages.FEEDBACK;
    }

    /** The name of an open page inside a tab, null on the tab itself. */
    private String subPage() {
        return tab == Pages.TRAIN ? TrainPage.title() : null;
    }

    /** Back and forward between pages, then the date with its arrows or the name of the page inside a tab. */
    private void header() {
        String sub = subPage();
        boolean dated = dated();
        pageLabel.setText(sub == null ? LABELS[tab] : sub);
        dateLabel.setText(dateTitle(date) + " \u25be");
        dateLabel.setContentDescription(dateTitle(date) + ", choose a day");
        dateLabel.setVisibility(dated ? View.VISIBLE : View.GONE);
        toToday.setVisibility(dated && !date.equals(LocalDate.now()) ? View.VISIBLE : View.GONE);
        before.setContentDescription("Day before");
        before.setVisibility(dated ? View.VISIBLE : View.GONE);
        boolean older = trail.older() || sub != null, newer = trail.newer();
        back.setAlpha(older ? 1 : 0.3f);
        back.setEnabled(older);
        forward.setAlpha(newer ? 1 : 0.3f);
        forward.setEnabled(newer);
        after.setContentDescription("Day after");
        after.setVisibility(dated ? View.VISIBLE : View.GONE);
    }

    static String dateTitle(LocalDate d) {
        LocalDate today = LocalDate.now();
        if (d.equals(today)) return "Today";
        if (d.equals(today.minusDays(1))) return "Yesterday";
        return d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
    }

    void render() {
        if (data != null && tab == Pages.TRAIN) TrainPage.settle(this, data); // before it is noted for the arrows
        if (data != null) arrived();
        header();
        if (data == null) return;
        View content;
        switch (tab) {
            case Pages.SLEEP:
                content = Pages.sleep(this, data, this);
                break;
            case Pages.READINESS:
                content = Pages.readiness(this, data, this);
                break;
            case Pages.ACTIVITY:
                content = Pages.activity(this, data);
                break;
            case Pages.BODY:
                content = Pages.body(this, data, this);
                break;
            case Pages.SCREEN:
                content = Pages.screen(this, data, this);
                break;
            case Pages.COMBINED:
                content = Pages.combined(this);
                break;
            case Pages.CAFFEINE:
                content = Pages.caffeine(this, this);
                break;
            case Pages.FOOD:
                content = FoodPage.build(this, this, data.facts, date);
                break;
            case Pages.FEEDBACK:
                content = FeedbackPage.build(this, this);
                break;
            case Pages.LIVE:
                content = LivePage.build(this, data, this, syncLine());
                break;
            case Pages.TRAIN:
                content = TrainPage.build(this, data, this);
                break;
            default:
                content = Pages.today(this, data, this, syncLine());
        }
        java.util.List<View> stars = northStars();
        for (int i = 0; i < stars.size() && content instanceof LinearLayout; i++) ((LinearLayout) content).addView(stars.get(i), i);
        if (Prefs.of(this).demo() && content instanceof LinearLayout) {
            LinearLayout banner = Ui.card(this);
            banner.setBackground(Ui.rounded(Ui.alpha(Ui.OXY, 0.14f), Ui.dp(this, 14)));
            banner.addView(Ui.text(this, "Demo: a made up person's data", 14, Ui.TEXT, Ui.MEDIUM));
            banner.addView(Ui.text(this, "Everything works like with a real ring. Leave the demo in Settings.", 12, Ui.TEXT_2, Ui.REGULAR));
            ((LinearLayout) content).addView(banner, 0);
        }
        int p = Ui.dp(this, 16);
        content.setPadding(p, Ui.dp(this, 4), p, Ui.dp(this, 160)); // the last card ends above the footer and the button
        // keep the reading position when stepping through days (issue #6); the new content has no
        // height yet, so scroll after layout. A short day (no data) does not lose the position.
        final int y = wantedY >= 0 ? wantedY : scroll.getScrollY();
        // looked for news and found none: the page is left alone
        if (quiet && tab == Pages.FOOD && coming == 0 && wantedY < 0 && scroll.getChildCount() > 0 && Place.words(content).equals(Place.words(scroll.getChildAt(0)))) return;
        Place place = new Place(scroll, y);
        scroll.removeAllViews();
        scroll.addView(content);
        arrive(content);
        place.keep(scroll, (ViewGroup) content, new Runnable() {
            @Override
            public void run() {
                if (scroll.getScrollY() >= y) wantedY = -1;
            }
        });
        footer();
        nav.invalidate();
    }

    /** Pages with data of the ring; the others have nothing to fetch from it. */
    private static boolean ofRing(int t) {
        return t == Pages.TODAY || t == Pages.SLEEP || t == Pages.READINESS || t == Pages.ACTIVITY || t == Pages.BODY || t == Pages.LIVE;
    }

    /** The tabs, or inside a workout or the library its own pages. */
    private void footer() {
        pull.allow(ofRing(tab));
        nav.removeAllViews();
        button();
        java.util.List<TrainPage.Act> acts = tab == Pages.TRAIN && data != null ? TrainPage.footer(this, data, this) : null;
        if (acts != null) {
            for (final TrainPage.Act a : acts) {
                View item = footerItem(a.icon, a.label, a.color, a.on, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        a.run.run();
                    }
                });
                nav.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            return;
        }
        boolean inFooter = false;
        for (int i = 0; i < FOOTER_TABS; i++) inFooter |= ORDER[i] == tab;
        for (int i = 0; i < FOOTER_TABS; i++) {
            final int t = ORDER[i];
            nav.addView(footerItem(ICONS[t], LABELS[t], COLORS[t], t == tab, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    go(t);
                }
            }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        // the last place is More: lit in the colour of the open tab when that tab lives in the sheet
        nav.addView(footerItem(R.drawable.ic_more, "More", inFooter ? Ui.TEXT_2 : COLORS[tab], !inFooter, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMore();
            }
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
    }

    private void button() {
        fab.removeAllViews();
        fabRest = fabLine = null;
        final TrainPage.Act a = action();
        fab.setVisibility(anything() ? View.VISIBLE : View.GONE);
        if (!anything()) return;
        // one capsule: what this page is for on the left, a plus that logs anything on the right; the plus alone is plain glass
        int ink = a == null ? Ui.TEXT : Ui.blend(a.color, 0xFF000000, 0.82f), body = a == null ? Ui.blend(Ui.CARD, 0xFFFFFFFF, 0.16f) : a.color;
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Ui.blend(body, 0xFFFFFFFF, a == null ? 0.06f : 0.2f), body});
        glass.setCornerRadius(Ui.dp(this, 26));
        glass.setStroke(Ui.dp(this, 1), Ui.alpha(0xFFFFFFFF, a == null ? 0.24f : 0.35f));
        fab.setBackground(glass);
        fab.setElevation(Ui.dp(this, 10));
        if (a != null) {
            LinearLayout main = Ui.hbox(this);
            main.setGravity(Gravity.CENTER_VERTICAL);
            main.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 16), 0);
            main.setBackground(lit());
            if (a.icon != R.drawable.ic_add) { // the plus is already there
                ImageView icon = new ImageView(this);
                icon.setImageResource(a.icon);
                icon.setImageTintList(ColorStateList.valueOf(ink));
                LinearLayout.LayoutParams ip = Ui.sized(this, 22, 22);
                ip.rightMargin = Ui.dp(this, 8);
                main.addView(icon, ip);
            }
            boolean plain = a.icon == R.drawable.ic_add;
            TextView fabWords = Ui.text(this, a.label, 15, ink, Ui.MEDIUM);
            main.addView(fabWords);
            fabRest = plain ? main : fabWords; // without an icon of its own only the plus is left
            main.setContentDescription(a.label);
            main.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    a.run.run();
                }
            });
            fab.addView(main, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            View line = new View(this);
            line.setBackgroundColor(Ui.alpha(ink, 0.28f));
            fab.addView(line, new LinearLayout.LayoutParams(Ui.dp(this, 1), Ui.dp(this, 24)));
            if (fabRest == main) fabLine = line;
        }
        ImageView plus = new ImageView(this);
        int in = Ui.dp(this, 15);
        plus.setPadding(in, in, in, in);
        plus.setImageResource(R.drawable.ic_add);
        plus.setImageTintList(ColorStateList.valueOf(ink));
        plus.setBackground(lit());
        plus.setContentDescription("Log something");
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logSheet();
            }
        });
        fab.addView(plus, Ui.sized(this, 52, 52));
        narrow();
    }

    /** Parts of the floating button that go while you read further down, so it covers less of the page. */
    private View fabRest, fabLine;

    private void narrow() {
        int want = scroll.getScrollY() > Ui.dp(this, 48) ? View.GONE : View.VISIBLE;
        if (fabRest != null && fabRest.getVisibility() != want) fabRest.setVisibility(want);
        if (fabLine != null && fabLine.getVisibility() != want) fabLine.setVisibility(want);
    }

    /** One half of the capsule under a finger or a mouse: lighter, in the capsule's own colour. */
    private static Drawable lit() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        Drawable on = new android.graphics.drawable.ColorDrawable(Ui.alpha(0xFFFFFFFF, 0.2f));
        s.addState(new int[] {android.R.attr.state_hovered}, on);
        s.addState(new int[] {android.R.attr.state_focused}, on);
        s.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Ui.alpha(0xFFFFFFFF, 0.35f)), s, new android.graphics.drawable.ColorDrawable(0xFFFFFFFF));
    }

    /** Whether the capsule shows: on every page, as soon as there is data. */
    private boolean anything() {
        return data != null;
    }

    private TrainPage.Act action() {
        if (data == null) return null;
        final Pages.Nav me = this;
        switch (tab) {
            case Pages.TRAIN:
                return TrainPage.main(this, data, this);
            case Pages.READINESS:
                return data.stress == null ? null : new TrainPage.Act(R.drawable.ic_add, "Log stress", Ui.READY, new Runnable() {
                    @Override
                    public void run() {
                        Cards.logStress(MainActivity.this, me);
                    }
                });
            case Pages.BODY:
                return new TrainPage.Act(R.drawable.ic_add, "Log weight", Ui.OXY, new Runnable() {
                    @Override
                    public void run() {
                        Cards.logWeight(MainActivity.this, me);
                    }
                });
            case Pages.CAFFEINE:
                return new TrainPage.Act(R.drawable.ic_add, "Log a drink", Pages.CAFFEINE_COLOR, new Runnable() {
                    @Override
                    public void run() {
                        Pages.logDrink(MainActivity.this, me);
                    }
                });
            case Pages.FOOD:
                return new TrainPage.Act(R.drawable.ic_add, "Log food", FoodPage.COLOR, new Runnable() {
                    @Override
                    public void run() {
                        FoodPage.write(MainActivity.this, me);
                    }
                });
            case Pages.SCREEN:
                return data.screens == null ? null : Cards.game(this, this, data.screens);
            default:
                return null;
        }
    }

    /** Everything that is logged by hand, from the Overview. */
    private void logSheet() {
        final Pages.Nav me = this;
        java.util.List<Sheet.Item> items = new java.util.ArrayList<Sheet.Item>();
        items.add(new Sheet.Item(R.drawable.ic_edit, TellCard.COLOR, "Write a note", "Your day, or feedback on the app", null, new Runnable() {
            @Override
            public void run() {
                TellCard.open(MainActivity.this, me, false);
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_food, FoodPage.COLOR, "Food or drink", "Say it, write it or photograph it", null, new Runnable() {
            @Override
            public void run() {
                FoodPage.write(MainActivity.this, me);
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_caffeine, Pages.CAFFEINE_COLOR, "Caffeine", "Counted from now", null, new Runnable() {
            @Override
            public void run() {
                Pages.logDrink(MainActivity.this, me);
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_train, TrainPage.COLOR, "A workout", "Today's session", null, new Runnable() {
            @Override
            public void run() {
                if (subPage() != null) TrainPage.back(MainActivity.this);
                go(Pages.TRAIN);
                TrainPage.main(MainActivity.this, data, me).run.run();
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_weight, Ui.OXY, "Your weight", null, null, new Runnable() {
            @Override
            public void run() {
                Cards.logWeight(MainActivity.this, me);
            }
        }));
        items.add(new Sheet.Item(R.drawable.ic_pressure, 0xFFFF6B88, "Blood pressure", "Say or type the numbers from your cuff", null, new Runnable() {
            @Override
            public void run() {
                Cards.logPressure(MainActivity.this, me);
            }
        }));
        if (data.stress != null) {
            items.add(new Sheet.Item(R.drawable.ic_stress, Ui.READY, "Your stress", "How the day feels", null, new Runnable() {
                @Override
                public void run() {
                    Cards.logStress(MainActivity.this, me);
                }
            }));
        }
        TrainPage.Act game = data.screens == null ? null : Cards.game(this, this, data.screens);
        if (game != null) items.add(new Sheet.Item(R.drawable.ic_game, game.color, "Gaming time", Double.isNaN(data.screens.playing) ? "Start a timer or add hours" : game.label, null, game.run));
        Sheet.pick(this, "What do you want to log?", null, items, false);
    }

    private void calendarAnswered() {
        Permissions.answered(this, new Runnable() {
            @Override
            public void run() {
                reload();
            }
        });
    }

    private View sleepButtons(app.openring.data.Facts f) {
        View calendar = calendarButton();
        if (!f.aboutNap(this)) return calendar;
        LinearLayout both = Ui.vbox(this);
        both.addView(Cards.napButton(this, this), Ui.matchWrap());
        if (calendar != null) {
            both.addView(Ui.gap(this, 10));
            both.addView(calendar, Ui.matchWrap());
        }
        return both;
    }

    /** On the Sleep page until morning appointments are on. */
    private View calendarButton() {
        if (Prefs.of(this).demo() || app.openring.data.Mornings.on(this)) return null;
        TextView b = Ui.button(this, "Use my calendar", Ui.TEXT_2, false);
        b.setContentDescription("Wake up in time for morning appointments in my calendar");
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Permissions.mornings(MainActivity.this)) calendarAnswered();
            }
        });
        return b;
    }

    /** Every page starts with one goal for today; Train builds its own because it has a button. The overview has the overall score and up to three, the most important first. */
    private java.util.List<View> northStars() {
        java.util.List<View> out = new java.util.ArrayList<View>();
        app.openring.data.Facts f = data.facts;
        if (f == null || tab == Pages.TRAIN) return out;
        if (tab != Pages.TODAY) {
            NorthStar.Star[] of = {null, f.sleepNow, f.ready, f.activity, f.body, f.screen, f.coverage, f.caffeine, f.live, null, tab == Pages.FOOD ? f.food(this) : null, null};
            if (tab == Pages.FOOD && !FoodPage.isToday(date)) return out; // the goal belongs to today
            if (of[tab] != null) out.add(Cards.north(this, of[tab], of[tab].week, COLORS[tab], tab == Pages.CAFFEINE ? Cards.markButton(this, this, false) : tab == Pages.FOOD ? FoodPage.eating(this, f.eating(this)) : tab == Pages.SLEEP ? sleepButtons(f) : null));
            return out;
        }
        app.openring.core.training.Training.Plan plan = TrainPage.plan(this, data);
        NorthStar.Star train = app.openring.data.Facts.train(plan, data.workouts, LocalDate.now(), java.time.ZoneId.systemDefault());
        out.add(Cards.whole(this, NorthStar.scores(f.week(this)), this));
        int n = 0;
        for (NorthStar.Top t : f.overview(this, train)) {
            StringBuilder title = new StringBuilder("North Star " + ++n + " \u00b7 ");
            LinearLayout extra = Ui.vbox(this), links = Ui.hbox(this);
            if (t.about[0] == NorthStar.CAFFEINE || t.about[0] == NorthStar.TRAIN && (plan.state == app.openring.core.training.Training.Plan.GO || plan.skipped)) {
                extra.addView(Cards.markButton(this, this, t.about[0] == NorthStar.TRAIN), Ui.matchWrap());
                extra.addView(Ui.gap(this, 10));
            }
            if (t.about[0] == NorthStar.SLEEP && f.aboutNap(this) && !app.openring.data.Facts.napped(this)) {
                extra.addView(Cards.napButton(this, this), Ui.matchWrap());
                extra.addView(Ui.gap(this, 10));
            }
            java.util.List<Integer> seen = new java.util.ArrayList<Integer>();
            for (int i = 0; i < t.about.length; i++) {
                final int to = STARS[t.about[i]];
                title.append(i == 0 ? "" : i == t.about.length - 1 ? " and " : ", ").append(FACTORS[t.about[i]]);
                if (seen.contains(to)) continue;
                seen.add(to);
                TextView link = Ui.smallButton(this, LABELS[to] + " \u203a", COLORS[to]);
                link.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        go(to);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(this, 8);
                links.addView(link, lp);
            }
            extra.addView(links);
            out.add(Cards.north(this, title.toString(), t.goal, t.missed, t.why, t.ways, t.week, COLORS[STARS[t.about[0]]], extra));
        }
        View calm = Cards.settled(this, f.settled(this, train));
        if (calm != null) out.add(calm);
        return out;
    }

    /** The page and the name of each factor in {@link NorthStar}. */
    static final int[] STARS = {Pages.SLEEP, Pages.FOOD, Pages.FOOD, Pages.TRAIN, Pages.READINESS, Pages.CAFFEINE, Pages.SCREEN, Pages.ACTIVITY, Pages.BODY};
    static final String[] FACTORS = {"Sleep", "Food", "Fibre", "Training", "Recovery", "Caffeine", "Screen Time", "Activity", "Weight"};

    @Override
    public void onBackPressed() {
        if (trail.older()) hop(-1);
        else if (tab != Pages.TRAIN || !TrainPage.back(this)) super.onBackPressed();
    }

    // ---- the pages opened one after another, for the arrows at the top left

    private final app.openring.core.analysis.Trail trail = new app.openring.core.analysis.Trail();

    /** Notes the page and the day that are open now behind what they were opened from. */
    private void arrived() {
        app.openring.core.analysis.Trail.Stop now = new app.openring.core.analysis.Trail.Stop();
        Object[] train = TrainPage.state();
        now.tab = tab;
        now.date = date;
        now.auto = autoDate;
        now.inside = subPage() == null ? null : java.util.Arrays.asList(train);
        now.state = train;
        now.at = android.os.SystemClock.uptimeMillis();
        trail.arrived(now);
    }

    /** Remembers how far down this page was read; a page that is still being drawn has its place waiting. */
    private void leaving() {
        trail.read(wantedY >= 0 ? wantedY : scroll.getScrollY());
    }

    /** Back or forward to the very page, day and place that were open. */
    private void hop(int by) {
        leaving();
        app.openring.core.analysis.Trail.Stop to = trail.go(by);
        if (to == null) return;
        tab = to.tab;
        TrainPage.restore((Object[]) to.state);
        insideTab = subPage() != null;
        wantedY = to.y;
        autoDate = to.auto;
        LocalDate day = to.auto && tab == Pages.FOOD ? LocalDate.now() : to.date;
        if (day.equals(date)) {
            render();
            return;
        }
        changing(day.isAfter(date) ? 1 : -1);
        setDate(day);
    }

    String syncLine() {
        Prefs p = Prefs.of(this);
        StringBuilder sb = new StringBuilder();
        if (p.lastSync() > 0) {
            sb.append("Synced ").append(DateUtils.getRelativeTimeSpanString(p.lastSync() * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        } else {
            sb.append("Not synced yet");
        }
        if (p.battery() >= 0) sb.append("  ·  Ring battery ").append(p.battery()).append('%');
        sb.append("\nAll analysis runs on this phone");
        return sb.toString();
    }

    /** An icon in its own colour over its name; the open one sits on a lighter piece of glass. */
    private View footerItem(int iconRes, String label, int color, boolean on, View.OnClickListener l) {
        LinearLayout item = Ui.vbox(this);
        item.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setImageTintList(ColorStateList.valueOf(color));
        item.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        TextView t = Ui.text(this, label, 11, on ? color : Ui.TEXT, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        item.addView(t, Ui.matchWrap());
        item.setOnClickListener(l);
        item.setSelected(on);
        Drawable touch = Ui.touch(this, 27);
        item.setBackground(on ? new android.graphics.drawable.LayerDrawable(new Drawable[] {Ui.rounded(Ui.alpha(0xFFFFFFFF, 0.13f), Ui.dp(this, 27)), touch}) : touch);
        return item;
    }

    /** Bottom sheet with the tabs that have no place in the footer. */
    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return ""; // the app always finds itself
        }
    }

    private void showMore() {
        LinearLayout list = Ui.vbox(this);
        list.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 14));
        ScrollView all = new ScrollView(this);
        all.addView(list);
        final android.app.Dialog sheet = Sheet.frame(this, all, false);
        for (int i = FOOTER_TABS; i <= ORDER.length + 1; i++) {
            final int t = i < ORDER.length ? ORDER[i] : i == ORDER.length ? -2 : -1; // after the tabs: Sync, then Settings
            if (t == -2) {
                TextView version = Ui.text(this, "Version " + version() + " \u00b7 Android", 12, Ui.TEXT_3, Ui.REGULAR);
                version.setPadding(Ui.dp(this, 24), Ui.dp(this, 10), Ui.dp(this, 24), Ui.dp(this, 4));
                list.addView(version, Ui.matchWrap());
            }
            if (t == Pages.LIVE || t == Pages.READINESS) {
                TextView group = Ui.caption(this, t == Pages.LIVE ? "Every day" : "Insights");
                group.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 4));
                list.addView(group, Ui.matchWrap());
            }
            LinearLayout row = Ui.hbox(this);
            row.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 14));
            row.setBackground(Ui.touch(this, 0));
            ImageView icon = new ImageView(this);
            icon.setImageResource(t == -2 ? R.drawable.ic_sync : t < 0 ? R.drawable.ic_settings : ICONS[t]);
            icon.setImageTintList(ColorStateList.valueOf(t < 0 ? Ui.TEXT_2 : COLORS[t]));
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
            TextView label = Ui.text(this, t == -2 ? "Sync now" : t < 0 ? "Settings" : LABELS[t], 16, t == tab ? COLORS[t] : Ui.TEXT, Ui.MEDIUM);
            label.setPadding(Ui.dp(this, 18), 0, 0, 0);
            row.addView(label, Ui.weight(1));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sheet.dismiss();
                    if (t == -2) sync();
                    else if (t < 0) startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                    else go(t);
                }
            });
            list.addView(row, Ui.matchWrap());
        }
        // always last: close without going anywhere, right above the thumb
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lp = Ui.sized(this, -1, 1);
        lp.setMargins(Ui.dp(this, 24), Ui.dp(this, 6), Ui.dp(this, 24), Ui.dp(this, 6));
        list.addView(line, lp);
        LinearLayout close = Ui.hbox(this);
        close.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 14));
        close.setBackground(Ui.touch(this, 0));
        ImageView cross = new ImageView(this);
        cross.setImageResource(R.drawable.ic_close);
        cross.setImageTintList(ColorStateList.valueOf(Ui.TEXT_2));
        close.addView(cross, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        TextView word = Ui.text(this, "Close", 16, Ui.TEXT_2, Ui.MEDIUM);
        word.setPadding(Ui.dp(this, 18), 0, 0, 0);
        close.addView(word, Ui.weight(1));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet.dismiss();
            }
        });
        list.addView(close, Ui.matchWrap());
        sheet.show();
    }

    View iconButton(int res, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(Ui.TEXT_2));
        int p = Ui.dp(this, 9);
        v.setPadding(p, p, p, p);
        v.setOnClickListener(l);
        v.setBackground(Ui.touch(this, 21));
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        return v;
    }

    void updateStatus() {
        RingManager m = RingManager.get(this);
        boolean busy = m.busy();
        String err = Prefs.of(this).lastSyncError();
        if (busy) {
            statusStrip.setVisibility(View.VISIBLE);
            statusText.setText(m.status());
            statusText.setTextColor(Ui.TEXT_2);
            double pr = m.progress();
            statusBar.setVisibility(View.VISIBLE);
            statusBar.setIndeterminate(pr < 0);
            if (pr >= 0) statusBar.setProgress((int) (pr * 1000));
        } else if (err != null && !app.openring.core.SyncError.away(err)) { // away from the ring is no error; a sync you ask for still says so
            statusStrip.setVisibility(View.VISIBLE);
            statusText.setText(app.openring.core.SyncError.plain(err)); // raw text stays in the data check (issue #47)
            statusText.setTextColor(Ui.WARN);
            statusBar.setVisibility(View.GONE);
        } else {
            statusStrip.setVisibility(View.GONE);
        }
        if (wasBusy && !busy) {
            load();
            synced(err);
        }
        wasBusy = busy;
    }

    /** The end of a sync. A failed one is only told when it was asked for; the strip on top shows the others. */
    private void synced(String err) {
        long last = Prefs.of(this).lastSync();
        if (last > toldSync) Snack.later(this, Snack.OK, "Your ring is synced.", null);
        else if (asked && err != null) {
            Snack.show(this, Snack.ERROR, app.openring.core.SyncError.plain(err), new Snack.Act("Try again", new Runnable() {
                @Override
                public void run() {
                    sync();
                }
            }));
        }
        toldSync = last;
        asked = false;
    }

    /** Tells about logs from the Mac and calories that came in since the last look. */
    private void cameIn(DayData d) {
        if (Prefs.of(this).demo()) return;
        String[] n = null;
        boolean food = false;
        if (seenLogs != null) {
            n = app.openring.core.analysis.News.estimated(seenNotes, d.notes);
            food = n != null;
            if (n == null) n = app.openring.core.analysis.News.fresh(seenLogs, d.fromMac);
        } else seenLogs = new java.util.HashMap<String, String[]>();
        seenLogs.putAll(d.fromMac); // never forgotten, so a file that is just being written brings nothing twice
        seenNotes = d.notes;
        if (n == null) return;
        final int page = java.util.Arrays.asList("train", "food", "caffeine", "ready", "body").indexOf(n[1]);
        final int to = page < 0 ? Pages.TODAY : new int[] {Pages.TRAIN, Pages.FOOD, Pages.CAFFEINE, Pages.READINESS, Pages.BODY}[page];
        Snack.later(this, food ? Snack.OK : Snack.INFO, n[0], tab == to ? null : new Snack.Act("View", new Runnable() {
            @Override
            public void run() {
                go(to);
            }
        }));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == Dictation.ASK) {
            Dictation.answered(this, results);
            return;
        }
        if (code == Permissions.CALENDAR) {
            if (results.length > 0) calendarAnswered();
            return;
        }
        if (Permissions.granted(this) && !RingManager.get(this).busy() && Prefs.of(this).lastSync() == 0) SyncService.start(this);
    }

    @Override
    public void onRingStatus() {
        updateStatus();
    }

    // ---- Pages.Nav ----
    @Override
    public void go(int t) {
        leaving();
        // back from a workout or the library: the Train page as it was left
        boolean inside = tab == Pages.TRAIN && t == Pages.TRAIN;
        if (inside && !insideTab) trainY = scroll.getScrollY();
        TrainPage.entered();
        // food is logged today, also while the ring has nothing from today yet
        boolean today = autoDate && t == Pages.FOOD && !date.equals(LocalDate.now()), follow = autoDate && tab == Pages.FOOD && t != Pages.FOOD;
        tab = t;
        boolean returned = inside && insideTab && subPage() == null;
        insideTab = subPage() != null;
        wantedY = returned ? trainY : -1;
        if (!returned) scroll.scrollTo(0, 0);
        render();
        if (today) setDate(LocalDate.now());
        else if (follow) load();
    }

    @Override
    public void reload() {
        load();
    }

    @Override
    public void redraw() {
        render();
    }

    @Override
    public void showDay(LocalDate day) {
        if (day.isAfter(LocalDate.now())) day = LocalDate.now();
        stepDay(day);
    }

    @Override
    public void live() {
        if (Prefs.of(this).demo()) {
            Cards.demo(this);
            return;
        }
        startActivity(new Intent(this, LiveActivity.class));
    }

    @Override
    public void sync() {
        if (Prefs.of(this).demo()) {
            Cards.demo(this);
            return;
        }
        app.openring.data.AutoExport.sendSoon(this); // what waits for the computer goes first, also when the ring is out of reach
        if (!Permissions.granted(this)) {
            Permissions.request(this);
            return;
        }
        asked = true;
        if (!RingManager.get(this).busy()) SyncService.start(this);
    }
}
