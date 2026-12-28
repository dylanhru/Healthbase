package app.openring.ui;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Counts five seconds down, beeps, then counts the hold up and beeps again at the aim; Stop hands over the time on the clock, which is not yet what was held. */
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
        button = Ui.button(c, "Start timer", TrainPage.COLOR, false);
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle();
            }
        });
        addView(button, Ui.matchWrap());
        TextView note = Ui.text(c, "Five seconds to get in position, then a beep, and another one at your aim. After Stop you say how long you really held.", 12, Ui.TEXT_3, Ui.REGULAR);
        note.setPadding(0, Ui.dp(c, 6), 0, 0);
        addView(note);
    }

    boolean running() {
        return start != 0;
    }

    /** Ready for the next set; {@code aim} in seconds, 0 for none. */
    void next(String label, int aim) {
        this.label = label;
        this.aim = aim;
        time.setText("0 s");
        time.setTextColor(Ui.TEXT);
        button.setText(label);
    }

    private void toggle() {
        if (start == 0) {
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
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
