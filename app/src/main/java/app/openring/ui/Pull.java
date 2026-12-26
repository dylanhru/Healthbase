package app.openring.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.openring.R;

/** Pulling a page down from its top starts a sync. The page follows the finger and shows when to let go. */
final class Pull extends FrameLayout {
    private final View page;
    private final Runnable sync;
    private final LinearLayout sign;
    private final ImageView icon;
    private final TextView word;
    private final int slop, far;
    private float downX, downY;
    private boolean pulling, armed;

    Pull(Context c, View page, Runnable sync) {
        super(c);
        this.page = page;
        this.sync = sync;
        // a little before the page itself would start to scroll
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 4 / 5;
        far = Ui.dp(c, 64);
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
                float dy = Math.max(0, e.getY() - downY), y = far * 2 * (1 - (float) Math.exp(-dy / (far * 2.6f)));
                page.setTranslationY(y);
                sign.setAlpha(Math.min(1, y / far));
                icon.setRotation(y / far * 270);
                boolean now = y >= far;
                if (now != armed || word.length() == 0) {
                    word.setText(now ? "Let go to sync" : "Pull down to sync");
                    if (now) performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                }
                armed = now;
                break;
            case MotionEvent.ACTION_UP:
                boolean go = armed;
                stop();
                if (go) sync.run();
                break;
            case MotionEvent.ACTION_CANCEL:
                stop();
                break;
            default:
                break;
        }
        return true;
    }

    private void stop() {
        pulling = armed = false;
        page.animate().translationY(0).setDuration(200).start();
        sign.animate().alpha(0).setDuration(200).start();
        word.setText("");
    }
}
