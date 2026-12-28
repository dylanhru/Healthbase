package app.openring.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.R;
import app.openring.core.analysis.TellLog;
import app.openring.data.AutoExport;
import app.openring.data.Prefs;
import app.openring.data.Tell;

/** Say anything in one note: Healthbase on the Mac sorts it into the food, caffeine, weight and workout logs, and keeps feedback on the app. */
final class TellCard {
    private TellCard() {}

    static final int COLOR = Ui.OXY;
    /** Seconds a note stays on the card. */
    private static final long SHOWN = 86400;

    /** {@code listen}: the microphone is on at once; otherwise the keyboard opens. */
    static void open(final Context c, final Pages.Nav nav, boolean listen) {
        if (!Prefs.of(c).demo() && Prefs.of(c).syncDir() == null) {
            Snack.show(c, Snack.WARN, "Choose a sync folder in Settings first.");
            return;
        }
        LinearLayout box = Ui.vbox(c);
        TextView save = Ui.button(c, "Send", COLOR, true);
        box.addView(Sheet.head(c, "Tell Healthbase", "Log your day in one go, or say what should change in the app.", save), Ui.matchWrap());
        box.addView(Ui.gap(c, 14));
        final EditText in = TrainPage.field(c, "Coffee and two eggs at 8, weighed 74 kilos. Or: make the sleep page shorter", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setContentDescription("Tell Healthbase");
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setHorizontallyScrolling(false); // a long note wraps, the keyboard keeps its Done key
        Sheet.big(in);
        box.addView(in, Ui.matchWrap());
        box.addView(Ui.gap(c, 14));
        final Dictation ears = new Dictation(c, in);
        box.addView(ears, Ui.matchWrap());
        final Dialog d = Sheet.form(c, box);
        final Runnable go = new Runnable() {
            @Override
            public void run() {
                if (ears.listening()) {
                    ears.stop(this);
                    return;
                }
                String said = TellLog.clean(in.getText().toString());
                if (said.isEmpty() || Cards.demo(c)) return;
                Tell.add(c, said);
                d.dismiss();
                final String id = Tell.notes(c).get(0).id;
                send(c, nav);
                Snack.saved(c, nav, "Saved. Your Mac sorts it.", new Runnable() {
                    @Override
                    public void run() {
                        back(c, nav, id);
                    }
                }, -1);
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
        if (!listen) {
            FoodPage.keyboard(d, in);
            return;
        }
        d.show();
        ears.post(new Runnable() {
            @Override
            public void run() {
                ears.start();
            }
        });
    }

    private static void back(Context c, Pages.Nav nav, String id) {
        Tell.takeBack(c, id);
        send(c, nav);
        Snack.saved(c, nav, "Taken back. Your Mac removes what it logged from it.", null, -1);
    }

    /** Writes the notes to the sync folder at once and draws the page again. */
    static void send(Context c, Pages.Nav nav) {
        AutoExport.logsSoon(c);
        nav.redraw();
    }

    /** The button, and what became of the notes of the last day. */
    static View card(final Activity a, final Pages.Nav nav) {
        final LinearLayout card = Ui.card(a);
        card.addView(Ui.caption(a, "Tell Healthbase"));
        card.addView(Ui.gap(a, 6));
        card.addView(Ui.body(a, "Say what you ate, drank, weighed or trained, or what should change in the app. Your Mac sorts it."));
        card.addView(Ui.gap(a, 12));
        TextView say = Ui.button(a, "Speak", Dictation.COLOR, true);
        say.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(a, nav, true);
            }
        });
        card.addView(say, Ui.matchWrap());
        boolean waits = false;
        int n = 0;
        for (final TellLog.Note t : Tell.notes(a)) {
            if (t.at < System.currentTimeMillis() / 1000 - SHOWN && t.done) continue;
            waits |= !t.done;
            if (n++ == 3) break;
            LinearLayout row = Ui.vbox(a);
            row.setPadding(0, Ui.dp(a, 12), 0, 0);
            row.setBackground(Ui.touch(a, 10));
            row.addView(Ui.text(a, t.said, 15, Ui.TEXT, Ui.REGULAR));
            row.addView(Ui.text(a, Instant.ofEpochSecond(t.at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())) + ". " + t.state(), 12, t.done && t.missed.isEmpty() ? Ui.TEXT_3 : Ui.TEMP, Ui.REGULAR));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ask(a, nav, t);
                }
            });
            card.addView(row, Ui.matchWrap());
        }
        if (waits && !Prefs.of(a).demo()) app.openring.data.Syncthing.waiting(a);
        if (waits && !Prefs.of(a).demo()) card.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!card.isAttachedToWindow()) return;
                if (a.hasWindowFocus()) look(a, nav);
                card.postDelayed(this, 8000);
            }
        }, 8000);
        return card;
    }

    /** Reads the Mac's answer; the page is only drawn again when there is a new one. */
    private static void look(final Activity a, final Pages.Nav nav) {
        final String before = states(a);
        new Thread(new Runnable() {
            @Override
            public void run() {
                Tell.take(a);
                if (states(a).equals(before)) return;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!a.isDestroyed()) nav.reload();
                    }
                });
            }
        }).start();
    }

    private static String states(Context c) {
        StringBuilder sb = new StringBuilder();
        for (TellLog.Note t : Tell.notes(c)) sb.append(t.id).append(t.state()).append('\n');
        return sb.toString();
    }

    private static void ask(final Context c, final Pages.Nav nav, final TellLog.Note t) {
        if (Cards.demo(c)) return;
        List<Sheet.Item> items = new ArrayList<Sheet.Item>();
        items.add(new Sheet.Item(R.drawable.ic_delete, Ui.HEART, "Take it back", t.did.isEmpty() ? "Removes this note" : "Also removes everything logged from it", null, new Runnable() {
            @Override
            public void run() {
                back(c, nav, t.id);
            }
        }));
        Sheet.pick(c, t.said, t.state(), items, false);
    }
}
