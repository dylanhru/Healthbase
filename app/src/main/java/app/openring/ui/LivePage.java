package app.openring.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

import java.time.LocalDate;

import app.openring.core.analysis.TS;
import app.openring.data.Json;

/** The newest readings of ring and watch with their age, and the way to a reading every second. */
final class LivePage {
    private LivePage() {}

    static View build(final Context c, DayData d, final Pages.Nav nav, String syncLine) {
        LinearLayout root = Ui.vbox(c);
        double now = System.currentTimeMillis() / 1000.0;
        JSONArray last = d.watchLive.optJSONArray("last");
        double watchAt = last == null ? Double.NaN : last.optDouble(0), watchHr = last == null ? Double.NaN : last.optDouble(1);
        double ringAt = d.now == null ? Double.NaN : d.now.hrAt, ringHr = d.now == null ? Double.NaN : d.now.hr;
        boolean watch = !Double.isNaN(watchAt) && (Double.isNaN(ringAt) || watchAt >= ringAt);
        double hr = watch ? watchHr : ringHr, at = watch ? watchAt : ringAt;

        LinearLayout head = Ui.card(c);
        head.addView(Ui.caption(c, "Newest heart rate"));
        LinearLayout line = Ui.hbox(c);
        line.setGravity(Gravity.BOTTOM);
        TextView big = Ui.text(c, Ui.fmt(hr, 0), 72, Ui.TEXT, Ui.NUMBER);
        big.setLetterSpacing(-0.04f);
        line.addView(big);
        TextView unit = Ui.text(c, " bpm", 16, Ui.TEXT_2, Ui.REGULAR);
        unit.setPadding(0, 0, 0, Ui.dp(c, 14));
        line.addView(unit);
        head.addView(line);
        head.addView(Ui.text(c, Double.isNaN(hr) ? "No readings yet. Sync your ring or open Healthbase on your Mac."
                : (watch ? "Pixel Watch, " : "Oura Ring, ") + age(now - at), 14, Double.isNaN(hr) ? Ui.TEXT_2 : watch ? Devices.WATCH : Devices.RING, Ui.MEDIUM));
        head.addView(Ui.gap(c, 14));
        TextView live = Ui.button(c, "Measure every second with the ring", Ui.HEART, true);
        live.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nav.live();
            }
        });
        head.addView(live, Ui.matchWrap());
        head.addView(Ui.gap(c, 8));
        TextView sync = Ui.smallButton(c, "Get the newest ring data", Devices.RING);
        sync.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                nav.sync();
            }
        });
        head.addView(sync, Ui.matchWrap());
        root.addView(head);

        TS w = new TS();
        JSONArray beats = d.watchLive.optJSONArray("heart");
        for (int i = 0; beats != null && i < beats.length(); i++) {
            JSONArray p = beats.optJSONArray(i);
            if (p != null) w.add(p.optDouble(0), p.optDouble(1));
        }
        double from = w.isEmpty() ? now - 3600 : w.t(0), to = w.isEmpty() ? now : w.t(w.size() - 1);
        root.addView(Pages.chartCard(c, "Pixel Watch, minute by minute", new Charts.LineChart(c, w, from, Math.max(to, from + 60), Devices.WATCH).unit(" bpm")
                .empty("No watch readings in the sync folder"), "Comes through Healthbase on your Mac every 5 minutes while the Mac is on. Touch the line to read any time."));

        double ds = d.date.atStartOfDay(d.zone).toEpochSecond(), de = d.date.plusDays(1).atStartOfDay(d.zone).toEpochSecond();
        root.addView(Pages.chartCard(c, "Oura Ring, " + MainActivity.dateTitle(d.date),
                new Charts.LineChart(c, Json.series(d.day == null ? null : d.day.optJSONArray("hr_day")), ds, de, Devices.RING).unit(" bpm").zone(d.zone)
                        .empty("No ring readings this day"), "Each point is a quarter hour average."));

        LinearLayout steps = Ui.card(c);
        steps.addView(Ui.caption(c, "Steps, " + MainActivity.dateTitle(d.date)));
        double ws = d.date.equals(LocalDate.now()) && d.watchLive.has("steps") ? Json.d(d.watchLive, "steps") : d.watch("steps");
        steps.addView(Ui.statRow(c, Ui.stat(c, "Pixel Watch", Ui.fmt(ws, 0), "", Devices.WATCH), Ui.stat(c, "Oura Ring", Ui.fmt(d.ring("steps"), 0), "est.", Devices.RING)));
        root.addView(steps);
        root.addView(Pages.rightNow(c, d.now));

        LinearLayout from2 = Ui.card(c);
        from2.addView(Ui.caption(c, "Where it comes from"));
        from2.addView(Ui.gap(c, 6));
        from2.addView(Ui.body(c, syncLine));
        from2.addView(Ui.gap(c, 8));
        from2.addView(Ui.body(c, "The ring saves readings and hands them over at each sync. The watch sends its readings in batches, so they are usually a few minutes old. "
                + "This page looks for new ones every minute while it is open."));
        root.addView(from2);
        return root;
    }

    static String age(double seconds) {
        long m = Math.round(Math.max(0, seconds) / 60);
        if (m < 1) return "just now";
        if (m < 60) return m + " min ago";
        if (m < 48 * 60) return Math.round(m / 60.0) + " h ago";
        return Math.round(m / 1440.0) + " days ago";
    }
}
