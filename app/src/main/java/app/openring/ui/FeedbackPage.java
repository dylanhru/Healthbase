package app.openring.ui;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.openring.R;
import app.openring.core.analysis.TellLog;
import app.openring.data.Prefs;
import app.openring.data.Syncthing;
import app.openring.data.Tell;

/** Everything said about the app in Tell Healthbase, newest first, and what became of it. Healthbase shows the same table. */
final class FeedbackPage {
    private FeedbackPage() {}

    static final int COLOR = 0xFFBF5AF2;
    /** Rows that show the person's own words. */
    private static final Set<String> OPEN = new HashSet<String>();

    static View build(final Context c, final Pages.Nav nav) {
        LinearLayout root = Ui.vbox(c);
        List<TellLog.Feedback> rows = Tell.feedback(c);
        int open = 0;
        boolean waits = false;
        for (TellLog.Feedback f : rows) {
            if (!f.state.equals("done")) open++;
            waits |= f.state.equals("wait");
        }
        LinearLayout head = Ui.card(c);
        head.addView(Ui.caption(c, "Your feedback"));
        head.addView(Ui.gap(c, 6));
        head.addView(Ui.body(c, "What you say about the app in Tell Healthbase is kept here word for word, from this phone and from your Mac. To have it worked on, ask Claude Code on your Mac to go through your Healthbase feedback."));
        root.addView(head);

        LinearLayout card = Ui.card(c);
        card.addView(Ui.caption(c, rows.isEmpty() ? "Nothing yet" : rows.size() + " sent, " + open + " open"));
        if (rows.isEmpty()) {
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.body(c, "Tap Give feedback and say what should change in the app."));
        } else {
            card.addView(line(c, Ui.text(c, "Date and time", 12, Ui.TEXT_3, Ui.MEDIUM), Ui.text(c, "Feedback", 12, Ui.TEXT_3, Ui.MEDIUM), Ui.text(c, "Status", 12, Ui.TEXT_3, Ui.MEDIUM)), Ui.matchWrap());
            for (final TellLog.Feedback f : rows) {
                View rule = new View(c);
                rule.setBackgroundColor(Ui.LINE);
                card.addView(rule, Ui.sized(c, -1, 1));
                ZonedDateTime at = Instant.ofEpochSecond(f.at).atZone(ZoneId.systemDefault());
                String when = at.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) + "\n" + at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()));
                boolean shown = OPEN.contains(f.id);
                LinearLayout said = Ui.vbox(c);
                TextView title = Ui.text(c, f.title.isEmpty() ? f.said : f.title, 15, Ui.TEXT, Ui.REGULAR);
                if (!shown) {
                    title.setMaxLines(4);
                    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                }
                said.addView(title);
                if (shown && !f.title.isEmpty()) {
                    said.addView(Ui.gap(c, 4));
                    said.addView(Ui.text(c, "\u201c" + f.said + "\u201d", 13, Ui.TEXT_2, Ui.REGULAR));
                }
                if (shown) {
                    said.addView(Ui.gap(c, 10));
                    TextView drop = Ui.smallButton(c, "Delete", Ui.HEART);
                    drop.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            ask(c, nav, f);
                        }
                    });
                    said.addView(drop, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                }
                LinearLayout row = line(c, Ui.text(c, when, 13, Ui.TEXT_2, Ui.REGULAR), said, Ui.text(c, f.status, 13, f.state.equals("done") ? TrainPage.COLOR : f.state.equals("open") ? COLOR : Ui.TEXT_3, Ui.MEDIUM));
                row.setBackground(Ui.touch(c, 10));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (!OPEN.remove(f.id)) OPEN.add(f.id);
                        nav.redraw();
                    }
                });
                card.addView(row, Ui.matchWrap());
            }
            card.addView(Ui.gap(c, 6));
            card.addView(Ui.text(c, waits ? "What still waits is sorted by your Mac, and leaves this list if it was not about the app. Tap a row for your own words or to delete it." : "Tap a row for your own words or to delete it.", 12, Ui.TEXT_3, Ui.REGULAR));
        }
        root.addView(card);
        if (waits && !Prefs.of(c).demo()) Syncthing.waiting(c);
        return root;
    }

    private static void ask(final Context c, final Pages.Nav nav, final TellLog.Feedback f) {
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        items.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Delete", f.state.equals("wait") ? "Not sorted yet, so nothing in this note is logged" : "Gone here, and on your Mac with the next sync. This cannot be undone", null, new Runnable() {
            @Override
            public void run() {
                if (Cards.demo(c)) return;
                Tell.drop(c, f);
                OPEN.remove(f.id);
                TellCard.send(c, nav);
                Snack.saved(c, nav, "Feedback deleted.", null, -1);
            }
        }));
        Sheet.pick(c, "Delete this feedback?", f.title.isEmpty() ? f.said : f.title, items, false);
    }

    private static LinearLayout line(Context c, View when, View what, View status) {
        LinearLayout row = Ui.hbox(c);
        row.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
        row.addView(when, new LinearLayout.LayoutParams(Ui.dp(c, 66), LinearLayout.LayoutParams.WRAP_CONTENT));
        row.addView(what, Ui.weight(1));
        status.setPadding(Ui.dp(c, 10), 0, 0, 0);
        row.addView(status, new LinearLayout.LayoutParams(Ui.dp(c, 92), LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }
}
