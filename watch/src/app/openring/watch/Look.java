package app.openring.watch;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;

/** The parts the pages are made of, for a small round screen: one centred column, big targets, the crown scrolls. */
final class Look {
    private Look() {}

    static final int MINT = 0xFF3EF0C4, CARD = 0xFF1C1C20, TEXT = 0xFFF5F5F7, SOFT = 0xFFAEAEB4, GOOD = 0xFF30D158, WARN = 0xFFFF6961, FOOD = 0xFFFF8F6B, COFFEE = 0xFFFFB340, HEART = 0xFFFF375F,
            BLUE = 0xFF64D2FF, VIOLET = 0xFF7D7AFF, TRAIN = 0xFFFF9F0A, INK = 0xFF08120F;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** A page that scrolls with the finger and the crown. */
    static LinearLayout page(Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int high = a.getResources().getDisplayMetrics().heightPixels, wide = a.getResources().getDisplayMetrics().widthPixels;
        box.setPadding(Math.round(wide * .075f), Math.round(high * .13f), Math.round(wide * .075f), Math.round(high * .26f));
        ScrollView s = new ScrollView(a) {
            @Override
            public boolean onGenericMotionEvent(MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_SCROLL && e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
                    scrollBy(0, Math.round(-e.getAxisValue(MotionEvent.AXIS_SCROLL) * ViewConfiguration.get(getContext()).getScaledVerticalScrollFactor()));
                    return true;
                }
                return super.onGenericMotionEvent(e);
            }
        };
        s.setBackgroundColor(0xFF000000);
        s.setFocusable(true);
        s.setFocusableInTouchMode(true);
        s.addView(box);
        a.setContentView(s);
        s.requestFocus();
        return box;
    }

    /** The microphone at the foot of every page, over what scrolls there. With {@code below} it waits until the page has moved that far. */
    static void mic(Activity a, LinearLayout page, int below, Runnable then) {
        ImageView b = new ImageView(a);
        int size = dp(a, 42), in = dp(a, 10);
        b.setPadding(in, in, in, in);
        b.setImageResource(R.drawable.ic_mic);
        b.setColorFilter(INK);
        b.setBackground(shape(a, MINT, 21));
        b.setElevation(dp(a, 6));
        b.setContentDescription("Speak");
        click(b, then);
        android.widget.FrameLayout.LayoutParams p = new android.widget.FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.bottomMargin = dp(a, 3);
        a.addContentView(b, p);
        if (below <= 0) return;
        b.setVisibility(View.GONE);
        ((ScrollView) page.getParent()).setOnScrollChangeListener((v, x, y, ox, oy) -> b.setVisibility(y > below ? View.VISIBLE : View.GONE));
    }

    static TextView text(LinearLayout to, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(to.getContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(bold ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(to.getContext(), 4);
        to.addView(t, p);
        return t;
    }

    static TextView title(LinearLayout to, String s) {
        return text(to, s, 16, TEXT, true);
    }

    static RippleDrawable shape(Context c, int color, float round) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, round));
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null);
    }

    /** A wide button with an icon, a label and a smaller line. {@code icon} 0 for none. */
    static LinearLayout row(LinearLayout to, int icon, int color, String label, String sub, Runnable then) {
        Context c = to.getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 52));
        r.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        r.setBackground(shape(c, CARD, 26));
        if (icon != 0) {
            ImageView i = new ImageView(c);
            i.setImageResource(icon);
            i.setColorFilter(color);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22));
            p.rightMargin = dp(c, 10);
            r.addView(i, p);
        }
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        text(words, label, 15, icon == 0 ? color : TEXT, true).setGravity(Gravity.START);
        if (sub != null && !sub.isEmpty()) text(words, sub, 12, SOFT, false).setGravity(Gravity.START);
        for (int i = 0; i < words.getChildCount(); i++) ((LinearLayout.LayoutParams) words.getChildAt(i).getLayoutParams()).topMargin = 0;
        r.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (then != null) click(r, then);
        else r.setBackground(shape(c, CARD, 20));
        add(to, r);
        return r;
    }

    static TextView button(LinearLayout to, String label, int color, boolean filled, Runnable then) {
        Context c = to.getContext();
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(15);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 48));
        t.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        t.setTextColor(filled ? INK : color);
        t.setBackground(shape(c, filled ? color : CARD, 24));
        click(t, then);
        add(to, t);
        return t;
    }

    static void click(View v, Runnable then) {
        v.setOnClickListener(x -> {
            Notes.feel(x.getContext(), false);
            then.run();
        });
    }

    private static void add(LinearLayout to, View v) {
        LinearLayout.LayoutParams p;
        if (to.getOrientation() == LinearLayout.HORIZONTAL) {
            p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (to.getChildCount() > 0) p.leftMargin = dp(to.getContext(), 6);
        } else {
            p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(to.getContext(), 6);
        }
        to.addView(v, p);
    }

    /** Buttons beside each other. */
    static LinearLayout pair(LinearLayout to) {
        LinearLayout r = new LinearLayout(to.getContext());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(to.getContext(), 6);
        to.addView(r, p);
        return r;
    }

    static ImageView round(LinearLayout to, int icon, int color, int back, int size, String says, Runnable then) {
        Context c = to.getContext();
        ImageView i = new ImageView(c);
        i.setImageResource(icon);
        i.setColorFilter(color);
        i.setBackground(shape(c, back, size / 2f));
        int p = dp(c, size * .24f);
        i.setPadding(p, p, p, p);
        i.setContentDescription(says);
        click(i, then);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(c, size), dp(c, size));
        l.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 2));
        to.addView(i, l);
        return i;
    }

    /** A number that the crown and two buttons change. */
    static final class Dial extends LinearLayout {
        double value;
        final double step, low, high;
        final String unit;
        private final TextView shown;
        private float turned;

        Dial(LinearLayout to, double start, double step, double low, double high, String unit) {
            super(to.getContext());
            this.step = step;
            this.low = low;
            this.high = high;
            this.unit = unit;
            Context c = getContext();
            setGravity(Gravity.CENTER);
            setFocusable(true);
            setFocusableInTouchMode(true);
            knob("\u2212", -1);
            shown = new TextView(c);
            shown.setTextColor(TEXT);
            shown.setGravity(Gravity.CENTER);
            shown.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            addView(shown, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            knob("+", 1);
            setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
            setOnClickListener(v -> requestFocus());
            set(start);
            setOnFocusChangeListener((v, on) -> mark(on));
            mark(false);
            LayoutParams p = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(c, 6);
            to.addView(this, p);
        }

        private void mark(boolean on) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(CARD);
            g.setCornerRadius(dp(getContext(), 26));
            g.setStroke(dp(getContext(), 1.5f), on ? MINT : CARD);
            setBackground(g);
        }

        private void knob(String s, int by) {
            TextView t = new TextView(getContext());
            t.setText(s);
            t.setTextSize(22);
            t.setTextColor(MINT);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(by < 0 ? "Less" : "More");
            t.setBackground(shape(getContext(), 0xFF2A2A2E, 22));
            click(t, () -> {
                requestFocus();
                set(value + by * step);
            });
            addView(t, new LayoutParams(dp(getContext(), 44), dp(getContext(), 44)));
        }

        void set(double v) {
            value = Math.max(low, Math.min(high, Math.round(v / step) * step));
            String n = step >= 1 && value == Math.rint(value) ? String.valueOf((long) value) : String.format(java.util.Locale.US, step < .5 ? "%.1f" : value == Math.rint(value) ? "%.0f" : "%.1f", value);
            shown.setText(n + (unit.isEmpty() ? "" : " " + unit));
            shown.setTextSize(unit.length() + n.length() > 6 ? 15 : 20);
        }

        @Override
        public boolean onGenericMotionEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return super.onGenericMotionEvent(e);
            turned -= e.getAxisValue(MotionEvent.AXIS_SCROLL) * 3;
            int by = (int) turned;
            if (by != 0) {
                turned -= by;
                set(value + by * step);
                Notes.feel(getContext(), false);
            }
            return true;
        }
    }

    /** Seven days as small bars. */
    static final class Bars extends View {
        private final JSONArray days;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Bars(LinearLayout to, JSONArray days, int color) {
            super(to.getContext());
            this.days = days;
            p.setColor(color);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(getContext(), 54), dp(getContext(), 26));
            l.leftMargin = dp(getContext(), 8);
            to.addView(this, l);
        }

        @Override
        protected void onDraw(Canvas c) {
            double top = 0;
            int n = days.length();
            for (int i = 0; i < n; i++) top = Math.max(top, days.optDouble(i, 0));
            float w = getWidth() / (float) Math.max(1, n), gap = w * .3f, r = (w - gap) / 2;
            for (int i = 0; i < n; i++) {
                double v = days.isNull(i) ? 0 : days.optDouble(i, 0);
                float h = top <= 0 || v <= 0 ? 0 : (float) (v / top * getHeight());
                p.setAlpha(i == n - 1 ? 255 : 110);
                c.drawRoundRect(i * w, getHeight() - Math.max(h, 2), i * w + w - gap, getHeight(), r, r, p);
            }
        }
    }
}
