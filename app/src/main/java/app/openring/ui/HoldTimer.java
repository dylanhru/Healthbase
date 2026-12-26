package app.openring.ui;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Counts five seconds down, beeps, then counts the hold up; Stop hands over the seconds. */
final class HoldTimer extends LinearLayout {
    interface Done {
        void held(int seconds);
    }

    private static final int LEAD = 5;
    private final TextView time, button;
    private final Done done;
    /** When the hold starts (elapsed real time), 0 while stopped. */
    private long start;
    private boolean beeped;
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
        TextView note = Ui.text(c, "Five seconds to get in position, then a beep. Take off the second or two it takes you to reach the phone.", 12, Ui.TEXT_3, Ui.REGULAR);
        note.setPadding(0, Ui.dp(c, 6), 0, 0);
        addView(note);
    }

    private void toggle() {
        if (start == 0) {
            start = SystemClock.elapsedRealtime() + LEAD * 1000;
            beeped = false;
            button.setText("Stop");
            tick.run();
            return;
        }
        long held = (SystemClock.elapsedRealtime() - start) / 1000;
        start = 0;
        removeCallbacks(tick);
        button.setText("Start timer");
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
