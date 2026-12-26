package app.openring.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** The floating footer: a glass pill that blurs the page behind it. Phones before Android 12 cannot blur and get a darker pill. */
final class GlassBar extends LinearLayout {
    private final ScrollView behind;
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float line;
    private Object blur;

    GlassBar(Context c, ScrollView behind) {
        super(c);
        this.behind = behind;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        setClickable(true); // a tap between two items must not reach the page behind
        line = Math.max(1, Ui.dp(c, 1));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(line);
        setElevation(Ui.dp(c, 10));
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        behind.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int x, int y, int ox, int oy) {
                invalidate();
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        boolean glass = Build.VERSION.SDK_INT >= 31;
        // light falls on the top edge and shines through a little at the bottom
        tint.setShader(new LinearGradient(0, 0, 0, h, new int[] {Ui.alpha(Ui.blend(Ui.CARD, 0xFFFFFFFF, 0.16f), glass ? 0.62f : 0.97f), Ui.alpha(Ui.CARD, glass ? 0.58f : 0.97f)},
                null, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(0, 0, 0, h, new int[] {Ui.alpha(0xFFFFFFFF, 0.38f), Ui.alpha(0xFFFFFFFF, 0.07f), Ui.alpha(0xFFFFFFFF, 0.18f)},
                new float[] {0, 0.45f, 1}, Shader.TileMode.CLAMP));
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        View page = behind.getChildAt(0);
        if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated() && page != null) {
            if (blur == null) blur = new Blur(Ui.dp(getContext(), 14));
            int[] me = new int[2], it = new int[2];
            getLocationInWindow(me);
            page.getLocationInWindow(it);
            ((Blur) blur).draw(canvas, page, it[0] - me[0], it[1] - me[1], w, h);
        }
        canvas.drawRect(0, 0, w, h, tint);
        float half = line / 2, r = h / 2f;
        canvas.drawRoundRect(half, half, w - half, h - half, r, r, rim);
    }

    /** Apart, so that older phones never load what they do not have. */
    @android.annotation.TargetApi(31)
    private static final class Blur {
        private final android.graphics.RenderNode node = new android.graphics.RenderNode("glass");

        Blur(float radius) {
            android.graphics.ColorMatrix rich = new android.graphics.ColorMatrix();
            rich.setSaturation(1.7f);
            node.setRenderEffect(android.graphics.RenderEffect.createColorFilterEffect(new android.graphics.ColorMatrixColorFilter(rich),
                    android.graphics.RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)));
        }

        void draw(Canvas canvas, View page, int dx, int dy, int w, int h) {
            node.setPosition(0, 0, w, h);
            Canvas c = node.beginRecording();
            try {
                c.drawColor(Ui.BG);
                c.translate(dx, dy);
                page.draw(c);
            } finally {
                node.endRecording();
            }
            canvas.drawRenderNode(node);
        }
    }
}
