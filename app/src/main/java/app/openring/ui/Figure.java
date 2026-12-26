package app.openring.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * A drawn exercise position on a 120 x 80 board: equipment grey, the start position faint, the hard
 * position bright. Parts are separated by ";": e equipment, g start, p position (x y pairs), h and j heads.
 */
final class Figure extends View {
    private final String[] parts;
    private final int color;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Figure(Context c, String figure, int color) {
        super(c);
        parts = figure.split(";");
        this.color = color;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    protected void onDraw(Canvas cv) {
        float s = Math.min(getWidth() / 120f, getHeight() / 80f);
        float dx = (getWidth() - 120 * s) / 2, dy = (getHeight() - 80 * s) / 2;
        for (String part : parts) {
            String[] n = part.trim().split(" ");
            char kind = n[0].charAt(0);
            boolean faint = kind == 'g' || kind == 'j';
            p.setColor(kind == 'e' ? 0xFF6E6E73 : faint ? Ui.alpha(color, 0.28f) : color);
            if (kind == 'h' || kind == 'j') {
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(dx + Float.parseFloat(n[1]) * s, dy + Float.parseFloat(n[2]) * s, 6 * s, p);
                continue;
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((kind == 'e' ? 2f : faint ? 3.5f : 4.5f) * s);
            Path path = new Path();
            for (int i = 1; i + 1 < n.length; i += 2) {
                float x = dx + Float.parseFloat(n[i]) * s, y = dy + Float.parseFloat(n[i + 1]) * s;
                if (i == 1) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            cv.drawPath(path, p);
        }
    }
}
