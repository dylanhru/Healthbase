package app.openring.ui;

import android.app.Dialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

import app.openring.core.analysis.NorthStar;
import app.openring.core.training.Training;

/** Bottom sheets to pick a day or a time, with Close and Save at the top. */
final class Pickers {
    private Pickers() {}

    interface Day {
        void picked(LocalDate day);
    }

    interface Time {
        void picked(int minutes);
    }

    /** The sheet with its bar; {@code save} runs before it closes. */
    private static Dialog sheet(Context c, String title, View content, int color, final Runnable save) {
        final Dialog s = new Dialog(c);
        s.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.vbox(c);
        float r = Ui.dp(c, 28);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(Ui.CARD, 0);
        bg.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        int p = Ui.dp(c, 18);
        box.setPadding(p, Ui.dp(c, 12), p, Ui.dp(c, 22));
        LinearLayout bar = Ui.hbox(c);
        bar.addView(end(c, "Close", Ui.TEXT_2, Gravity.START, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                s.dismiss();
            }
        }), Ui.sized(c, 72, 48));
        TextView t = Ui.text(c, title, 16, Ui.TEXT, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        bar.addView(t, Ui.weight(1));
        bar.addView(end(c, "Save", color, Gravity.END, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save.run();
                s.dismiss();
            }
        }), Ui.sized(c, 72, 48));
        box.addView(bar, Ui.matchWrap());
        box.addView(content, Ui.matchWrap());
        s.setContentView(box);
        Window w = s.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        return s;
    }

    private static TextView end(Context c, String label, int color, int side, View.OnClickListener l) {
        TextView t = Ui.text(c, label, 16, color, Ui.MEDIUM);
        t.setGravity(side | Gravity.CENTER_VERTICAL);
        t.setOnClickListener(l);
        return t;
    }

    /** Days up to {@code max}. */
    static void day(Context c, String title, LocalDate value, LocalDate max, int color, final Day then) {
        final Calendar cal = new Calendar(c, value, max, color);
        sheet(c, title, cal.view, color, new Runnable() {
            @Override
            public void run() {
                then.picked(cal.value);
            }
        }).show();
    }

    /** The picked day in large, then a month to tap; a tap on the month's name lists the months of a year. */
    private static final class Calendar {
        final LinearLayout root;
        final Swipe view;
        LocalDate value;
        private final Context c;
        private final LocalDate max;
        private final int color;
        private YearMonth shown;
        private boolean months;

        Calendar(Context c, LocalDate value, LocalDate max, int color) {
            this.c = c;
            this.value = value;
            this.max = max;
            this.color = color;
            shown = YearMonth.from(value);
            root = Ui.vbox(c);
            view = new Swipe(c, root, root, new Swipe.Turn() {
                @Override
                public void turn(int by) {
                    turnBy(by);
                }
            });
            draw();
        }

        private void draw() {
            root.removeAllViews();
            LinearLayout top = Ui.hbox(c);
            top.addView(Ui.text(c, value.format(DateTimeFormatter.ofPattern("EEE, d MMMM yyyy", Locale.getDefault())), 22, Ui.TEXT, Ui.LIGHT), Ui.weight(1));
            TextView now = Ui.smallButton(c, "Today", color);
            now.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    value = max;
                    shown = YearMonth.from(max);
                    months = false;
                    draw();
                }
            });
            top.addView(now);
            root.addView(top, Ui.matchWrap());
            root.addView(Ui.gap(c, 10));

            LinearLayout move = Ui.hbox(c);
            move.addView(arrow("\u2039", months ? "Year before" : "Month before", -1, true), Ui.sized(c, 48, 48));
            TextView name = Ui.text(c, months ? String.valueOf(shown.getYear()) : shown.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())) + " \u25be", 16, Ui.TEXT, Ui.MEDIUM);
            name.setGravity(Gravity.CENTER);
            name.setContentDescription("Choose month and year");
            name.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    months = !months;
                    draw();
                }
            });
            move.addView(name, new LinearLayout.LayoutParams(0, Ui.dp(c, 48), 1));
            YearMonth last = YearMonth.from(max);
            move.addView(arrow("\u203a", months ? "Year after" : "Month after", 1, months ? shown.getYear() < last.getYear() : shown.isBefore(last)), Ui.sized(c, 48, 48));
            root.addView(move, Ui.matchWrap());
            if (months) monthList(last);
            else grid();
        }

        private TextView arrow(String sign, String label, final int step, boolean on) {
            TextView b = Ui.text(c, sign, 28, on ? Ui.TEXT : Ui.TEXT_3, Ui.REGULAR);
            b.setGravity(Gravity.CENTER);
            b.setContentDescription(label);
            b.setEnabled(on);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    turnBy(step);
                }
            });
            return b;
        }

        private void turnBy(int step) {
            shown = months ? shown.plusYears(step) : shown.plusMonths(step);
            if (shown.isAfter(YearMonth.from(max))) shown = YearMonth.from(max);
            draw();
        }

        private void monthList(YearMonth last) {
            for (int r = 0; r < 4; r++) {
                LinearLayout row = Ui.hbox(c);
                for (int k = 1; k <= 3; k++) {
                    final YearMonth m = YearMonth.of(shown.getYear(), r * 3 + k);
                    boolean on = !m.isAfter(last), here = m.equals(YearMonth.from(value));
                    row.addView(cell(m.getMonth().getDisplayName(TextStyle.SHORT, Locale.getDefault()), on, here, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            shown = m;
                            months = false;
                            draw();
                        }
                    }), new LinearLayout.LayoutParams(0, Ui.dp(c, 56), 1));
                }
                root.addView(row, Ui.matchWrap());
            }
        }

        private void grid() {
            LinearLayout names = Ui.hbox(c);
            for (DayOfWeek d : DayOfWeek.values()) {
                TextView t = Ui.text(c, d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), 12, Ui.TEXT_3, Ui.REGULAR);
                t.setGravity(Gravity.CENTER);
                names.addView(t, Ui.weight(1));
            }
            root.addView(names, Ui.matchWrap());
            LocalDate d = Training.monday(shown.atDay(1));
            for (int w = 0; w < 6; w++) { // always six weeks, so the sheet keeps its height
                LinearLayout row = Ui.hbox(c);
                for (int k = 0; k < 7; k++, d = d.plusDays(1)) {
                    final LocalDate day = d;
                    boolean in = YearMonth.from(d).equals(shown);
                    TextView t = cell(in ? String.valueOf(d.getDayOfMonth()) : "", in && !d.isAfter(max), d.equals(value) && in, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            value = day;
                            draw();
                        }
                    });
                    if (in) t.setContentDescription(d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())));
                    LinearLayout slot = Ui.vbox(c);
                    slot.setGravity(Gravity.CENTER);
                    slot.addView(t, Ui.sized(c, 42, 42));
                    row.addView(slot, Ui.weight(1));
                }
                root.addView(row, Ui.matchWrap());
            }
        }

        private TextView cell(String label, boolean on, boolean picked, View.OnClickListener l) {
            TextView t = Ui.text(c, label, 15, picked ? Ui.BG : on ? Ui.TEXT : Ui.TEXT_3, picked ? Ui.MEDIUM : Ui.REGULAR);
            t.setGravity(Gravity.CENTER);
            if (picked) t.setBackground(Ui.rounded(color, Ui.dp(c, 21)));
            if (on) t.setOnClickListener(l);
            return t;
        }
    }

    /** Hour, minute in steps of five, and am or pm on wheels. */
    static void time(Context c, String title, int minutes, int color, final Time then) {
        final NumberPicker h = wheel(c, 1, 12, null, "Hour"), m = wheel(c, 0, 11, steps(), "Minutes"), half = wheel(c, 0, 1, new String[] {"am", "pm"}, "am or pm");
        int at = Math.min(287, (minutes + 2) / 5);
        h.setValue(at / 12 % 12 == 0 ? 12 : at / 12 % 12);
        m.setValue(at % 12);
        half.setValue(at / 144);
        final TextView big = Ui.text(c, "", 40, Ui.TEXT, Ui.LIGHT);
        big.setGravity(Gravity.CENTER);
        NumberPicker.OnValueChangeListener show = new NumberPicker.OnValueChangeListener() {
            @Override
            public void onValueChange(NumberPicker p, int a, int b) {
                big.setText(NorthStar.clock(read(h, m, half)));
            }
        };
        LinearLayout box = Ui.vbox(c), wheels = Ui.hbox(c);
        for (NumberPicker p : new NumberPicker[] {h, m, half}) {
            p.setOnValueChangedListener(show);
            wheels.addView(p, Ui.weight(1));
        }
        show.onValueChange(h, 0, 0);
        box.addView(big, Ui.matchWrap());
        box.addView(wheels, Ui.matchWrap());
        sheet(c, title, box, color, new Runnable() {
            @Override
            public void run() {
                then.picked(read(h, m, half));
            }
        }).show();
    }

    private static int read(NumberPicker h, NumberPicker m, NumberPicker half) {
        return h.getValue() % 12 * 60 + m.getValue() * 5 + half.getValue() * 720;
    }

    private static String[] steps() {
        String[] s = new String[12];
        for (int i = 0; i < 12; i++) s[i] = String.format(Locale.US, "%02d", i * 5);
        return s;
    }

    private static NumberPicker wheel(Context c, int from, int to, String[] names, String label) {
        NumberPicker p = new NumberPicker(c);
        p.setMinValue(from);
        p.setMaxValue(to);
        if (names != null) p.setDisplayedValues(names);
        p.setWrapSelectorWheel(to > 1);
        p.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS); // turning only, no keyboard
        p.setContentDescription(label);
        return p;
    }
}
