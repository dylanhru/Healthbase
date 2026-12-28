package app.openring.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import app.openring.R;

/** The one bottom sheet of the app: to choose from a list, with a search field on top, or to hold a small form. */
final class Sheet {
    private Sheet() {}

    /** One line to choose. {@code group} is the heading it stands under, {@code art} a small picture; both may be null. */
    static final class Item {
        final String label, note, group;
        final int icon, color;
        final Runnable run;
        View art;
        boolean on;

        Item(int icon, int color, String label, String note, String group, Runnable run) {
            this.icon = icon;
            this.color = color;
            this.label = label;
            this.note = note;
            this.group = group;
            this.run = run;
        }

        private boolean fits(String[] words) {
            String all = (label + " " + (note == null ? "" : note) + " " + (group == null ? "" : group)).toLowerCase(Locale.getDefault());
            for (String w : words) if (!all.contains(w)) return false;
            return true;
        }
    }

    /** Actions or a list. With {@code search} the sheet is tall and the field stays above the list. */
    static void pick(Context c, String title, String sub, List<Item> items, boolean search) {
        list(c, title, sub, items, search, null);
    }

    /** Several can be ticked; {@code save} runs with the ticks in {@link Item#on}. */
    static void many(Context c, String title, String sub, List<Item> items, Runnable save) {
        list(c, title, sub, items, true, save);
    }

    /** A small form that is as tall as it needs to be. */
    static Dialog form(Context c, View content) {
        ScrollView sv = new ScrollView(c);
        int p = Ui.dp(c, 22);
        content.setPadding(p, Ui.dp(c, 8), p, p);
        sv.addView(content);
        return frame(c, sv, false);
    }

