package app.openring.ui;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;
import android.widget.TextView;

/** A page drawn again stays where it was read: the card at the top of the screen keeps its height, also when something above it grew. */
final class Place {
    private final String[] cards;
    private final int[] tops;
    private final int y;

    /** Where the page in {@code s} stands now, before it is replaced. */
    Place(ScrollView s, int y) {
        this.y = y;
        ViewGroup page = s.getChildCount() > 0 && s.getChildAt(0) instanceof ViewGroup ? (ViewGroup) s.getChildAt(0) : null;
        int n = page == null || y != s.getScrollY() ? 0 : page.getChildCount();
        cards = new String[n];
        tops = new int[n];
        for (int i = 0; i < n; i++) {
            View v = page.getChildAt(i);
            tops[i] = v.getTop();
            if (v.getBottom() > y && v.getTop() < y + s.getHeight()) cards[i] = name(v);
        }
    }

    /** Scrolls there before the new page is first seen. {@code done} hears whether the page was long enough. */
    void keep(final ScrollView s, final ViewGroup page, final Runnable done) {
        s.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver o = s.getViewTreeObserver();
                if (o.isAlive()) o.removeOnPreDrawListener(this);
                if (page.getParent() != s) return true;
                s.scrollTo(0, target(page));
                done.run();
                return true;
            }
        });
    }

    private int target(ViewGroup page) {
        if (y <= 0) return 0;
        for (int i = 0; i < cards.length; i++) {
            if (cards[i] == null || cards[i].isEmpty()) continue;
            for (int k = 0; k < page.getChildCount(); k++) {
                if (cards[i].equals(name(page.getChildAt(k)))) return Math.max(0, y + page.getChildAt(k).getTop() - tops[i]);
            }
        }
        return y;
    }

    /** The first words of a card, its heading. */
    private static String name(View v) {
        if (v instanceof TextView) return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                String s = name(((ViewGroup) v).getChildAt(i));
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }

    /** All that can be read on a page, to see whether a new drawing would change anything. */
    static String words(View v) {
        StringBuilder b = new StringBuilder();
        words(v, b);
        return b.toString();
    }

    private static void words(View v, StringBuilder b) {
        b.append(v.getClass().getSimpleName()).append(v.getVisibility());
        if (v.getContentDescription() != null) b.append(v.getContentDescription());
        if (v instanceof TextView) b.append(((TextView) v).getText());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) words(((ViewGroup) v).getChildAt(i), b);
        b.append('\n');
    }
}
