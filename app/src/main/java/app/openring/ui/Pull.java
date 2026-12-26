package app.openring.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.openring.R;

/** Pulling a page down from its top starts a sync. The page follows the finger, stays open for a moment while it syncs and springs back. */
final class Pull extends FrameLayout {
    private final View page;
    private final Runnable sync;
    private final LinearLayout sign;
    private final ImageView icon;
    private final TextView word;
    private final int slop, far;
    private float downX, downY;
    private boolean pulling, armed;
    private final Runnable back = new Runnable() {
        @Override
        public void run() {
            stop();
        }
    };

    Pull(Context c, View page, Runnable sync) {
        super(c);
        this.page = page;
        this.sync = sync;
        // a little before the page itself would start to scroll
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 4 / 5;
        far = Ui.dp(c, 72);
        sign = Ui.hbox(c);
        sign.setGravity(Gravity.CENTER);
        icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_sync);
        icon.setImageTintList(ColorStateList.valueOf(Ui.TEXT_2));
        sign.addView(icon, Ui.sized(c, 22, 22));
        word = Ui.text(c, "", 13, Ui.TEXT_2, Ui.MEDIUM);
        word.setPadding(Ui.dp(c, 8), 0, 0, 0);
        sign.addView(word);
        sign.setAlpha(0);
        addView(sign, new LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 56), Gravity.TOP));
        addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            pulling = armed = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !pulling && e.getPointerCount() == 1 && dy > slop && dy > Math.abs(dx) * 1.2f && !page.canScrollVertically(-1)) {
            pulling = true;
            downY = e.getY();
            removeCallbacks(back);
            page.animate().cancel();
            sign.animate().cancel();
            icon.animate().cancel();
            word.setText("");
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        return pulling;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!pulling) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                // the further, the heavier
                float dy = Math.max(0, e.getY() - downY), y = far * 2.4f * (1 - (float) Math.exp(-dy / (far * 2.8f)));
                page.setTranslationY(y);
                sign.setAlpha(Math.min(1, y / far * 1.4f));
                icon.setRotation(Math.min(1.2f, y / far) * 270);
                boolean now = y >= far;
                if (now != armed || word.length() == 0) {
                    word.setText(now ? "Let go to sync" : "Pull down to sync");
                    word.setTextColor(now ? Ui.TEXT : Ui.TEXT_2);
                    if (now) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                }
                armed = now;
                break;
            case MotionEvent.ACTION_UP:
                if (armed) {
                    hold();
                    sync.run();
                } else stop();
                break;
            case MotionEvent.ACTION_CANCEL:
                stop();
                break;
            default:
                break;
        }
        return true;
    }

    /** Let go far enough: the page rests just below the sign, whose arrows turn, so it is clear that something started. */
    private void hold() {
        pulling = armed = false;
        word.setText("Syncing");
        word.setTextColor(Ui.TEXT_2);
        page.animate().translationY(Ui.dp(getContext(), 56)).setDuration(260).setInterpolator(new DecelerateInterpolator(2)).start();
        icon.animate().rotationBy(540).setDuration(1100).setInterpolator(new LinearInterpolator()).start();
        postDelayed(back, 1100);
    }

    private void stop() {
        pulling = armed = false;
        page.animate().translationY(0).setDuration(420).setInterpolator(new OvershootInterpolator(0.9f)).start();
        sign.animate().alpha(0).setDuration(200).start();
    }
}
