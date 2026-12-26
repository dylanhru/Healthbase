package app.openring.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;

/**
 * Steps through days or months with a sideways swipe, next to the arrows that do the same: to the left
 * for the next one, to the right for the one before. Charts read with the finger, rows that scroll
 * sideways and a Swipe inside this one keep their own touches.
 */
final class Swipe extends FrameLayout {
    interface Turn {
        /** +1 for the next day or month, -1 for the one before; does nothing at the last one. */
        void turn(int by);

        /** False at the last one: the page then only gives a little. */
        default boolean can(int by) {
            return true;
        }
    }

    private final View page;
    private final Turn turn;
    private final int slop;
    private float downX, downY;
    private boolean off, dragging;
    private VelocityTracker speed;
    static final PathInterpolator SETTLE = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);

    /** Wraps {@code content}; {@code page} is the part of it that moves along with the finger. */
    Swipe(Context c, View content, View page, Turn turn) {
        super(c);
        this.page = page;
        this.turn = turn;
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 3 / 2;
        addView(content);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return follow(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        follow(e);
        return true;
    }

    /** True once the finger is swiping sideways. */
    private boolean follow(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && speed != null) speed.clear();
        if (speed == null) speed = VelocityTracker.obtain();
        speed.addMovement(e);
        float dx = e.getX() - downX, dy = e.getY() - downY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                off = taken(this, downX, downY);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                stop();
                off = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (off) break;
                if (!dragging) {
                    if (Math.abs(dy) > slop && Math.abs(dy) >= Math.abs(dx)) off = true;
                    else if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                // the page is under the finger; at the last day it only gives a little
                if (dragging) page.setTranslationX(turn.can(dx < 0 ? 1 : -1) ? dx : dx * 0.15f);
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    speed.computeCurrentVelocity(1000);
                    float v = speed.getXVelocity();
                    boolean flung = Math.abs(v) > Ui.dp(getContext(), 400) && v < 0 == dx < 0 && Math.abs(dx) > Ui.dp(getContext(), 24);
                    int by = dx < 0 ? 1 : -1;
                    if (turn.can(by) && (flung || Math.abs(dx) > page.getWidth() * 0.4f)) leave(by);
                    else stop();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                stop();
                break;
            default:
                break;
        }
        return dragging;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (speed != null) speed.recycle();
        speed = null;
    }

    /** The page goes on in the direction it was pushed, and the next one follows it in from the other side. */
    private void leave(final int by) {
        dragging = false;
        final float w = page.getWidth();
        page.animate().translationX(-by * w).setDuration(140).setInterpolator(SETTLE).withEndAction(new Runnable() {
            @Override
            public void run() {
                turn.turn(by);
                page.setTranslationX(by * w * 0.35f);
                page.setAlpha(0);
                page.animate().translationX(0).alpha(1).setDuration(250).setInterpolator(SETTLE).withEndAction(null).start();
            }
        }).start();
    }

    private void stop() {
        if (dragging) page.animate().translationX(0).setDuration(250).setInterpolator(SETTLE).withEndAction(null).start();
        dragging = false;
    }

    /** Whether something under the finger uses sideways movement itself. */
    private static boolean taken(ViewGroup g, float x, float y) {
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View v = g.getChildAt(i);
            float cx = x + g.getScrollX() - v.getLeft() - v.getTranslationX(), cy = y + g.getScrollY() - v.getTop() - v.getTranslationY();
            if (v.getVisibility() != View.VISIBLE || cx < 0 || cy < 0 || cx >= v.getWidth() || cy >= v.getHeight()) continue;
            if (v instanceof Swipe || v instanceof Charts.Scrub && v.isEnabled()) return true;
            if (v instanceof HorizontalScrollView && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))) return true;
            if (v instanceof ViewGroup && taken((ViewGroup) v, cx, cy)) return true;
        }
        return false;
    }
}
