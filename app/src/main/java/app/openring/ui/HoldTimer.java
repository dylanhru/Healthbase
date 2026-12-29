package app.openring.ui;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** After a set the rest runs by itself until one tap says you are ready. Then it counts five seconds down, beeps, then counts the hold up and beeps again at the aim; Stop hands over the time on the clock, which is not yet what was held. */
final class HoldTimer extends LinearLayout {
    interface Done {
        void held(int seconds);
    }

    private static final int LEAD = 5;
    private final TextView time, button;
    private final Done done;
    /** When the hold starts (elapsed real time), 0 while stopped. */
    private long start;
    private boolean beeped, reached;
    private int aim;
    private String label = "Start timer";
    /** When the rest is over (elapsed real time), 0 while there is none. */
    private long until;
    private boolean rested;
    private final LinearLayout length;
    private final Runnable resting = new Runnable() {
        @Override
        public void run() {
            if (until == 0) return;
            long left = (until - SystemClock.elapsedRealtime() + 999) / 1000;
            time.setText(left > 0 ? "Rest " + left / 60 + ":" + String.format(java.util.Locale.US, "%02d", left % 60) : "Rest is over");
            if (left <= 0 && !rested) {
                rested = true;
                time.setTextColor(TrainPage.COLOR);
                length.setVisibility(GONE);
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                beep();
            }
            if (!rested) postDelayed(this, 200);
        }
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (start == 0) return;
            long ms = SystemClock.elapsedRealtime() - start;
            if (ms < 0) {
                time.setText("Ready in " + ((-ms + 999) / 1000));
            } else {
                if (!beeped) beep();
                beeped = true;
                time.setText(ms / 1000 + " s");
                if (aim > 0 && !reached && ms >= aim * 1000L) {
                    reached = true;
                    beep();
                    time.setTextColor(TrainPage.COLOR);
                }
            }
            postDelayed(this, 100);
        }
    };

    HoldTimer(Context c, Done done) {
        super(c);
        this.done = done;
        setOrientation(VERTICAL);
        time = Ui.text(c, "0 s", 44, Ui.TEXT, Ui.LIGHT);
        time.setGravity(Gravity.CENTER);
        addView(time, Ui.matchWrap());
        length = Ui.hbox(c);
        length.setGravity(Gravity.CENTER);
        length.setPadding(0, 0, 0, Ui.dp(c, 12)); // a margin on one side would push the centred buttons out of the row
        for (final int by : new int[] {-30, 30}) {
            TextView b = Ui.smallButton(c, by < 0 ? "30 s less" : "30 s more", Ui.TEXT_2);
            b.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    app.openring.data.Prefs p = app.openring.data.Prefs.of(getContext());
                    int was = p.restSeconds(), now = Math.max(30, Math.min(600, was + by));
                    p.setRestSeconds(now);
                    if (until != 0) until += (now - was) * 1000L;
                }
            });
            LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lp.setMargins(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
            length.addView(b, lp);
        }
        length.setVisibility(GONE);
        addView(length, Ui.matchWrap());
        button = Ui.button(c, "Start timer", TrainPage.COLOR, false);
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle();
            }
        });
        addView(button, Ui.matchWrap());
        TextView note = Ui.text(c, "Five seconds to get in position, then a beep, and another one at your aim. After Stop you say how long you really held, and saving it starts your rest.", 12, Ui.TEXT_3, Ui.REGULAR);
        note.setPadding(0, Ui.dp(c, 6), 0, 0);
        addView(note);
    }

    boolean running() {
        return start != 0;
    }

    /** Starts the rest before the next set. One tap ends it, early or late, and counts you in. */
    void rest() {
        until = SystemClock.elapsedRealtime() + app.openring.data.Prefs.of(getContext()).restSeconds() * 1000L;
        rested = false;
        length.setVisibility(VISIBLE);
        button.setText("I'm ready");
        removeCallbacks(resting);
        resting.run();
    }

    private void restOver() {
        until = 0;
        removeCallbacks(resting);
        length.setVisibility(GONE);
    }

    /** Ready for the next set; {@code aim} in seconds, 0 for none. */
    void next(String label, int aim) {
        restOver();
        this.label = label;
        this.aim = aim;
        time.setText("0 s");
        time.setTextColor(Ui.TEXT);
        button.setText(label);
    }

    private void toggle() {
        if (start == 0) {
            restOver();
            start = SystemClock.elapsedRealtime() + LEAD * 1000;
            beeped = reached = false;
            time.setTextColor(Ui.TEXT);
            button.setText("Stop");
            tick.run();
            return;
        }
        long held = (SystemClock.elapsedRealtime() - start) / 1000;
        start = 0;
        removeCallbacks(tick);
        button.setText(label);
        if (held < 1) {
            time.setText("0 s");
            return;
        }
        time.setText(held + " s");
        done.held((int) Math.min(600, held));
    }

    private void beep() {
        try {
            final ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 200);
            postDelayed(new Runnable() {
                @Override
                public void run() {
                    tone.release();
                }
            }, 400);
        } catch (RuntimeException e) {
            // no free audio track: the numbers still count
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        start = 0;
        restOver();
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
