package app.openring.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import app.openring.data.Photos;
import java.util.List;

/** Pictures in a large bottom sheet: swipe for the next one, pull down to put it away, pinch or double tap to zoom. */
final class Gallery {
    private Gallery() {}

    /** One picture with its words; {@code figure} is drawn when there is no photo ({@code n} is 0). */
    static final class Shot {
        final String id, name, text, figure;
        final int n;
        final Runnable video;

        Shot(String id, int n, String name, String text, String figure, Runnable video) {
            this.id = id;
            this.n = n;
            this.name = name;
            this.text = text;
            this.figure = figure;
            this.video = video;
        }
    }

    static void open(final Context c, final List<Shot> shots, String id, int n) {
        if (shots.isEmpty()) return;
        int first = 0;
        for (int i = shots.size() - 1; i >= 0; i--) if (shots.get(i).id.equals(id)) first = i;
        for (int i = 0; i < shots.size(); i++) if (shots.get(i).id.equals(id) && shots.get(i).n == n) first = i;
        LinearLayout root = Ui.vbox(c);
        final Dialog dlg = Sheet.frame(c, root, true);
        int p = Ui.dp(c, 16);
        LinearLayout top = Ui.hbox(c);
        top.setPadding(p, 0, p, p);
        final TextView count = Ui.text(c, "", 14, Ui.TEXT_2, Ui.REGULAR);
        top.addView(count, Ui.weight(1));
        TextView close = Ui.smallButton(c, "Close  \u2715", Ui.TEXT);
        close.setContentDescription("Close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        top.addView(close);
        root.addView(top, Ui.matchWrap());
        final TextView name = Ui.text(c, "", 18, Ui.TEXT, Ui.MEDIUM), text = Ui.text(c, "", 14, Ui.TEXT_2, Ui.REGULAR);
        final TextView video = Ui.smallButton(c, "\u25b6 Open video", Ui.OXY);
        final int[] at = {first};
        final Zoom[] pic = new Zoom[1];
        final Runnable show = new Runnable() {
            @Override
            public void run() {
                final Shot s = shots.get(at[0]);
                pic[0].set(s.n > 0 ? Photos.get(c, s.id, s.n, true) : null, s.figure);
                pic[0].setContentDescription(s.name);
                count.setText(shots.size() > 1 ? (at[0] + 1) + " of " + shots.size() : "");
                name.setText(s.name);
                text.setText(s.text);
                video.setVisibility(s.video == null ? View.GONE : View.VISIBLE);
                if (s.video != null) video.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        s.video.run();
                    }
                });
            }
        };
        pic[0] = new Zoom(c, new Turn() {
            @Override
            public void by(int d) {
                at[0] = (at[0] + d + shots.size()) % shots.size();
                show.run();
            }
        });
        FrameLayout stage = new FrameLayout(c);
        stage.addView(pic[0], new FrameLayout.LayoutParams(-1, -1));
        if (shots.size() > 1) {
            stage.addView(arrow(c, pic[0], -1), new FrameLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), Gravity.START | Gravity.CENTER_VERTICAL));
            stage.addView(arrow(c, pic[0], 1), new FrameLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48), Gravity.END | Gravity.CENTER_VERTICAL));
        }
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout words = Ui.vbox(c);
        words.setPadding(p, p, p, p);
        words.addView(name);
        words.addView(Ui.gap(c, 4));
        words.addView(text);
        words.addView(Ui.gap(c, 12));
        words.addView(video, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        words.addView(Ui.gap(c, 8));
        words.addView(Ui.text(c, "Pinch or double tap to look closer" + (shots.size() > 1 ? ", swipe for the next one" : "") + ". Pull down to close", 12, Ui.TEXT_3, Ui.REGULAR));
        root.addView(words, Ui.matchWrap());
        show.run();
        dlg.show();
    }

    private static View arrow(Context c, final Zoom pic, final int d) {
        TextView t = Ui.text(c, d < 0 ? "\u2039" : "\u203a", 30, Ui.TEXT, Ui.REGULAR);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.touch(c, 24));
        t.setContentDescription(d < 0 ? "Previous photo" : "Next photo");
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pic.turn.by(d);
            }
        });
        return t;
    }

    private interface Turn {
        void by(int d);
    }

    /** One picture that fills the view and can be enlarged up to five times. */
    private static final class Zoom extends View {
        final Turn turn;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final ScaleGestureDetector pinch;
        private final GestureDetector tap;
        private Bitmap photo;
        private Figure figure;
        private float zoom = 1, x, y;

        Zoom(Context c, Turn turn) {
            super(c);
            this.turn = turn;
            pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    to(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                    return true;
                }
            });
            tap = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDown(MotionEvent e) {
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    to(zoom > 1 ? 1 : 2.5f, e.getX(), e.getY());
                    return true;
                }

                @Override
                public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (zoom == 1) return false;
                    x -= dx;
                    y -= dy;
                    place();
                    return true;
                }

                @Override
                public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (zoom > 1 || pinch.isInProgress() || Math.abs(vx) < Math.abs(vy)) return false;
                    Zoom.this.turn.by(vx < 0 ? 1 : -1);
                    return true;
                }
            });
        }

        /** An enlarged picture is moved by the finger, so the sheet must stay where it is. */
        @Override
        public boolean canScrollVertically(int direction) {
            return zoom > 1;
        }

        void set(Bitmap b, String drawing) {
            photo = b;
            figure = b == null && drawing != null ? new Figure(getContext(), drawing, TrainPage.COLOR) : null;
            zoom = 1;
            place();
        }

        private void to(float z, float cx, float cy) {
            z = Math.max(1, Math.min(5, z));
            float px = cx - getWidth() / 2f, py = cy - getHeight() / 2f;
            x = px - (px - x) * z / zoom;
            y = py - (py - y) * z / zoom;
            zoom = z;
            place();
        }

        /** Keeps the picture over the view. */
        private void place() {
            float mx = getWidth() * (zoom - 1) / 2, my = getHeight() * (zoom - 1) / 2;
            x = Math.max(-mx, Math.min(mx, x));
            y = Math.max(-my, Math.min(my, y));
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e);
            tap.onTouchEvent(e);
            return true;
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            cv.translate(w / 2 + x, h / 2 + y);
            cv.scale(zoom, zoom);
            if (photo != null) {
                float s = Math.min(w / photo.getWidth(), h / photo.getHeight());
                m.setScale(s, s);
                m.preTranslate(-photo.getWidth() / 2f, -photo.getHeight() / 2f);
                cv.drawBitmap(photo, m, paint);
            } else if (figure != null) {
                cv.translate(-w / 2, -h / 2);
                figure.layout(0, 0, (int) w, (int) h);
                figure.draw(cv);
            }
        }
    }
}
