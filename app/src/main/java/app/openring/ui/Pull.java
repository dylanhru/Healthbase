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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.openring.R;

/** Pulling a page down from its top starts a sync. A small sign slides in over the page, which itself stays where it is, so nothing can be left out of place. */
final class Pull extends FrameLayout {
    private final View page;
    private final Runnable sync;
    private final LinearLayout sign;
    private final ImageView icon;
    private final TextView word;
    private final int slop, far, hidden;
    private float downX, downY;
    private boolean pulling, armed, on = true;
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
        sign.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 18), 0);
        android.graphics.drawable.GradientDrawable glass = Ui.rounded(Ui.blend(Ui.CARD, 0xFFFFFFFF, 0.12f), Ui.dp(c, 21));
        glass.setStroke(Ui.dp(c, 1), Ui.alpha(0xFFFFFFFF, 0.18f));
        sign.setBackground(glass);
        sign.setElevation(Ui.dp(c, 8));
        hidden = -Ui.dp(c, 56);
        sign.setTranslationY(hidden);
        sign.setAlpha(0);
        addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(sign, new LayoutParams(LayoutParams.WRAP_CONTENT, Ui.dp(c, 42), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    /** Only pages with data of the ring start a sync. */
    void allow(boolean on) {
        this.on = on;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (!on) return false;
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            pulling = armed = false;
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !pulling && e.getPointerCount() == 1 && dy > slop && dy > Math.abs(dx) * 1.2f && !page.canScrollVertically(-1)) {
            pulling = true;
            downY = e.getY();
            removeCallbacks(back);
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
                sign.setTranslationY(hidden + Math.min(1, y / far) * (Ui.dp(getContext(), 14) - hidden));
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

    /** Let go far enough: the sign stays for a moment and its arrows turn, so it is clear that something started. */
    private void hold() {
        pulling = armed = false;
        word.setText("Syncing");
        word.setTextColor(Ui.TEXT_2);
        sign.animate().translationY(Ui.dp(getContext(), 14)).alpha(1).setDuration(180).setInterpolator(new DecelerateInterpolator(2)).start();
        icon.animate().rotationBy(540).setDuration(1100).setInterpolator(new LinearInterpolator()).start();
        postDelayed(back, 1100);
    }

    private void stop() {
        pulling = armed = false;
        sign.animate().translationY(hidden).alpha(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
    }
}
