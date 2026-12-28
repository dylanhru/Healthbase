package app.openring.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.NumberPicker;

/**
 * Lets a bottom sheet follow the finger down. Let go past a third of its height, or with a flick, and it
 * closes; otherwise it settles back. It sees every touch before the list inside does, so a sheet can be
 * pulled from anywhere: from the handle always, from the list when that stands at its top.
 */
final class Drag extends FrameLayout {
    /** Height of the strip at the top of a sheet that belongs to the handle. */
    static final int HANDLE = 22;
    private static final float DIM = 0.6f;

    private final Dialog dialog;
    private final View sheet;
    private final int slop;
    private float downX, downY;
    private boolean off, dragging, closing;
    private VelocityTracker speed;

    Drag(Context c, Dialog dialog, View sheet) {
        super(c);
        this.dialog = dialog;
        this.sheet = sheet;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    /** The short bar at the top that shows a sheet can be pulled. */
    static View handle(Context c) {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Ui.TEXT_3);
        return new View(c) {
            @Override
            protected void onDraw(Canvas cv) {
                float w = Ui.dp(getContext(), 36), h = Ui.dp(getContext(), 5), x = (getWidth() - w) / 2, y = Ui.dp(getContext(), 9);
                cv.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p);
            }
        };
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (closing) return true;
        float dx = e.getX() - downX, dy = e.getY() - downY;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                dragging = false;
                float x = downX - sheet.getLeft(), y = downY - sheet.getTop();
                off = x < 0 || y < 0 || x >= sheet.getWidth() || y >= sheet.getHeight()
                        || y > Ui.dp(getContext(), HANDLE + 26) && sheet instanceof ViewGroup && taken((ViewGroup) sheet, x, y);
                if (speed != null) speed.recycle();
                speed = VelocityTracker.obtain();
                sheet.animate().cancel();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (dragging) settle();
                off = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (off || dragging) break;
                if (dy > slop && dy > Math.abs(dx)) {
                    dragging = true;
                    downY += slop; // a quick flick may only report one or two points: none of its way is lost
                    dy -= slop;
                    // whatever was pressed lets go
                    MotionEvent stop = MotionEvent.obtain(e);
                    stop.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(stop);
                    stop.recycle();
                } else if (Math.abs(dx) > slop || dy < -slop) {
                    off = true;
                }
                break;
            default:
                break;
        }
        if (speed != null) speed.addMovement(e);
        if (!dragging) return super.dispatchTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            move(Math.max(0, dy));
        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            move(Math.max(0, dy)); // where the finger left, not where it was last seen moving
            speed.computeCurrentVelocity(1000);
            float v = speed.getYVelocity();
            if (v > Ui.dp(getContext(), 700) || v > -Ui.dp(getContext(), 300) && sheet.getTranslationY() > sheet.getHeight() / 3f) {
                if (dialog instanceof Sheet.Held && ((Sheet.Held) dialog).asks()) {
                    settle(); // it stays while the question is open
                    dialog.cancel();
                } else {
                    close(v);
                }
            } else {
                settle();
            }
        } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            settle();
        }
        return true;
    }

    private float way() {
        return Math.max(1, getHeight() - sheet.getTop());
    }

    private void move(float y) {
        sheet.setTranslationY(y);
        Window w = dialog.getWindow();
        if (w != null) w.setDimAmount(DIM * Math.max(0, 1 - y / way()));
    }

    private void settle() {
        dragging = false;
        off = true;
        slide(0, 220, null);
    }

    private void close(float v) {
        dragging = false;
        closing = true;
        float left = way() - sheet.getTranslationY();
        slide(way(), (long) Math.max(90, Math.min(240, 1000 * left / Math.max(v, 1))), new Runnable() {
            @Override
            public void run() {
                // already out of sight, so the window has nothing left to play
                if (dialog.getWindow() != null) dialog.getWindow().setWindowAnimations(0);
                dialog.dismiss();
            }
        });
    }

    private void slide(float to, long ms, final Runnable then) {
        sheet.animate().translationY(to).setDuration(ms).setInterpolator(new DecelerateInterpolator())
                .setUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override
                    public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        move(sheet.getTranslationY());
                    }
                }).withEndAction(then).start();
    }

    /** Whether something under the finger is scrolled down, or turns by itself like a time wheel. */
    private static boolean taken(ViewGroup g, float x, float y) {
        if (g.canScrollVertically(-1) || g instanceof NumberPicker) return true;
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View v = g.getChildAt(i);
            float cx = x + g.getScrollX() - v.getLeft(), cy = y + g.getScrollY() - v.getTop();
            if (v.getVisibility() != View.VISIBLE || cx < 0 || cy < 0 || cx >= v.getWidth() || cy >= v.getHeight()) continue;
            if (v instanceof ViewGroup ? taken((ViewGroup) v, cx, cy) : v.canScrollVertically(-1)) return true;
        }
        return false;
    }
}