    /** Makes a field for writing or dictating 40 % of the screen's height; longer words scroll inside it. */
    static void big(android.widget.EditText in) {
        int high = Math.round(in.getResources().getDisplayMetrics().heightPixels * 0.4f);
        in.setMinHeight(high);
        in.setMaxHeight(high);
        in.setGravity(Gravity.TOP | Gravity.START);
        in.setVerticalScrollBarEnabled(true);
        in.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, android.view.MotionEvent e) {
                // the sheet around it scrolls and can be pulled down: not while this has more words to show
                if (v.canScrollVertically(1) || v.canScrollVertically(-1)) v.getParent().requestDisallowInterceptTouchEvent(true);
                return false;
            }
        });
    }

    /** The title with the button beside it, which the keyboard then never covers. */
    static LinearLayout head(Context c, String title, String sub, TextView button) {
        LinearLayout row = Ui.hbox(c), words = Ui.vbox(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        words.addView(Ui.h2(c, title));
        words.addView(Ui.text(c, sub, 13, Ui.TEXT_2, Ui.REGULAR));
        row.addView(words, Ui.weight(1));
        row.addView(Ui.gap(c, 0), new LinearLayout.LayoutParams(Ui.dp(c, 12), 1));
        row.addView(button);
        return row;
    }

    static Dialog frame(Context c, View body, boolean tall) {
        final Dialog s = new Dialog(c);
        s.requestWindowFeature(Window.FEATURE_NO_TITLE);
        android.graphics.drawable.GradientDrawable bg = Ui.rounded(Ui.blend(Ui.CARD, 0xFFFFFFFF, 0.07f), Ui.dp(c, 28));
        bg.setStroke(Ui.dp(c, 1), Ui.alpha(0xFFFFFFFF, 0.16f));
        LinearLayout content = Ui.vbox(c);
        content.addView(Drag.handle(c), Ui.sized(c, -1, Drag.HANDLE));
        content.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tall ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, tall ? 1 : 0));
        content.setBackground(bg);
        content.setClipToOutline(true);
        content.setClickable(true);
        Drag around = new Drag(c, s, content);
        int edge = Ui.dp(c, 12), wide = c.getResources().getDisplayMetrics().widthPixels, high = c.getResources().getDisplayMetrics().heightPixels;
        around.setPadding(edge, tall ? high / 9 : edge, edge, Ui.dp(c, 10));
        around.addView(content, new FrameLayout.LayoutParams(Math.min(wide - 2 * edge, Ui.dp(c, 480)), tall ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));
        around.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                s.dismiss();
            }
        });
        Snack.over(s);
        s.setContentView(around);
        Window w = s.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, tall ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setWindowAnimations(android.R.style.Animation_InputMethod); // slides up from the bottom, and down again
        // the list shrinks above the keyboard, which opens on a tap into the search field and not before
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        return s;
    }

    private static void list(final Context c, String title, String sub, final List<Item> items, boolean search, final Runnable save) {
        LinearLayout box = Ui.vbox(c);
        final Dialog s = frame(c, box, search);
        int p = Ui.dp(c, 22);
        LinearLayout head = Ui.hbox(c);
        head.setPadding(p, Ui.dp(c, 4), Ui.dp(c, 10), 0);
        LinearLayout words = Ui.vbox(c);
        words.addView(Ui.h2(c, title));
        if (sub != null) words.addView(Ui.text(c, sub, 13, Ui.TEXT_2, Ui.REGULAR));
        head.addView(words, Ui.weight(1));
        head.addView(icon(c, R.drawable.ic_close, Ui.TEXT_2, "Close", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                s.dismiss();
            }
        }), Ui.sized(c, 48, 48));
        box.addView(head, Ui.matchWrap());

        final LinearLayout rows = Ui.vbox(c);
        rows.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 16));
        final ScrollView sv = new ScrollView(c);
        if (search) {
            LinearLayout field = Ui.hbox(c);
            field.setBackground(Ui.input(c));
            ImageView glass = new ImageView(c);
            glass.setImageResource(R.drawable.ic_search);
            glass.setImageTintList(ColorStateList.valueOf(Ui.TEXT_2));
            LinearLayout.LayoutParams gp = Ui.sized(c, 22, 22);
            gp.setMargins(Ui.dp(c, 14), 0, 0, 0);
            field.addView(glass, gp);
            final EditText q = new EditText(c);
            q.setHint("Search");
            q.setSingleLine(true);
            q.setInputType(InputType.TYPE_CLASS_TEXT);
            q.setTextColor(Ui.TEXT);
            q.setHintTextColor(Ui.TEXT_3);
            q.setTextSize(16);
            q.setBackground(null);
            field.addView(q, Ui.weight(1));
            final View clear = icon(c, R.drawable.ic_close, Ui.TEXT_2, "Clear search", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    q.setText("");
                }
            });
            clear.setVisibility(View.INVISIBLE);
            field.addView(clear, Ui.sized(c, 48, 48));
            LinearLayout.LayoutParams fp = Ui.matchWrap();
            fp.setMargins(p, Ui.dp(c, 12), p, Ui.dp(c, 6));
            box.addView(field, fp);
            q.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence t, int a, int b, int n) {}

                @Override
                public void onTextChanged(CharSequence t, int a, int b, int n) {}

                @Override
                public void afterTextChanged(Editable t) {
                    clear.setVisibility(t.length() == 0 ? View.INVISIBLE : View.VISIBLE);
                    fill(c, s, rows, items, t.toString(), save != null);
                    sv.scrollTo(0, 0);
                }
            });
        }
        fill(c, s, rows, items, "", save != null);
        sv.addView(rows);
        box.addView(sv, search ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1) : Ui.matchWrap());
        if (save != null) {
            TextView b = Ui.button(c, "Save", Ui.OXY, true);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    s.dismiss();
                    save.run();
                }
            });
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.setMargins(p, Ui.dp(c, 8), p, Ui.dp(c, 18));
            box.addView(b, lp);
        }
        s.show();
    }

    private static void fill(final Context c, final Dialog s, LinearLayout rows, List<Item> items, final String typed, final boolean many) {
        rows.removeAllViews();
        String[] words = typed.trim().toLowerCase(Locale.getDefault()).split("\\s+");
        String under = null;
        for (final Item it : items) {
            if (!it.fits(words)) continue;
            if (it.group != null && !it.group.equals(under)) {
                under = it.group;
                TextView h = Ui.caption(c, under);
                h.setPadding(Ui.dp(c, 12), Ui.dp(c, 14), 0, Ui.dp(c, 4));
                rows.addView(h);
            }
            LinearLayout row = Ui.hbox(c);
            row.setMinimumHeight(Ui.dp(c, 56));
            row.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 6));
            row.setBackground(Ui.touch(c, 14));
            if (it.art != null) {
                if (it.art.getParent() != null) ((ViewGroup) it.art.getParent()).removeView(it.art);
                LinearLayout.LayoutParams lp = Ui.sized(c, 72, 48);
                lp.setMargins(0, 0, Ui.dp(c, 14), 0);
                row.addView(it.art, lp);
            } else if (it.icon != 0) {
                ImageView i = new ImageView(c);
                i.setImageResource(it.icon);
                i.setImageTintList(ColorStateList.valueOf(it.color));
                LinearLayout.LayoutParams lp = Ui.sized(c, 24, 24);
                lp.setMargins(0, 0, Ui.dp(c, 16), 0);
                row.addView(i, lp);
            }
            LinearLayout text = Ui.vbox(c);
            text.addView(Ui.text(c, it.label, 16, it.color == Ui.HEART ? Ui.HEART : Ui.TEXT, Ui.MEDIUM));
            if (it.note != null) text.addView(Ui.text(c, it.note, 13, Ui.TEXT_2, Ui.REGULAR));
            row.addView(text, Ui.weight(1));
            final TextView tick = Ui.text(c, it.on ? "\u2713" : "", 20, Ui.OXY, Ui.MEDIUM);
            row.addView(tick);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (many) {
                        it.on = !it.on;
                        tick.setText(it.on ? "\u2713" : "");
                        return;
                    }
                    s.dismiss();
                    it.run.run();
                }
            });
            rows.addView(row, Ui.matchWrap());
        }
        if (rows.getChildCount() == 0) {
            TextView none = Ui.body(c, "Nothing matches \"" + typed.trim() + "\".");
            none.setPadding(Ui.dp(c, 12), Ui.dp(c, 20), 0, 0);
            rows.addView(none);
        }
    }

    private static ImageView icon(Context c, int res, int color, String label, View.OnClickListener l) {
        ImageView i = new ImageView(c);
        int p = Ui.dp(c, 13);
        i.setPadding(p, p, p, p);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(color));
        i.setBackground(Ui.touch(c, 24));
        i.setContentDescription(label);
        i.setOnClickListener(l);
        return i;
    }
}
