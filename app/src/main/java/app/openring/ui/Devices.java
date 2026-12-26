package app.openring.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import app.openring.core.analysis.Combine;
import app.openring.data.Prefs;
import app.openring.data.Watch;

/** Cards that show the Oura Ring and the Pixel Watch together, and which of them a number came from. */
final class Devices {
    private Devices() {}

    static final int RING = Ui.SLEEP, WATCH = Ui.GOOD;
    static final String[] ALL = {"asleep_min", "rhr", "hrv", "spo2", "breath", "temp_dev", "steps"};

    static String name(String field) {
        if ("asleep_min".equals(field)) return "Sleep";
        if ("rhr".equals(field)) return "Resting HR";
        if ("hrv".equals(field)) return "HRV";
        if ("spo2".equals(field)) return "Oxygen";
        if ("breath".equals(field)) return "Breathing";
        if ("temp_dev".equals(field)) return "Temp vs usual";
        return "Steps";
    }

    static String show(String field, double v) {
        if (Double.isNaN(v)) return "--";
        if ("asleep_min".equals(field)) return Ui.hm(v);
        if ("temp_dev".equals(field)) return Pages.signed(v);
        return Ui.fmt(v, "breath".equals(field) ? 1 : 0);
    }

    /** How far apart the two may be before the average is marked; 0 means never marked. */
    private static double limit(String field) {
        if ("asleep_min".equals(field)) return 90;
        if ("hrv".equals(field)) return 25;
        if ("spo2".equals(field) || "breath".equals(field)) return 3;
        if ("temp_dev".equals(field)) return 0.7;
        return 0;
    }

    /** One line under a value: which device it is from. */
    static String source(DayData d, String field) {
        double r = d.ring(field), w = d.watch(field);
        if (Double.isNaN(r) && Double.isNaN(w)) return "No data from ring or watch";
        if ("rhr".equals(field) && d.ringAround()) return (Double.isNaN(r) ? "No ring night" : "Ring, while asleep") + (Double.isNaN(w) ? "" : ". Watch " + show(field, w));
        if (Double.isNaN(w)) return "Ring only";
        if (Double.isNaN(r)) return "Watch only";
        double only = d.ringOnlySteps(d.date);
        if ("steps".equals(field) && !Double.isNaN(only)) return "Watch " + show(field, w) + ", ring while the watch was off " + show(field, only);
        return ("steps".equals(field) ? "Highest of ring " : "Average of ring ") + show(field, r) + " and watch " + show(field, w);
    }

    /** The selected day: together, ring, watch. Null when the watch has nothing for these fields. */
    static View day(Context c, DayData d, String... fields) {
        boolean any = false, apart = false;
        for (String f : fields) any |= !Double.isNaN(d.watch(f));
        if (!any) return null;
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Ring and watch this day"));
        card.addView(row(c, true, "", "Together", "Ring", "Watch"));
        for (String f : fields) {
            double r = d.ring(f), w = d.watch(f);
            if (Double.isNaN(r) && Double.isNaN(w)) continue;
            boolean far = limit(f) > 0 && Combine.differ(r, w, limit(f));
            apart |= far;
            card.addView(row(c, false, name(f) + (far ? " *" : ""), show(f, d.both(f)), show(f, r), show(f, w)));
        }
        if (apart) card.addView(note(c, "* The two devices differ a lot here, so treat the average with care."));
        return card;
    }

    /** Averages per day over the last 7 and 30 days, up to the selected date. */
    static View averages(Context c, DayData d) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Your averages, ring and watch"));
        card.addView(row(c, true, "", "7 days", "30 days", "Ring 30", "Watch 30"));
        for (String f : ALL) {
            if ("temp_dev".equals(f)) continue; // already a difference from your usual, its average is about zero
            double month = Combine.mean(d.bothSeries(f, 30));
            if (Double.isNaN(month)) continue;
            card.addView(row(c, false, name(f), show(f, Combine.mean(d.bothSeries(f, 7))), show(f, month),
                    show(f, Combine.mean(d.ringSeries(f, 30))), show(f, Combine.mean(d.watchSeries(f, 30)))));
        }
        card.addView(note(c, "Days with both devices are averaged. Steps are matched by time: the watch count, plus ring steps from times the watch was off. Today's unfinished steps are left out. "
                + "Resting HR is never mixed: the ring gives your lowest while asleep and the watch normally reads higher, so the ring counts and the watch only without one."));
        return card;
    }

    /** What each device last delivered. */
    static View status(Context c, DayData d) {
        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, "Your devices"));
        card.addView(Ui.gap(c, 8));
        card.addView(device(c, RING, "Oura Ring", "Bluetooth to this phone. Healthbase's three scores use the ring alone."));
        String sleep = Watch.newest(d.watchDays, "asleep_min"), steps = Watch.newest(d.watchDays, "steps");
        String text;
        if (sleep != null || steps != null) {
            text = "Through Google Health and Healthbase on your Mac. Newest sleep: " + date(sleep) + ". Newest steps: " + date(steps) + ".";
        } else if (Prefs.of(c).syncDir() == null) {
            text = "Not connected. Choose the sync folder in Settings, then Healthbase on your Mac sends the watch data here.";
        } else {
            text = "No watch data in the sync folder yet. Open Healthbase on your Mac and let the folder sync.";
        }
        card.addView(device(c, WATCH, "Pixel Watch", text));
        return card;
    }

    private static String date(String iso) {
        return iso == null ? "none" : LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()));
    }

    private static View device(Context c, int color, String name, String text) {
        LinearLayout l = Ui.vbox(c);
        l.setPadding(0, Ui.dp(c, 6), 0, Ui.dp(c, 6));
        LinearLayout top = Ui.hbox(c);
        View dot = new View(c);
        dot.setBackground(Ui.rounded(color, Ui.dp(c, 5)));
        LinearLayout.LayoutParams lp = Ui.sized(c, 10, 10);
        lp.setMargins(0, 0, Ui.dp(c, 10), 0);
        top.addView(dot, lp);
        top.addView(Ui.text(c, name, 16, Ui.TEXT, Ui.MEDIUM));
        l.addView(top);
        l.addView(Ui.body(c, text));
        return l;
    }

    private static View note(Context c, String s) {
        TextView t = Ui.text(c, s, 12, Ui.TEXT_3, Ui.REGULAR);
        t.setPadding(0, Ui.dp(c, 10), 0, 0);
        return t;
    }

    /** A table row: a label, then values. The last two columns are the ring and the watch. */
    private static View row(Context c, boolean head, String label, String... values) {
        LinearLayout row = Ui.hbox(c);
        row.setPadding(0, Ui.dp(c, 7), 0, Ui.dp(c, 7));
        row.addView(Ui.text(c, label, 13, Ui.TEXT_2, Ui.REGULAR), Ui.weight(1.35f));
        for (int i = 0; i < values.length; i++) {
            int own = i == values.length - 2 ? RING : i == values.length - 1 ? WATCH : Ui.TEXT;
            boolean single = i >= values.length - 2;
            TextView t = Ui.text(c, values[i], head ? 11 : 13, head ? (single ? own : Ui.TEXT_2) : single ? Ui.TEXT_2 : Ui.TEXT,
                    single && !head ? Ui.REGULAR : Ui.MEDIUM);
            t.setGravity(android.view.Gravity.END);
            row.addView(t, Ui.weight(1));
        }
        return row;
    }
}
