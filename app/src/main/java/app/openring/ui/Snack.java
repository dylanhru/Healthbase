package app.openring.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;

import app.openring.R;

/**
 * The snackbar: a dark card above the footer for what was just saved, went wrong or came in, with what can be
 * done about it. One at a time, and a new one takes the place of the old. Healthbase on the Mac has the same.
 */
final class Snack {
    private Snack() {}

    static final int OK = 0, ERROR = 1, WARN = 2, INFO = 3;
    private static final int[] COLORS = {0xFF4FC163, 0xFFF27878, 0xFFEDB021, 0xFF4DA3F0};
    private static final int[] ICONS = {R.drawable.sn_ok, R.drawable.sn_error, R.drawable.sn_warn, R.drawable.sn_info};

    static final class Act {
        final String label;
        final Runnable run;

        Act(String label, Runnable run) {
            this.label = label;
            this.run = run;
        }
    }

    /** The sheet opened last. It lies over the page, so a snackbar would be hidden behind it. */
    private static WeakReference<Dialog> sheet = new WeakReference<Dialog>(null);
    private static WeakReference<View> card = new WeakReference<View>(null);
    private static Runnable next;

    static void over(Dialog d) {
        sheet = new WeakReference<Dialog>(d);
    }

    /** Saved: with Undo, and View when another page shows it. {@code undo} may be null, {@code page} -1. */
    static void saved(Context c, final Pages.Nav nav, String text, Runnable undo, final int page) {
        Act view = page < 0 || (c instanceof MainActivity && ((MainActivity) c).tab == page) ? null : new Act("View", new Runnable() {
            @Override
            public void run() {
                nav.go(page);
            }
        });
        show(c, OK, text, undo == null ? null : new Act("Undo", undo), view);
    }

    /** Waits while a card with an Undo is showing. */
    static void later(final Context c, final int style, final String text, final Act act) {
        View v = card.get();
        if (v == null || !v.isAttachedToWindow()) {
            show(c, style, text, act);
            return;
        }
        next = new Runnable() {
            @Override
            public void run() {
                show(c, style, text, act);
            }
        };
    }

    static void show(final Context c, int style, String text, Act... acts) {
        Activity a = c instanceof Activity ? (Activity) c : null;
        Dialog open = sheet.get();
        if (a == null || a.isFinishing() || a.isDestroyed() || (open != null && open.isShowing())) {
            Toast.makeText(c.getApplicationContext(), text, Toast.LENGTH_LONG).show();
            return;
        }
        View old = card.get();
        if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);

        final FrameLayout box = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(0xFF262626, Ui.dp(c, 9));
        bg.setStroke(Ui.dp(c, 1), Ui.alpha(0xFFFFFFFF, 0.16f));
        box.setBackground(bg);
        box.setClipToOutline(true);
        box.setElevation(Ui.dp(c, 8));
        box.setClickable(true); // a touch beside the buttons does not reach the page
        LinearLayout row = Ui.hbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, 15), 0, 0, 0);
        row.setMinimumHeight(Ui.dp(c, 48));
        ImageView icon = new ImageView(c);
        icon.setImageResource(ICONS[style]);
        icon.setImageTintList(ColorStateList.valueOf(COLORS[style]));
        row.addView(icon, Ui.sized(c, 20, 20));
        TextView words = Ui.text(c, text, 15, 0xFFFFFFFF, Ui.REGULAR);
        words.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10));
        words.setAccessibilityLiveRegion(style == ERROR ? View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE : View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(words, Ui.weight(1));
        boolean can = false;
        for (final Act act : acts) {
            if (act == null) continue;
            can = true;
            TextView b = Ui.text(c, act.label, 15, 0xFF7DB8F5, Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(c, 9), 0, Ui.dp(c, 9), 0);
            b.setSingleLine(true);
            b.setBackground(Ui.touch(c, 6));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    next = null;
                    close(box);
                    act.run.run();
                }
            });
            row.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(c, 48)));
        }
        ImageView x = new ImageView(c);
        x.setImageResource(R.drawable.ic_close);
        x.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        x.setPadding(Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14));
        x.setContentDescription("Dismiss");
        x.setBackground(Ui.touch(c, 6));
        x.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                close(box);
            }
        });
        row.addView(x, Ui.sized(c, 44, 48));
        box.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // stays longer when there is something to press, and much longer when something went wrong
        int life = style == ERROR ? 20000 : can ? 8000 : 5000;
        AccessibilityManager am = (AccessibilityManager) c.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (Build.VERSION.SDK_INT >= 29 && am != null) {
            life = am.getRecommendedTimeoutMillis(life, AccessibilityManager.FLAG_CONTENT_TEXT | (can ? AccessibilityManager.FLAG_CONTENT_CONTROLS : 0));
        }
        View left = new View(c);
        left.setBackgroundColor(Ui.alpha(COLORS[style], 0.7f));
        left.setPivotX(0);
        left.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(left, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 2), Gravity.BOTTOM));
        left.animate().scaleX(0).setDuration(life).setInterpolator(new LinearInterpolator()).start();

        int wide = Math.min(c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 20), Ui.dp(c, 460));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(wide, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(c, a instanceof MainActivity ? 148 : 16); // above the round button
        ((ViewGroup) a.findViewById(android.R.id.content)).addView(box, lp);
        card = new WeakReference<View>(box);
        box.setAlpha(0);
        box.animate().alpha(1).setDuration(200).start();
        box.postDelayed(new Runnable() {
            @Override
            public void run() {
                close(box);
            }
        }, life);
    }

    private static void close(final View box) {
        if (card.get() != box) return;
        card = new WeakReference<View>(null);
        box.animate().alpha(0).setDuration(200).withEndAction(new Runnable() {
            @Override
            public void run() {
                if (box.getParent() instanceof ViewGroup) ((ViewGroup) box.getParent()).removeView(box);
            }
        }).start();
        Runnable n = next;
        next = null;
        if (n != null) n.run();
    }
}
