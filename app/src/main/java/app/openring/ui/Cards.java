package app.openring.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.core.analysis.AllScreens;
import app.openring.core.analysis.BloodPressure;
import app.openring.core.analysis.BodyWeight;
import app.openring.core.analysis.Goals;
import app.openring.core.analysis.NorthStar;
import app.openring.core.analysis.Stress;
import app.openring.core.analysis.TS;
import app.openring.data.AutoExport;
import app.openring.data.Prefs;
import app.openring.data.Pressures;
import app.openring.data.Screens;
import app.openring.data.StressLog;
import app.openring.data.Undo;
import app.openring.data.Weights;

/** Cards shared with Healthbase: the North Star, phone and Mac screen time, gaming, stress, weight and blood pressure. */
final class Cards {
    private Cards() {}

    static final int MAC = Ui.OXY, OTHER = 0xFF8E8E93, GAME = 0xFFBF5AF2;
    static final int[] HABITS = {0xFFFF375F, 0xFF0A84FF, 0xFFFF9F0A};
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault());

    // -------------------------------------------------------------- north star

    /** One goal for the next 24 hours and one suggestion for the next 7 days. {@code extra} sits between them, or null. */
    static LinearLayout north(Context c, NorthStar.Star s, String week, int color, View extra) {
        return north(c, "\u2726 North Star, next 24 hours", s.goal, s.missed, s.times, s.why, s.ways, week, color, extra);
    }

    static View bullet(Context c, String text, int color) {
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, Ui.dp(c, 5), 0, 0);
        row.addView(Ui.text(c, "\u2022", 14, color == Ui.TEXT ? Ui.TEXT_2 : color, Ui.MEDIUM), new LinearLayout.LayoutParams(Ui.dp(c, 16), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(Ui.text(c, text, 14, Ui.TEXT, Ui.REGULAR), Ui.weight(1));
        return row;
    }

    /** When to be in bed, asleep and up. */
    private static View times(Context c, int[] t) {
        String[] names = {"In bed", "Asleep by", "Wake up"};
        LinearLayout row = Ui.hbox(c);
        for (int i = 0; i < 3; i++) {
            LinearLayout box = Ui.vbox(c);
            box.setBackground(Ui.rounded(Ui.alpha(0xFFFFFFFF, 0.08f), Ui.dp(c, 16)));
            int p = Ui.dp(c, 11);
            box.setPadding(p, p, p, p);
            box.addView(Ui.text(c, names[i], 12, Ui.TEXT_2, Ui.REGULAR));
            TextView at = Ui.text(c, NorthStar.clock(t[i]), 18, Ui.TEXT, Ui.MEDIUM);
            at.setSingleLine(true);
            at.setAutoSizeTextTypeUniformWithConfiguration(12, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            box.addView(at, Ui.matchWrap());
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.rightMargin = i < 2 ? Ui.dp(c, 8) : 0;
            row.addView(box, lp);
        }
        return row;
    }

    static LinearLayout north(Context c, String eyebrow, String goal, String missed, String why, String[] ways, String week, int color, View extra) {
        return north(c, eyebrow, goal, missed, null, why, ways, week, color, extra);
    }

    /** Every factor of the overall score in its own colour, on both apps, by its number in {@link NorthStar}. */
    private static final int[] SHADE = {Ui.SLEEP, FoodPage.COLOR, FoodPage.FIBRE, TrainPage.COLOR, Ui.READY, Pages.CAFFEINE_COLOR, 0xFF64D2FF, Ui.ACTIVE, 0xFFFF7AC6};

    /** The overall score. Each factor has a stretch of the ring as wide as its share, filled as far as you got. */
    static View whole(Context c, double[] scores, final Pages.Nav nav) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Overall score"));
        int total = NorthStar.overall(scores), n = NorthStar.COUNT;
        double[] of = new double[n], share = new double[n];
        int[] colors = new int[n];
        java.util.List<String> missing = new java.util.ArrayList<String>();
        for (int i = 0; i < n; i++) {
            int k = NorthStar.ROUND[i];
            of[i] = NorthStar.POINTS[k];
            share[i] = scores[k] / 100;
            colors[i] = SHADE[k];
            if (Double.isNaN(scores[k])) missing.add(MainActivity.FACTORS[k]);
        }
        Charts.WholeRing ring = new Charts.WholeRing(c, of, share, colors, total);
        ring.setContentDescription(total < 0 ? "Not enough data for an overall score yet" : "Overall score " + total + " out of 100");
        LinearLayout.LayoutParams mid = Ui.sized(c, 220, 200);
        mid.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(ring, mid);
        StringBuilder note = new StringBuilder("Your last 7 days. A wider stretch counts more, and the faint part is what is still open.");
        for (int i = 0; total >= 0 && i < missing.size(); i++) note.append(i == 0 ? " Counted without " : i == missing.size() - 1 ? " and " : ", ").append(missing.get(i));
        if (total >= 0 && !missing.isEmpty()) note.append('.');
        card.addView(Ui.text(c, note.toString(), 12, Ui.TEXT_2, Ui.REGULAR));
        LinearLayout row = null;
        for (int i = 0; i < n; i++) {
            final int k = NorthStar.ROUND[i];
            if (i % 3 == 0) {
                card.addView(Ui.gap(c, 8));
                row = Ui.hbox(c);
                row.setGravity(Gravity.TOP);
                card.addView(row, Ui.matchWrap());
            }
            LinearLayout cell = Ui.vbox(c);
            cell.setPadding(Ui.dp(c, 4), Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 6));
            cell.setBackground(Ui.touch(c, 12));
            android.text.SpannableString name = new android.text.SpannableString("\u25cf " + MainActivity.FACTORS[k]);
            name.setSpan(new android.text.style.ForegroundColorSpan(SHADE[k]), 0, 1, 0);
            TextView t = Ui.text(c, "", 13, Ui.TEXT, Ui.MEDIUM);
            t.setText(name);
            cell.addView(t);
            cell.addView(Ui.text(c, Double.isNaN(scores[k]) ? "needs more days" : Math.round(NorthStar.POINTS[k] * scores[k] / 100) + " of " + NorthStar.POINTS[k] + " points", 11, Ui.TEXT_3, Ui.REGULAR));
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    nav.go(MainActivity.STARS[k]);
                }
            });
            row.addView(cell, Ui.weight(1));
        }
        return card;
    }

    /** What needs no thought now: one quiet line, never a North Star. */
    static View settled(Context c, String[] settled) {
        StringBuilder all = new StringBuilder();
        for (int k = 0; k < settled.length; k++) {
            if (settled[k] != null) all.append(all.length() == 0 ? "" : "    ").append(("\u2713 " + MainActivity.FACTORS[k] + ", " + settled[k]).replace(' ', '\u00a0'));
        }
        if (all.length() == 0) return null;
        TextView t = Ui.text(c, all.toString(), 13, Ui.TEXT_2, Ui.REGULAR);
        t.setLineSpacing(0, 1.35f);
        t.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), Ui.dp(c, 14));
        return t;
    }

    /** North Stars opened with "Why and how"; they stay open when the page is drawn again. */
    private static final java.util.Set<String> OPEN = new java.util.HashSet<String>();

    private static LinearLayout north(Context c, String eyebrow, String goal, String missed, int[] times, String why, String[] ways, String week, int color, View extra) {
        LinearLayout card = Ui.card(c);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(Ui.blend(Ui.CARD, color, 0.13f), Ui.dp(c, 26));
        bg.setStroke(Math.max(1, Ui.dp(c, 0.8f)), Ui.alpha(color, 0.45f));
        card.setBackground(bg);
        LinearLayout lead = Ui.hbox(c);
        lead.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView badge = new android.widget.ImageView(c);
        badge.setImageResource(Badges.of(Goals.badge(goal)));
        lead.addView(badge, Ui.sized(c, 60, 60));
        LinearLayout words = Ui.vbox(c);
        words.setPadding(Ui.dp(c, 14), 0, 0, 0);
        TextView cap = Ui.caption(c, eyebrow);
        cap.setTextColor(color == Ui.TEXT ? Ui.TEXT_2 : color);
        words.addView(cap);
        words.addView(Ui.gap(c, 4));
        TextView big = Ui.text(c, goal, 21, Ui.TEXT, Ui.MEDIUM);
        big.setLetterSpacing(-0.01f);
        words.addView(big);
        lead.addView(words, Ui.weight(1));
        card.addView(lead, Ui.matchWrap());
        if (!missed.isEmpty()) {
            TextView m = Ui.text(c, missed, 14, 0xFFFFB340, Ui.REGULAR);
            m.setBackground(Ui.rounded(Ui.alpha(0xFFFF9F0A, 0.14f), Ui.dp(c, 14)));
            m.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
            card.addView(Ui.gap(c, 12));
            card.addView(m, Ui.matchWrap());
        }
        View now = extra == null ? null : extra.findViewWithTag(NOW);
        if (now != null) {
            ((android.view.ViewGroup) now.getParent()).removeView(now);
            card.addView(Ui.gap(c, 12));
            card.addView(now, Ui.matchWrap());
        }
        card.addView(Ui.gap(c, 12));
        card.addView(Ui.text(c, "Next 7 days", 13, Ui.TEXT, Ui.MEDIUM));
        card.addView(Ui.gap(c, 2));
        card.addView(Ui.body(c, week));
        card.addView(Ui.divider(c));
        // only the two goals show; the reasons, steps and buttons are one tap away
        final String key = eyebrow + Goals.badge(goal);
        final LinearLayout more = Ui.vbox(c);
        final TextView how = Ui.text(c, "", 14, color == Ui.TEXT ? Ui.TEXT_2 : color, Ui.MEDIUM);
        how.setMinHeight(Ui.dp(c, 44));
        how.setGravity(Gravity.CENTER_VERTICAL);
        final Runnable show = new Runnable() {
            @Override
            public void run() {
                boolean open = OPEN.contains(key);
                how.setText("Why and how  " + (open ? "\u25b4" : "\u25be"));
                how.setContentDescription(open ? "Hide why and how" : "Why and how");
                more.setVisibility(open ? View.VISIBLE : View.GONE);
            }
        };
        how.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!OPEN.remove(key)) OPEN.add(key);
                show.run();
            }
        });
        show.run();
        card.addView(how, Ui.matchWrap());
        card.addView(more, Ui.matchWrap());
        if (times != null) {
            more.addView(times(c, times), Ui.matchWrap());
            more.addView(Ui.gap(c, 12));
        }
        more.addView(Ui.body(c, why));
        if (ways != null && ways.length > 0) {
            more.addView(Ui.gap(c, 12));
            more.addView(Ui.text(c, Goals.heading(goal), 13, Ui.TEXT, Ui.MEDIUM));
            for (String w : ways) more.addView(bullet(c, w, color), Ui.matchWrap());
        }
        if (extra != null) {
            more.addView(Ui.gap(c, 14));
            more.addView(extra, Ui.matchWrap());
        }
        return card;
    }

    /** Settles something for today, or takes it back, so the next goal can take its place. */
    static void mark(final Context c, final Pages.Nav nav, final boolean rest, final boolean on) {
        if (demo(c)) return;
        Prefs p = Prefs.of(c);
        if (rest) p.setRestDay(on ? (int) LocalDate.now().toEpochDay() : 0);
        else p.setNoCoffee(on ? app.openring.data.Caffeine.day() : 0);
        Snack.saved(c, nav, rest ? on ? "Today is a rest day. Your plan moves on." : "Today is a training day again." : on ? "No more caffeine today. Your goal moved on." : "Caffeine is open again for today.", new Runnable() {
            @Override
            public void run() {
                mark(c, nav, rest, !on);
            }
        }, -1);
        store(c, nav, null, new Runnable() {
            @Override
            public void run() {
                // saved already; what follows takes it to Healthbase
            }
        });
    }

    /** "I had my nap", for one the ring did not see. */
    /** A button of a goal that shows at once instead of under Why and how. */
    private static final String NOW = "now";

    static View napButton(final Context c, final Pages.Nav nav) {
        final boolean marked = app.openring.data.Facts.napped(c);
        TextView b = Ui.button(c, marked ? "I had no nap after all" : "I had my nap", Ui.TEXT_2, false);
        b.setTag(NOW);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nap(c, nav, !marked);
            }
        });
        return b;
    }

    private static void nap(final Context c, final Pages.Nav nav, final boolean on) {
        if (demo(c)) return;
        Prefs.of(c).setNapped(on ? (int) LocalDate.now().toEpochDay() : 0);
        Snack.saved(c, nav, on ? "Nap noted. Your goal moved on." : "Your nap is open again for today.", new Runnable() {
            @Override
            public void run() {
                nap(c, nav, !on);
            }
        }, -1);
        store(c, nav, null, new Runnable() {
            @Override
            public void run() {
                // saved already; what follows takes it to Healthbase
            }
        });
    }

    static String markLabel(boolean rest, boolean marked) {
        return rest ? marked ? "I will train after all" : "Not training today" : marked ? "I will have another one" : "No more coffee today";
    }

    static TextView markButton(final Context c, final Pages.Nav nav, final boolean rest) {
        final boolean marked = rest ? app.openring.data.Facts.rests(c) : app.openring.data.Caffeine.done(c);
        TextView b = Ui.button(c, markLabel(rest, marked), Ui.TEXT_2, false);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mark(c, nav, rest, !marked);
            }
        });
        return b;
    }

    // ------------------------------------------------------------------ charts

    /** Stacked bars, one per day; touch a bar to read it. */
    static final class Stack extends Charts.Scrub {
        private final double[][] parts;
        private final int[] colors;
        private final String[] labels, tips;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        /** @param parts per day the parts from the bottom up; unknown ones are NaN */
        Stack(Context c, double[][] parts, int[] colors, String[] labels, String[] tips) {
            super(c);
            this.parts = parts;
            this.colors = colors;
            this.labels = labels;
            this.tips = tips;
            txt.setColor(Ui.TEXT_3);
            txt.setTextSize(Ui.dp(c, 10));
            txt.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), bottom = getHeight() - Ui.dp(getContext(), 16), top = Ui.dp(getContext(), 26);
            double max = 1;
            for (double[] d : parts) max = Math.max(max, sum(d));
            float slot = w / Math.max(1, parts.length), bw = Math.min(slot * 0.6f, Ui.dp(getContext(), 20));
            int touched = Float.isNaN(scrubX) ? -1 : Math.max(0, Math.min(parts.length - 1, (int) (scrubX / slot)));
            for (int i = 0; i < parts.length; i++) {
                float cx = slot * i + slot / 2, y = bottom;
                for (int k = 0; k < parts[i].length; k++) {
                    if (!(parts[i][k] > 0)) continue;
                    float h = (float) (parts[i][k] / max * (bottom - top));
                    p.setColor(touched < 0 || touched == i ? colors[k] : Ui.alpha(colors[k], 0.45f));
                    r.set(cx - bw / 2, y - h, cx + bw / 2, y);
                    cv.drawRect(r, p);
                    y -= h;
                }
                if (labels != null) cv.drawText(labels[i], cx, getHeight() - Ui.dp(getContext(), 2), txt);
            }
            if (touched >= 0) drawTip(cv, slot * touched + slot / 2, top, bottom, tips[touched]);
        }

        static double sum(double[] v) {
            double s = 0;
            for (double x : v) if (x > 0) s += x;
            return s;
        }
    }

    /** Twelve weeks of gaming, one square per day, Monday on top; tap a square to read it. */
    static final class Heat extends View {
        private final double[] days;
        private final LocalDate from;
        private final TextView out;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Heat(Context c, double[] days, LocalDate from, TextView out) {
            super(c);
            this.days = days;
            this.from = from;
            this.out = out;
            setContentDescription("Gaming per day over the last 12 weeks");
        }

        @Override
        protected void onDraw(Canvas cv) {
            float s = getWidth() / 12f, h = getHeight() / 7f, g = Ui.dp(getContext(), 2);
            for (int i = 0; i < days.length; i++) {
                double m = days[i];
                p.setColor(m < 1 ? Ui.CARD_HI : Ui.alpha(GAME, m < 30 ? 0.4f : m < 90 ? 0.65f : 1f));
                r.set(i / 7 * s + g, i % 7 * h + g, (i / 7 + 1) * s - g, (i % 7 + 1) * h - g);
                cv.drawRoundRect(r, g * 2, g * 2, p);
            }
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                int i = (int) (e.getX() * 12 / getWidth()) * 7 + (int) (e.getY() * 7 / getHeight());
                if (i >= 0 && i < days.length) out.setText(from.plusDays(i).format(DAY) + ": " + (days[i] < 1 ? "no gaming" : NorthStar.hm(days[i]) + " of gaming"));
                performClick();
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }

    private static View legend(Context c, String[] names, int[] colors) {
        LinearLayout l = Ui.vbox(c);
        for (int i = 0; i < names.length; i++) {
            LinearLayout row = Ui.hbox(c);
            View dot = new View(c);
            dot.setBackground(Ui.rounded(colors[i], Ui.dp(c, 5)));
            row.addView(dot, Ui.sized(c, 10, 10));
            TextView t = Ui.text(c, names[i], 12, Ui.TEXT_2, Ui.REGULAR);
            t.setPadding(Ui.dp(c, 8), Ui.dp(c, 2), 0, Ui.dp(c, 2));
            row.addView(t);
            l.addView(row);
        }
        return l;
    }

    private static String known(double min) {
        return Double.isNaN(min) ? "--" : NorthStar.hm(min);
    }

    // ------------------------------------------------------------- screen time

    /** Phone and Mac on one axis, with the habits as parts of the phone. */
    static View together(Context c, Screens.Info in) {
        LinearLayout card = Ui.card(c);
        AllScreens.Day now = in.days[in.days.length - 1];
        card.addView(Ui.caption(c, "Phone and Mac, today"));
        card.addView(Ui.text(c, known(now.total), 44, Ui.TEXT, Ui.LIGHT));
        card.addView(Ui.statRow(c, Ui.stat(c, "Phone", known(now.phone), "", 0), Ui.stat(c, "Mac", known(now.mac), "", MAC), Ui.stat(c, "Both at once", known(now.both), "", 0)));
        String[] names = {AllScreens.HABIT_NAMES[0], AllScreens.HABIT_NAMES[1], AllScreens.HABIT_NAMES[2], "Other phone use", "Mac, phone away"};
        int[] colors = {HABITS[0], HABITS[1], HABITS[2], OTHER, MAC};
        int n = in.days.length;
        double[][] parts = new double[n][];
        String[] labels = new String[n], tips = new String[n];
        for (int i = 0; i < n; i++) {
            AllScreens.Day d = in.days[i];
            double phone = Double.isNaN(d.phone) ? 0 : d.phone;
            parts[i] = new double[] {d.habits[0], d.habits[1], d.habits[2], phone - Stack.sum(d.habits), Double.isNaN(d.total) ? 0 : d.total - phone};
            labels[i] = String.valueOf(d.date.getDayOfMonth());
            tips[i] = d.date.format(DAY) + ": " + (Double.isNaN(d.total) ? "no data" : NorthStar.hm(d.total) + ", phone " + known(d.phone) + ", Mac " + known(d.mac));
        }
        card.addView(new Stack(c, parts, colors, labels, tips), Ui.sized(c, -1, 180));
        card.addView(Ui.gap(c, 8));
        card.addView(legend(c, names, colors));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "The last 14 days. Touch a bar to read it. Time with both screens on counts once. "
                + (in.mac ? "The Mac part comes from Healthbase on your Mac through the sync folder." : "Open Healthbase on your Mac and share the sync folder to add the Mac."), 12, Ui.TEXT_3, Ui.REGULAR));
        if (!in.macApps.isEmpty()) {
            card.addView(Ui.gap(c, 12));
            card.addView(Ui.caption(c, "On your Mac today"));
            for (int i = 0; i < in.macApps.size(); i++) {
                LinearLayout row = Ui.hbox(c);
                row.setPadding(0, Ui.dp(c, 5), 0, Ui.dp(c, 5));
                row.addView(Ui.text(c, in.macApps.get(i), 14, Ui.TEXT, Ui.REGULAR), Ui.weight(1));
                row.addView(Ui.text(c, NorthStar.hm(in.macMinutes.get(i)), 14, Ui.TEXT_2, Ui.REGULAR));
                card.addView(row);
            }
        }
        return card;
    }

    /** Instagram, Facebook and Brave, each with today, the average and 14 days. */
    static View habits(Context c, Screens.Info in) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Habits to watch"));
        int n = in.days.length;
        double[] scroll = new double[7];
        for (int i = 0; i < 7; i++) scroll[i] = in.days[n - 2 - i].scroll;
        for (int h = 0; h < AllScreens.HABITS.length; h++) {
            double[][] parts = new double[n][];
            double[] week = new double[7];
            String[] tips = new String[n];
            for (int i = 0; i < n; i++) {
                double v = in.days[i].habits[h];
                parts[i] = new double[] {v};
                tips[i] = in.days[i].date.format(DAY) + ": " + (Double.isNaN(v) ? "no data" : NorthStar.hm(v));
                if (i >= n - 8 && i < n - 1) week[i - (n - 8)] = v;
            }
            card.addView(Ui.gap(c, 14));
            LinearLayout top = Ui.hbox(c);
            top.addView(Ui.text(c, AllScreens.HABIT_NAMES[h], 16, HABITS[h], Ui.MEDIUM), Ui.weight(1));
            top.addView(Ui.text(c, known(in.days[n - 1].habits[h]) + " today", 15, Ui.TEXT, Ui.MEDIUM));
            card.addView(top);
            double mean = AllScreens.mean(week);
            card.addView(Ui.text(c, (h == 2 ? "Often on while you do something else" : "Scrolling while sitting still")
                    + (Double.isNaN(mean) ? "" : ", " + NorthStar.hm(mean) + " a day last week"), 12, Ui.TEXT_3, Ui.REGULAR));
            card.addView(new Stack(c, parts, new int[] {HABITS[h]}, null, tips), Ui.sized(c, -1, 84));
        }
        double s = AllScreens.mean(scroll);
        if (s >= 5) {
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.body(c, "Instagram and Facebook together take " + NorthStar.hm(s) + " a day. Over a week that is " + Math.round(s * 7 / 60) + " hours of sitting and scrolling."));
        }
        return card;
    }

    /** Sleep after less and after more screen time. */
    static View health(Context c, Screens.Info in) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Screens and your sleep"));
        String[] names = {"In the hour before sleep", "On the day before", "Instagram and Facebook"};
        boolean any = false;
        for (int by = 0; by < 3; by++) {
            double[][] v = AllScreens.compare(in.nights, by);
            if (v == null || v[1][0] - v[0][0] < 5) continue; // both halves are the same: nothing to compare
            any = true;
            card.addView(Ui.gap(c, 10));
            card.addView(Ui.text(c, names[by], 14, Ui.TEXT, Ui.MEDIUM));
            for (int half = 0; half < 2; half++) {
                card.addView(Ui.body(c, (half == 0 ? "Less, " : "More, ") + NorthStar.hm(v[half][0]) + ": slept " + known(v[half][1]) + ", HRV " + Ui.fmt(v[half][2], 0) + " ms, resting heart rate " + Ui.fmt(v[half][3], 0)));
            }
        }
        if (any) {
            card.addView(Ui.gap(c, 8));
            card.addView(Ui.text(c, "Your " + in.nights.size() + " nights split in two halves by screen time. A difference can have other causes, like illness, work or late training.", 12, Ui.TEXT_3, Ui.REGULAR));
        } else {
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.body(c, in.nights.size() < AllScreens.NEED_NIGHTS
                    ? in.nights.size() + " of " + AllScreens.NEED_NIGHTS + " nights with both sleep and screen data. After that you see here how you sleep after less and after more screen time. Wear your ring at night to get there."
                    : "Your screen time was about the same before every night, so there is nothing to compare yet."));
        }
        return card;
    }

    // ------------------------------------------------------------------ gaming

    static View gaming(final Context c, final Pages.Nav nav, Screens.Info in) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Gaming"));
        double week = 0, month = 0;
        int played = 0, n = in.games.length;
        for (int i = Math.max(0, n - 28); i < n; i++) {
            month += in.games[i];
            if (i >= n - 7) week += in.games[i];
            if (in.games[i] >= 1) played++;
        }
        card.addView(Ui.statRow(c, Ui.stat(c, "Last 7 days", NorthStar.hm(week), "", GAME), Ui.stat(c, "Last 28 days", NorthStar.hm(month), "", GAME)));
        TextView read = Ui.text(c, "The last 12 weeks, one square per day, Monday on top. Brighter means longer. Tap a square to read it. "
                + (played == 0 ? "No gaming in the last 28 days." : played + " of the last 28 days had gaming in them."), 12, Ui.TEXT_3, Ui.REGULAR);
        card.addView(new Heat(c, in.games, in.gamesFrom, read), Ui.sized(c, -1, 150));
        card.addView(Ui.gap(c, 6));
        card.addView(read);
        card.addView(Ui.gap(c, 12));
        final TrainPage.Act open = game(c, nav, in);
        TextView log = Ui.button(c, open.label, GAME, true);
        log.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open.run.run();
            }
        });
        card.addView(log, Ui.matchWrap());
        card.addView(Ui.gap(c, 8));
        card.addView(act(c, nav, "Remove last entry", Ui.TEXT_3, false, Undo.GAMES, new Runnable() {
            @Override
            public void run() {
                Screens.undoGame(c);
            }
        }), Ui.matchWrap());
        return card;
    }

    /** A timer from now, or hours already played with the moment they ended. */
    private static void gameSheet(final Context c, final Pages.Nav nav, final Screens.Info in) {
        final LinearLayout box = Ui.vbox(c);
        final android.app.Dialog[] open = new android.app.Dialog[1];
        if (!Double.isNaN(in.playing)) {
            box.addView(Ui.h2(c, "Playing now"));
            box.addView(Ui.text(c, "Started at " + Pages.clock(in.playing, ZoneId.systemDefault()) + (in.mine ? "." : " on your Mac. Stop it there."), 13, Ui.TEXT_2, Ui.REGULAR));
            final TextView clock = Ui.text(c, "", 48, Ui.TEXT, Ui.LIGHT);
            clock.setGravity(Gravity.CENTER);
            clock.setPadding(0, Ui.dp(c, 18), 0, Ui.dp(c, 18));
            box.addView(clock, Ui.matchWrap());
            final TextView stop = Ui.button(c, "", GAME, true);
            final Runnable tick = new Runnable() {
                @Override
                public void run() {
                    long s = Math.max(0, (long) (System.currentTimeMillis() / 1000.0 - in.playing));
                    clock.setText(String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60));
                    stop.setText("Stop and save " + NorthStar.hm(Math.max(1, s / 60)));
                    if (open[0] == null || open[0].isShowing()) clock.postDelayed(this, 1000);
                }
            };
            tick.run();
            if (in.mine) {
                stop.setOnClickListener(done(c, nav, open, "Gaming time saved.", new Runnable() {
                    @Override
                    public void run() {
                        Screens.stopGame(c);
                    }
                }));
                box.addView(stop, Ui.matchWrap());
                box.addView(Ui.gap(c, 10));
                TextView away = Ui.button(c, "Throw this timer away", Ui.TEXT_3, false);
                away.setOnClickListener(done(c, nav, open, "Timer thrown away.", new Runnable() {
                    @Override
                    public void run() {
                        Screens.undoGame(c);
                    }
                }));
                box.addView(away, Ui.matchWrap());
            }
            open[0] = Sheet.form(c, box);
            open[0].show();
            return;
        }
        box.addView(Ui.h2(c, "Gaming"));
        box.addView(Ui.text(c, "Time it from now, or add what you already played.", 13, Ui.TEXT_2, Ui.REGULAR));
        box.addView(Ui.gap(c, 14));
        TextView start = Ui.button(c, "Start timer now", GAME, true);
        start.setOnClickListener(done(c, nav, open, "Timer started. Stop it when you are done.", new Runnable() {
            @Override
            public void run() {
                Screens.startGame(c);
            }
        }));
        box.addView(start, Ui.matchWrap());
        box.addView(Ui.gap(c, 18));
        box.addView(Ui.caption(c, "Or add time you played"));
        box.addView(Ui.gap(c, 8));
        String[] fives = new String[12];
        for (int i = 0; i < 12; i++) fives[i] = i * 5 + " min";
        String[] hours = new String[12];
        for (int i = 0; i < 12; i++) hours[i] = i + " h";
        final android.widget.NumberPicker h = Pickers.wheel(c, 0, 11, hours, "Hours"), m = Pickers.wheel(c, 0, 11, fives, "Minutes");
        h.setValue(1);
        final LocalDate today = LocalDate.now();
        final LocalDate[] day = {today};
        final int[] end = {java.time.LocalTime.now().toSecondOfDay() / 60};
        final TextView add = Ui.button(c, "", GAME, false), on = pill(c, "Today", "Day you finished"), at = pill(c, NorthStar.clock(end[0]), "Time you finished");
        final int[] quick = {30, 60, 90, 120, 180};
        final TextView[] chips = new TextView[quick.length];
        final Runnable show = new Runnable() {
            @Override
            public void run() {
                int min = h.getValue() * 60 + m.getValue() * 5;
                add.setText(min == 0 ? "Pick a duration" : "Add " + NorthStar.hm(min));
                add.setEnabled(min > 0);
                for (int i = 0; i < quick.length; i++) {
                    chips[i].setBackground(Ui.rounded(quick[i] == min ? GAME : Ui.alpha(0xFFFFFFFF, 0.08f), Ui.dp(c, 18)));
                    chips[i].setTextColor(quick[i] == min ? Ui.BG : Ui.TEXT);
                }
                on.setText(name(day[0], today));
                at.setText(NorthStar.clock(end[0]));
            }
        };
        LinearLayout row = Ui.hbox(c);
        for (int i = 0; i < quick.length; i++) {
            final int min = quick[i];
            chips[i] = Ui.text(c, min % 60 == 0 ? min / 60 + " h" : min < 60 ? min + " min" : "1.5 h", 14, Ui.TEXT, Ui.MEDIUM);
            chips[i].setGravity(Gravity.CENTER);
            chips[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    h.setValue(min / 60);
                    m.setValue(min % 60 / 5);
                    show.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(c, 40), 1);
            lp.setMargins(Ui.dp(c, 2), 0, Ui.dp(c, 2), 0);
            row.addView(chips[i], lp);
        }
        box.addView(row, Ui.matchWrap());
        android.widget.NumberPicker.OnValueChangeListener turned = new android.widget.NumberPicker.OnValueChangeListener() {
            @Override
            public void onValueChange(android.widget.NumberPicker p, int a, int b) {
                show.run();
            }
        };
        h.setOnValueChangedListener(turned);
        m.setOnValueChangedListener(turned);
        LinearLayout wheels = Ui.hbox(c);
        wheels.setGravity(Gravity.CENTER);
        wheels.addView(h, Ui.weight(1));
        wheels.addView(m, Ui.weight(1));
        box.addView(wheels, Ui.matchWrap());
        box.addView(Ui.caption(c, "Finished"));
        box.addView(Ui.gap(c, 8));
        on.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Pickers.day(c, "Day you finished", day[0], today, GAME, new Pickers.Day() {
                    @Override
                    public void picked(LocalDate d) {
                        day[0] = d;
                        show.run();
                    }
                });
            }
        });
        at.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Pickers.time(c, "Time you finished", end[0], GAME, new Pickers.Time() {
                    @Override
                    public void picked(int t) {
                        end[0] = t;
                        show.run();
                    }
                });
            }
        });
        LinearLayout when = Ui.hbox(c);
        when.addView(on, Ui.weight(1));
        when.addView(Ui.gap(c, 0), Ui.sized(c, 8, 1));
        when.addView(at, Ui.weight(1));
        box.addView(when, Ui.matchWrap());
        box.addView(Ui.gap(c, 14));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int from = end[0] - h.getValue() * 60 - m.getValue() * 5;
                final double[] s = AllScreens.session(from < 0 ? day[0].minusDays(1) : day[0], Math.floorMod(from, 1440), end[0], System.currentTimeMillis() / 1000.0, ZoneId.systemDefault());
                if (s == null) {
                    Snack.show(c, Snack.WARN, "Pick a time that is already over.");
                    return;
                }
                open[0].dismiss();
                store(c, nav, v, new Runnable() {
                    @Override
                    public void run() {
                        Screens.addGame(c, s);
                    }
                }, "Logged " + NorthStar.hm((s[1] - s[0]) / 60) + " of gaming.", Undo.GAMES, Pages.SCREEN);
            }
        });
        box.addView(add, Ui.matchWrap());
        show.run();
        open[0] = Sheet.form(c, box);
        open[0].show();
    }

    /** Closes the sheet and stores one change. */
    private static View.OnClickListener done(final Context c, final Pages.Nav nav, final android.app.Dialog[] sheet, final String said, final Runnable what) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sheet[0].dismiss();
                store(c, nav, v, what, said, Undo.GAMES, Pages.SCREEN);
            }
        };
    }

    private static TextView pill(Context c, String text, String label) {
        TextView t = Ui.smallButton(c, text, Ui.TEXT);
        t.setContentDescription(label + ", " + text);
        t.setTag(Sheet.CHOICE);
        return t;
    }

    private static String name(LocalDate d, LocalDate today) {
        return d.equals(today) ? "Today" : d.equals(today.minusDays(1)) ? "Yesterday" : d.format(DAY);
    }

    // ---------------------------------------------------------- hour by hour

    static final int[] KINDS = {0xFF0A84FF, 0xFFFF9F0A, 0xFF8E8E93, GAME, 0xFF66D4CF};
    /** Days back the timeline shows. */
    private static int back;

    /** A lane per device from midnight to midnight, 15 minutes a column; touch it to read a moment. */
    static final class Lanes extends Charts.Scrub {
        private final AllScreens.Timeline t;
        private final List<Integer> lanes = new ArrayList<Integer>();
        private final double now;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        /** @param now part of the day that is over, NaN for an earlier day */
        Lanes(Context c, AllScreens.Timeline t, double now) {
            super(c);
            this.t = t;
            this.now = now;
            for (int l = 0; l < AllScreens.LANES.length; l++) if (l != AllScreens.ON_CONSOLE || used(l) > 0) lanes.add(l);
            txt.setTextSize(Ui.dp(c, 11));
            setContentDescription("Screen use hour by hour");
        }

        int height() {
            return 26 + lanes.size() * 62 + 18;
        }

        private double used(int lane) {
            double m = 0;
            for (double[] s : t.slots[lane]) m += Stack.sum(s) - s[AllScreens.REST];
            return m;
        }

        @Override
        protected void onDraw(Canvas cv) {
            Context c = getContext();
            float w = getWidth(), top = Ui.dp(c, 26), bottom = getHeight() - Ui.dp(c, 18), h = Ui.dp(c, 40), row = Ui.dp(c, 62);
            int n = t.slots[0].length;
            float slot = w / n;
            for (int k = 0; k < lanes.size(); k++) {
                int l = lanes.get(k);
                float y = top + k * row + Ui.dp(c, 18);
                txt.setColor(Ui.TEXT_2);
                txt.setTextAlign(Paint.Align.LEFT);
                cv.drawText(AllScreens.LANES[l] + ", " + NorthStar.hm(used(l)), 0, y - Ui.dp(c, 5), txt);
                p.setColor(Ui.CARD_HI);
                r.set(0, y, w, y + h);
                cv.drawRoundRect(r, Ui.dp(c, 6), Ui.dp(c, 6), p);
                for (int i = 0; i < n; i++) {
                    float at = y + h;
                    for (int kind = 0; kind < KINDS.length; kind++) {
                        double m = t.slots[l][i][kind];
                        if (!(m > 0)) continue;
                        float part = (float) Math.min(1, m / AllScreens.SLOT) * h;
                        p.setColor(KINDS[kind]);
                        cv.drawRect(slot * i, at - part, slot * (i + 1) - 0.5f, at, p);
                        at -= part;
                    }
                }
            }
            txt.setColor(Ui.TEXT_3);
            String[] hours = {"12 am", "6 am", "12 pm", "6 pm", "12 am"};
            for (int i = 0; i < 5; i++) {
                txt.setTextAlign(i == 0 ? Paint.Align.LEFT : i == 4 ? Paint.Align.RIGHT : Paint.Align.CENTER);
                cv.drawText(hours[i], w * i / 4, getHeight() - Ui.dp(c, 3), txt);
            }
            if (!Double.isNaN(now)) {
                p.setColor(Ui.TEXT);
                cv.drawRect((float) (w * now), top, (float) (w * now) + Ui.dp(c, 1.5f), bottom, p);
            }
            if (!Float.isNaN(scrubX)) {
                int i = Math.max(0, Math.min(n - 1, (int) (scrubX / slot)));
                StringBuilder s = new StringBuilder(NorthStar.clock(i * AllScreens.SLOT));
                boolean any = false;
                for (int l : lanes) {
                    int most = 0;
                    for (int kind = 1; kind < KINDS.length; kind++) if (t.slots[l][i][kind] > t.slots[l][i][most]) most = kind;
                    if (!(t.slots[l][i][most] > 0)) continue;
                    any = true;
                    s.append(", ").append(AllScreens.LANES[l]).append(' ').append(AllScreens.KINDS[most].toLowerCase(Locale.US)).append(' ').append(Math.max(1, Math.round(Stack.sum(t.slots[l][i])))).append(" min");
                }
                drawTip(cv, slot * i + slot / 2, top, bottom, any ? s.toString() : s + ", no screen");
            }
        }
    }

    static View timeline(final Context c, final Pages.Nav nav, Screens.Info in) {
        LinearLayout card = Ui.card(c);
        final int n = in.timeline.size();
        back = Math.max(0, Math.min(back, n - 1));
        AllScreens.Timeline t = in.timeline.get(n - 1 - back);
        LocalDate today = in.timeline.get(n - 1).date;
        LinearLayout head = Ui.hbox(c);
        head.addView(Ui.h2(c, name(t.date, today) + ", hour by hour"), Ui.weight(1));
        head.addView(step(c, nav, "\u2039", "Day before", 1, back < n - 1), Ui.sized(c, 44, 44));
        head.addView(step(c, nav, "\u203a", "Day after", -1, back > 0), Ui.sized(c, 44, 44));
        card.addView(head);
        List<View> tiles = new ArrayList<View>();
        for (int k = 0; k < KINDS.length; k++) if (k != AllScreens.GAME && k != AllScreens.REST || t.total[k] >= 1) tiles.add(Ui.stat(c, AllScreens.KINDS[k], NorthStar.hm(t.total[k]), "", KINDS[k]));
        for (int i = 0; i < tiles.size(); i += 2) card.addView(Ui.statRow(c, tiles.get(i), i + 1 < tiles.size() ? tiles.get(i + 1) : Ui.vbox(c)));
        java.time.LocalTime clock = java.time.LocalTime.now();
        Lanes lanes = new Lanes(c, t, back == 0 ? clock.toSecondOfDay() / 86400.0 : Double.NaN);
        card.addView(lanes, Ui.sized(c, -1, lanes.height()));
        card.addView(Ui.gap(c, 8));
        card.addView(Ui.text(c, "Each column is 15 minutes, full when the screen was on throughout. Touch it to read a moment. Mac time counts as work, except for video, music and games. "
                + "On the phone, Instagram, Facebook, Brave and other video or music apps are entertainment, mail, calendar and meeting apps are work, the rest is everyday. A video or music left playing while you fall asleep is sleep sounds and is not screen time. Two screens at once count once in the totals.", 12, Ui.TEXT_3, Ui.REGULAR));
        return new Swipe(c, card, card, new Swipe.Turn() {
            @Override
            public boolean can(int by) {
                return back - by >= 0 && back - by < n;
            }

            @Override
            public void turn(int by) {
                int to = back - by;
                if (to < 0 || to >= n) return;
                back = to;
                nav.redraw();
            }
        });
    }

    private static TextView step(Context c, final Pages.Nav nav, String sign, String label, final int by, boolean on) {
        TextView b = Ui.text(c, sign, 26, on ? Ui.TEXT : Ui.TEXT_3, Ui.REGULAR);
        b.setGravity(Gravity.CENTER);
        b.setContentDescription(label);
        b.setEnabled(on);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                back += by;
                nav.redraw();
            }
        });
        return b;
    }

    // ------------------------------------------------------------------ stress

    static final int[] LEVELS = {0xFF30D158, 0xFFA8D158, 0xFFFFD60A, 0xFFFF9F0A, 0xFFFF453A};

    /** Bars for how stressed each day felt, dots under them for the body that night. */
    static final class Felt extends Charts.Scrub {
        private final StressLog.Info in;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Felt(Context c, StressLog.Info in) {
            super(c);
            this.in = in;
            setContentDescription("Stress over the last 28 days");
        }

        @Override
        protected void onDraw(Canvas cv) {
            Context c = getContext();
            int n = StressLog.DAYS;
            float slot = getWidth() / (float) n, top = Ui.dp(c, 26), bottom = getHeight() - Ui.dp(c, 14), dot = Ui.dp(c, 3);
            for (int i = 0; i < n; i++) {
                Integer v = in.felt.get(in.today.minusDays(n - 1 - i));
                float x = slot * i + slot / 2;
                if (v != null) {
                    p.setColor(LEVELS[v - 1]);
                    r.set(x - slot * 0.32f, bottom - (bottom - top) * v / 5f, x + slot * 0.32f, bottom);
                    cv.drawRoundRect(r, dot, dot, p);
                }
                int up = Stress.raised(in.load[i]);
                p.setColor(up < 0 ? Ui.LINE : up == 0 ? LEVELS[0] : up == 1 ? LEVELS[2] : LEVELS[4]);
                cv.drawCircle(x, getHeight() - Ui.dp(c, 5), dot, p);
            }
            if (Float.isNaN(scrubX)) return;
            int i = Math.max(0, Math.min(n - 1, (int) (scrubX / slot))), up = Stress.raised(in.load[i]);
            LocalDate d = in.today.minusDays(n - 1 - i);
            Integer v = in.felt.get(d);
            drawTip(cv, slot * i + slot / 2, top, bottom, d.format(DAY) + ": " + (v == null ? "no answer" : Stress.LEVELS[v - 1].toLowerCase(Locale.US)) + (up < 0 ? ", no night" : up == 0 ? ", body as usual" : ", " + up + " raised"));
        }
    }

    static View stress(final Context c, final Pages.Nav nav, final StressLog.Info in, Screens.Info screens) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Stress"));
        card.addView(Ui.h2(c, "How stressed do you feel today?"));
        card.addView(Ui.gap(c, 8));
        Integer mine = in.felt.get(in.today);
        LinearLayout row = null;
        for (int i = 0; i < 5; i++) {
            final int level = i + 1;
            if (i % 3 == 0) {
                row = Ui.hbox(c);
                card.addView(row, Ui.matchWrap());
                card.addView(Ui.gap(c, 8));
            }
            boolean on = mine != null && mine == level;
            TextView b = on ? Ui.button(c, Stress.LEVELS[i], LEVELS[i], true) : Ui.smallButton(c, Stress.LEVELS[i], LEVELS[i]);
            b.setTextSize(13);
            b.setPadding(Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10));
            b.setContentDescription(Stress.LEVELS[i] + (on ? ", your answer today" : ""));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (demo(c)) return;
                    store(c, nav, v, new Runnable() {
                        @Override
                        public void run() {
                            StressLog.add(c, level);
                        }
                    }, "Saved: " + Stress.LEVELS[level - 1].toLowerCase(Locale.getDefault()) + " today.", Undo.STRESS, Pages.READINESS);
                }
            });
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.setMargins(0, 0, Ui.dp(c, 6), 0);
            row.addView(b, lp);
        }
        int n = StressLog.DAYS, signs = Stress.raised(in.load[n - 1]);
        double[] load = signs >= 0 ? in.load[n - 1] : in.load[n - 2];
        signs = Stress.raised(load);
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "Your body last night: " + (signs < 0 ? "no recent night" : signs == 0 ? "close to your usual" : signs == 1 ? "slightly raised" : "raised"), 15, Ui.TEXT, Ui.MEDIUM));
        for (int f = 0; f < Stress.FIELDS.length; f++) {
            LinearLayout line = Ui.hbox(c);
            line.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
            line.addView(Ui.text(c, Stress.NAMES[f], 14, Ui.TEXT_2, Ui.REGULAR), Ui.weight(1));
            boolean known = !Double.isNaN(load[f]), up = load[f] >= Stress.LIMIT;
            line.addView(Ui.text(c, up ? Stress.RAISED[f] : known ? "close to your usual" : in.nights[f] > Stress.MIN_NIGHTS ? "no recent night" : "learning, " + in.nights[f] + " of 8 nights", 13, up ? Ui.WARN : Ui.TEXT_3, Ui.REGULAR));
            card.addView(line);
        }
        card.addView(Ui.gap(c, 8));
        card.addView(Ui.body(c, Stress.advice(mine == null ? 0 : mine, signs)));
        card.addView(Ui.gap(c, 8));
        card.addView(new Felt(c, in), Ui.sized(c, -1, 130));
        card.addView(Ui.gap(c, 6));
        card.addView(Ui.text(c, "Last 28 days. Bars: how stressed you felt. Dots: your body that night, green for usual, yellow for one raised signal, red for two or more. Touch a day to read it.", 12, Ui.TEXT_3, Ui.REGULAR));
        card.addView(Ui.gap(c, 8));
        double[] sleep = Stress.compare(in.felt, in.sleep), use = screens == null ? null : Stress.compare(in.felt, screens.totals);
        if (sleep != null) card.addView(Ui.body(c, "On stressful days you slept " + NorthStar.hm(sleep[0]) + " the night before, against " + NorthStar.hm(sleep[1]) + " on the others."));
        if (use != null) card.addView(Ui.body(c, "On stressful days you spent " + NorthStar.hm(use[0]) + " on screens, against " + NorthStar.hm(use[1]) + " on the others."));
        if (sleep == null && use == null) {
            card.addView(Ui.text(c, "After at least 3 stressful and 3 calmer days you see here how they differ in sleep and screen time. Answers so far: " + in.felt.size() + ".", 12, Ui.TEXT_3, Ui.REGULAR));
        }
        card.addView(Ui.divider(c));
        card.addView(Ui.text(c, "How to track stress well", 13, Ui.TEXT, Ui.MEDIUM));
        card.addView(Ui.gap(c, 4));
        for (String tip : new String[] {"No watch or ring measures stress itself. How stressed people feel and what their wearable shows often disagree, so both are kept here.",
                "Wear your ring at least five nights a week. Heart rate variability and resting heart rate in sleep are its most reliable signals, compared with your own usual.",
                "Answer at the same time each day, and look at a week, not a day.",
                "Illness, alcohol, heat, late meals and hard training raise the same body signals.",
                "If you answer Stressed or Overwhelmed on most days for two weeks, talk to your doctor. This is not a medical test."}) {
            TextView t = Ui.text(c, "\u2022  " + tip, 12, Ui.TEXT_2, Ui.REGULAR);
            t.setPadding(0, Ui.dp(c, 3), 0, Ui.dp(c, 3));
            card.addView(t);
        }
        return card;
    }

    // ------------------------------------------------------------------ weight

    private static LocalDate weightDay;
    private static String weightTyped = "";

    static View weight(final Context c, final Pages.Nav nav, List<double[]> log) {
        LinearLayout card = Ui.card(c);
        final LocalDate today = LocalDate.now();
        ZoneId z = ZoneId.systemDefault();
        card.addView(Ui.caption(c, "Weight"));
        if (log.isEmpty()) {
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.body(c, "Nothing logged yet. Your first entry starts the line."));
        } else {
            double[] last = log.get(log.size() - 1);
            LocalDate day = Instant.ofEpochSecond((long) last[0]).atZone(z).toLocalDate();
            double avg = BodyWeight.average(log, today, z);
            LinearLayout line = Ui.hbox(c);
            line.setGravity(Gravity.BOTTOM);
            line.addView(Ui.text(c, Ui.fmt(Double.isNaN(avg) ? last[1] : avg, 1), 44, Ui.TEXT, Ui.LIGHT));
            TextView unit = Ui.text(c, Double.isNaN(avg) ? " kg on " + day.format(DAY) : " kg, 7 day average", 14, Ui.TEXT_2, Ui.REGULAR);
            unit.setPadding(0, 0, 0, Ui.dp(c, 9));
            line.addView(unit);
            card.addView(line);
            card.addView(Ui.text(c, "Last weighed " + day.format(DAY) + ": " + Ui.fmt(last[1], 1) + " kg", 12, Ui.TEXT_3, Ui.REGULAR));
            int[] back = {7, 30, 90, 365};
            String[] names = {"In a week", "In a month", "In 3 months", "In a year"};
            List<View> tiles = new ArrayList<View>();
            for (int i = 0; i < back.length; i++) {
                double v = BodyWeight.change(log, today, back[i], z);
                if (!Double.isNaN(v)) tiles.add(Ui.stat(c, names[i], (v >= 0.05 ? "+" : "") + Ui.fmt(Math.abs(v) < 0.05 ? 0 : v, 1), "kg", 0));
            }
            if (!tiles.isEmpty()) card.addView(Ui.statRow(c, tiles.toArray(new View[0])));
            TS avgs = new TS();
            LocalDate done = null;
            for (double[] e : log) {
                LocalDate d = Instant.ofEpochSecond((long) e[0]).atZone(z).toLocalDate();
                if (d.equals(done)) continue;
                done = d;
                avgs.add(d.atTime(12, 0).atZone(z).toEpochSecond(), Math.round(BodyWeight.average(log, d, z) * 10) / 10.0);
            }
            card.addView(new Charts.LineChart(c, avgs, Double.NaN, Double.NaN, Ui.OXY).daily(today, 365).unit(" kg"), Ui.sized(c, -1, 150));
            card.addView(Ui.text(c, "The line is the 7 day average on each day you weighed yourself. Touch it to read any day.", 12, Ui.TEXT_3, Ui.REGULAR));
        }
        card.addView(Ui.gap(c, 12));
        card.addView(weightForm(c, nav, null), Ui.matchWrap());
        card.addView(Ui.gap(c, 8));
        if (!log.isEmpty()) {
            card.addView(act(c, nav, "Remove last entry", Ui.TEXT_3, false, Undo.WEIGHT, new Runnable() {
                @Override
                public void run() {
                    Weights.undo(c);
                }
            }), Ui.matchWrap());
            card.addView(Ui.gap(c, 8));
        }
        card.addView(Ui.text(c, "Weigh in the morning, before breakfast. A kilo up or down from one day to the next is mostly water, so watch the average. "
                + "The newest entry also becomes the weight in your profile, which the calories use.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    /** Weight, day and Save; {@code after} runs once it is accepted, to close a sheet. */
    private static LinearLayout weightForm(final Context c, final Pages.Nav nav, final Runnable after) {
        final LocalDate today = LocalDate.now();
        final boolean card = after == null; // on the page itself: what is typed there stays until it is saved
        if (weightDay != null && weightDay.isAfter(today)) weightDay = null;
        final LocalDate[] picked = {card && weightDay != null ? weightDay : today};
        LinearLayout row = Ui.hbox(c);
        final EditText kg = TrainPage.field(c, "75.0", card ? weightTyped : "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (card) kg.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                weightTyped = s.toString();
            }
        });
        kg.setContentDescription("Weight in kg");
        row.addView(kg, Ui.weight(1));
        row.addView(Ui.text(c, "  kg  ", 14, Ui.TEXT_2, Ui.REGULAR));
        final TextView day = Ui.smallButton(c, name(picked[0], today), Ui.TEXT_2);
        day.setTag(Sheet.CHOICE);
        day.setContentDescription("Day of this weight");
        day.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Pickers.day(c, "Day of this weight", picked[0], today, Ui.OXY, new Pickers.Day() {
                    @Override
                    public void picked(LocalDate d) {
                        picked[0] = d;
                        if (card) weightDay = d;
                        day.setText(name(d, today));
                    }
                });
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, Ui.dp(c, 8), 0);
        row.addView(day, lp);
        TextView save = Ui.button(c, "Save", Ui.OXY, true);
        save.setContentDescription("Save weight");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (demo(c)) return;
                final double w = BodyWeight.parse(kg.getText().toString());
                if (Double.isNaN(w)) {
                    Snack.show(c, Snack.WARN, "Weight must be between 30 and 250 kg.");
                    return;
                }
                final LocalDate on = picked[0];
                if (card) {
                    weightDay = null;
                    weightTyped = "";
                }
                if (after != null) after.run();
                store(c, nav, v, new Runnable() {
                    @Override
                    public void run() {
                        Weights.add(c, on, w);
                    }
                }, "Saved " + Ui.fmt(w, 1) + " kg" + (on.equals(LocalDate.now()) ? "." : " for " + name(on, LocalDate.now()) + "."), Undo.WEIGHT, Pages.BODY);
            }
        });
        row.addView(save);
        return row;
    }

    // ---------------------------------------------------------- blood pressure

    static View pressure(final Context c, final Pages.Nav nav, List<double[]> log) {
        LinearLayout card = Ui.card(c);
        LocalDate today = LocalDate.now();
        ZoneId z = ZoneId.systemDefault();
        card.addView(Ui.caption(c, "Blood pressure"));
        if (log.isEmpty()) {
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.body(c, "Nothing logged yet. Say or type the numbers from your cuff to start."));
        } else {
            double[] last = log.get(log.size() - 1), week = BloodPressure.week(log, today, z);
            LinearLayout line = Ui.hbox(c);
            line.setGravity(Gravity.BOTTOM);
            line.addView(Ui.text(c, week == null ? pair(last[1], last[2]) : pair(week[0], week[1]), 44, Ui.TEXT, Ui.LIGHT));
            TextView unit = Ui.text(c, week == null ? " mmHg on " + Instant.ofEpochSecond((long) last[0]).atZone(z).format(DAY) : " mmHg, 7 day average", 14, Ui.TEXT_2, Ui.REGULAR);
            unit.setPadding(0, 0, 0, Ui.dp(c, 9));
            line.addView(unit);
            card.addView(line);
            boolean urgent = BloodPressure.urgent(last[1], last[2]) && System.currentTimeMillis() / 1000.0 - last[0] < 86400;
            card.addView(Ui.text(c, urgent ? BloodPressure.URGENT : BloodPressure.advice(week), 14, urgent ? Ui.HEART : BloodPressure.high(week) ? Ui.WARN : Ui.TEXT_2, urgent ? Ui.MEDIUM : Ui.REGULAR));
            if (week != null) {
                List<View> tiles = new ArrayList<View>();
                tiles.add(Ui.stat(c, "Readings", Ui.fmt(week[3], 0), "", 0));
                tiles.add(Ui.stat(c, "Days", Ui.fmt(week[4], 0), "of 7", 0));
                if (!Double.isNaN(week[2])) tiles.add(Ui.stat(c, "Pulse", Ui.fmt(week[2], 0), "bpm", 0));
                card.addView(Ui.statRow(c, tiles.toArray(new View[0])));
            }
            String[] names = {"Upper number", "Lower number"};
            int[] colors = {Ui.HEART, Ui.SLEEP};
            for (int k = 0; k < 2; k++) {
                card.addView(Ui.gap(c, 8));
                card.addView(Ui.text(c, names[k], 12, colors[k], Ui.MEDIUM));
                card.addView(new Charts.LineChart(c, daily(log, k + 1, z), Double.NaN, Double.NaN, colors[k]).daily(today, 365).noFill().unit(" mmHg"), Ui.sized(c, -1, 110));
            }
            card.addView(Ui.text(c, "Each point is the average of a day you measured. Touch a line to read any day.", 12, Ui.TEXT_3, Ui.REGULAR));
            card.addView(Ui.gap(c, 8));
            card.addView(Ui.text(c, "Newest readings", 13, Ui.TEXT, Ui.MEDIUM));
            for (int i = log.size() - 1; i >= Math.max(0, log.size() - 5); i--) {
                double[] e = log.get(i);
                java.time.ZonedDateTime t = Instant.ofEpochSecond((long) e[0]).atZone(z);
                LinearLayout row = Ui.hbox(c);
                row.setPadding(0, Ui.dp(c, 5), 0, Ui.dp(c, 5));
                row.addView(Ui.text(c, name(t.toLocalDate(), today) + ", " + NorthStar.clock(t.getHour() * 60 + t.getMinute()), 13, Ui.TEXT_2, Ui.REGULAR), Ui.weight(1));
                row.addView(Ui.text(c, pair(e[1], e[2]) + (Double.isNaN(e[3]) ? "" : ", pulse " + Ui.fmt(e[3], 0)), 14, Ui.TEXT, Ui.REGULAR));
                card.addView(row);
            }
        }
        card.addView(Ui.gap(c, 12));
        TextView add = Ui.button(c, "Log a reading", Ui.HEART, true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                logPressure(c, nav);
            }
        });
        card.addView(add, Ui.matchWrap());
        card.addView(Ui.gap(c, 8));
        if (!log.isEmpty()) {
            card.addView(act(c, nav, "Remove last reading", Ui.TEXT_3, false, Undo.PRESSURE, new Runnable() {
                @Override
                public void run() {
                    Pressures.undo(c);
                }
            }), Ui.matchWrap());
            card.addView(Ui.gap(c, 8));
        }
        card.addView(Ui.text(c, "Sit quietly for five minutes, feet flat and arm at heart height. Take two readings a minute apart, morning and evening, before coffee or training. "
                + "This is a log, not a diagnosis.", 12, Ui.TEXT_3, Ui.REGULAR));
        return card;
    }

    private static String pair(double upper, double lower) {
        return Ui.fmt(upper, 0) + "/" + Ui.fmt(lower, 0);
    }

    /** The mean of each day with a reading, at noon. {@code log} is sorted by time. */
    private static TS daily(List<double[]> log, int field, ZoneId z) {
        TS out = new TS();
        for (int i = 0; i < log.size(); ) {
            LocalDate d = Instant.ofEpochSecond((long) log.get(i)[0]).atZone(z).toLocalDate();
            double sum = 0;
            int n = 0;
            for (; i < log.size() && Instant.ofEpochSecond((long) log.get(i)[0]).atZone(z).toLocalDate().equals(d); i++, n++) sum += log.get(i)[field];
            out.add(d.atTime(12, 0).atZone(z).toEpochSecond(), Math.round(sum / n));
        }
        return out;
    }

    /** A reading said, typed as a sentence or typed as numbers, and when it was taken, now unless another time is said or picked. */
    static void logPressure(final Context c, final Pages.Nav nav) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h2(c, "Log your blood pressure"));
        box.addView(Ui.gap(c, 4));
        box.addView(Ui.text(c, "Say it, type it, or fill in the numbers. The pulse can stay empty.", 13, Ui.TEXT_2, Ui.REGULAR));
        box.addView(Ui.gap(c, 14));
        final EditText words = TrainPage.field(c, "120 over 80, pulse 62, at 7 am", "", InputType.TYPE_CLASS_TEXT);
        words.setContentDescription("Your reading in words");
        box.addView(words, Ui.matchWrap());
        box.addView(Ui.gap(c, 12));
        box.addView(new Dictation(c, words), Ui.matchWrap());
        box.addView(Ui.gap(c, 6));
        final String hint = "Both numbers, and the pulse if you like.";
        final TextView heard = Ui.text(c, hint, 12, Ui.TEXT_3, Ui.REGULAR);
        box.addView(heard);
        box.addView(Ui.gap(c, 14));
        String[] names = {"Upper", "Lower", "Pulse"}, hints = {"120", "80", "62"}, spoken = {"Upper number, systolic", "Lower number, diastolic", "Pulse, optional"};
        final EditText[] in = new EditText[3];
        LinearLayout row = Ui.hbox(c);
        for (int i = 0; i < 3; i++) {
            LinearLayout col = Ui.vbox(c);
            col.addView(Ui.text(c, names[i], 12, Ui.TEXT_2, Ui.REGULAR));
            col.addView(Ui.gap(c, 4));
            in[i] = TrainPage.field(c, hints[i], "", InputType.TYPE_CLASS_NUMBER);
            in[i].setContentDescription(spoken[i]);
            col.addView(in[i], Ui.matchWrap());
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.setMargins(0, 0, i < 2 ? Ui.dp(c, 8) : 0, 0);
            row.addView(col, lp);
        }
        box.addView(row, Ui.matchWrap());
        box.addView(Ui.gap(c, 12));
        final long[] at = {0}; // 0 is now
        final TextView when = Ui.smallButton(c, "Measured now", Ui.TEXT_2);
        when.setContentDescription("When you measured, now");
        when.setTag(Sheet.CHOICE);
        when.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                java.time.ZonedDateTime was = at[0] == 0 ? java.time.ZonedDateTime.now() : Instant.ofEpochSecond(at[0]).atZone(ZoneId.systemDefault());
                final LocalDate day = was.toLocalDate();
                Pickers.time(c, "When did you measure?", was.getHour() * 60 + was.getMinute(), Ui.HEART, new Pickers.Time() {
                    @Override
                    public void picked(final int m) {
                        Pickers.day(c, "On which day?", day, LocalDate.now(), Ui.HEART, new Pickers.Day() {
                            @Override
                            public void picked(LocalDate d) {
                                long t = d.atTime(m / 60, m % 60).atZone(ZoneId.systemDefault()).toEpochSecond();
                                if (t > System.currentTimeMillis() / 1000 + 300) {
                                    Snack.show(c, Snack.WARN, "That is still to come. Pick an earlier time.");
                                    return;
                                }
                                at[0] = t;
                                when.setText(name(d, LocalDate.now()) + ", " + NorthStar.clock(m));
                                when.setContentDescription("When you measured, " + when.getText());
                            }
                        });
                    }
                });
            }
        });
        words.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(android.text.Editable s) {
                double[] r = BloodPressure.inWords(s.toString(), java.time.ZonedDateTime.now());
                heard.setText(r != null ? "Filled in below. Check it, then save." : s.length() == 0 ? hint : "No reading in that yet. Say both numbers, like 120 over 80.");
                if (r == null) return;
                for (int i = 0; i < 3; i++) in[i].setText(Double.isNaN(r[i]) ? "" : Ui.fmt(r[i], 0));
                at[0] = (long) r[3];
                java.time.ZonedDateTime t = Instant.ofEpochSecond(at[0]).atZone(ZoneId.systemDefault());
                when.setText(at[0] == 0 ? "Measured now" : name(t.toLocalDate(), LocalDate.now()) + ", " + NorthStar.clock(t.getHour() * 60 + t.getMinute()));
                when.setContentDescription("When you measured, " + when.getText());
            }
        });
        box.addView(when, Ui.matchWrap());
        box.addView(Ui.gap(c, 10));
        final android.app.Dialog[] open = new android.app.Dialog[1];
        TextView save = Ui.button(c, "Save", Ui.HEART, true);
        save.setContentDescription("Save blood pressure");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (demo(c)) return;
                final double[] r = BloodPressure.parse(in[0].getText().toString(), in[1].getText().toString(), in[2].getText().toString());
                if (r == null) {
                    Snack.show(c, Snack.WARN, "Check the numbers. The upper one is the larger.");
                    return;
                }
                final long t = at[0] == 0 ? System.currentTimeMillis() / 1000 : at[0];
                open[0].dismiss();
                store(c, nav, null, new Runnable() {
                    @Override
                    public void run() {
                        Pressures.add(c, t, r);
                    }
                }, "Saved " + Ui.fmt(r[0], 0) + "/" + Ui.fmt(r[1], 0) + ".", Undo.PRESSURE, Pages.BODY);
            }
        });
        box.addView(save, Ui.matchWrap());
        open[0] = Sheet.form(c, box);
        FoodPage.keyboard(open[0], words);
    }

    // ------------------------------------------------- the same logs from the button above the footer

    static void logWeight(Context c, Pages.Nav nav) {
        LinearLayout box = Ui.vbox(c);
        box.addView(Ui.h2(c, "Log your weight"));
        box.addView(Ui.gap(c, 14));
        final android.app.Dialog[] open = new android.app.Dialog[1];
        box.addView(weightForm(c, nav, new Runnable() {
            @Override
            public void run() {
                open[0].dismiss();
            }
        }), Ui.matchWrap());
        open[0] = Sheet.form(c, box);
        open[0].show();
    }

    static void logStress(final Context c, final Pages.Nav nav) {
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        for (int i = 0; i < 5; i++) {
            final int level = i + 1;
            items.add(new Sheet.Item(app.openring.R.drawable.ic_stress, LEVELS[i], Stress.LEVELS[i], null, null, new Runnable() {
                @Override
                public void run() {
                    if (demo(c)) return;
                    store(c, nav, null, new Runnable() {
                        @Override
                        public void run() {
                            StressLog.add(c, level);
                        }
                    }, "Saved: " + Stress.LEVELS[level - 1].toLowerCase(Locale.getDefault()) + " today.", Undo.STRESS, Pages.READINESS);
                }
            }));
        }
        Sheet.pick(c, "How stressed do you feel today?", null, items, false);
    }

    /** Opens the gaming sheet; while a game runs the button says for how long. */
    static TrainPage.Act game(final Context c, final Pages.Nav nav, final Screens.Info in) {
        String label = Double.isNaN(in.playing) ? "Log gaming" : "Playing " + NorthStar.hm(Math.max(0, (System.currentTimeMillis() / 1000.0 - in.playing) / 60));
        return new TrainPage.Act(Double.isNaN(in.playing) ? app.openring.R.drawable.ic_add : app.openring.R.drawable.ic_game, label, GAME, new Runnable() {
            @Override
            public void run() {
                if (!demo(c)) gameSheet(c, nav, in);
            }
        });
    }

    // ----------------------------------------------------------------- storing

    /** Takes back the last entry of one log. */
    private static TextView act(final Context c, final Pages.Nav nav, String label, int color, boolean filled, final String log, final Runnable what) {
        final TextView b = filled ? Ui.button(c, label, color, true) : Ui.smallButton(c, label, color);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (demo(c)) return;
                b.setEnabled(false); // one tap is one entry
                store(c, nav, v, what, "Last entry removed.", log, -1);
            }
        });
        return b;
    }

    /** Changes a log away from the screen, copies the logs to the sync folder and shows the page again. */
    private static void store(Context c, Pages.Nav nav, View v, Runnable what) {
        store(c, nav, v, what, null, null, -1);
    }

    /** And says so, with an Undo that puts {@code log}, one of {@link Undo}, back. */
    private static void store(final Context c, final Pages.Nav nav, final View v, final Runnable what, final String said, final String log, final int page) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Runnable back = log == null ? null : Undo.of(c, log);
                what.run();
                // the sheet the tap came from may be gone by now, the page is not
                (c instanceof android.app.Activity ? ((android.app.Activity) c).getWindow().getDecorView() : v).post(new Runnable() {
                    @Override
                    public void run() {
                        nav.reload();
                        if (said == null) return;
                        Snack.saved(c, nav, said, back == null ? null : new Runnable() {
                            @Override
                            public void run() {
                                store(c, nav, v, back, "Taken back.", null, -1);
                            }
                        }, page);
                    }
                });
                AutoExport.runLogs(c);
            }
        }).start();
    }

    static boolean demo(final Context c) {
        if (!Prefs.of(c).demo()) return false;
        Snack.show(c, Snack.INFO, "This is demo data. Leave the demo in Settings.", new Snack.Act("Settings", new Runnable() {
            @Override
            public void run() {
                c.startActivity(new android.content.Intent(c, SettingsActivity.class));
            }
        }));
        return true;
    }
}
