package app.openring.ui;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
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
    }

    private final View page;
    private final Turn turn;
    private final int slop;
    private float downX, downY;
    private boolean off, dragging;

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
                if (dragging) page.setTranslationX(dx * 0.3f);
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    stop();
                    if (Math.abs(dx) > Ui.dp(getContext(), 48)) turn.turn(dx < 0 ? 1 : -1);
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

    private void stop() {
        if (dragging) page.animate().translationX(0).setDuration(160).start();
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
