package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Vector-drawn glyph (media controls, apps grid); avoids emoji fonts and image assets. */
final class IconButton extends View {
    enum Kind { PREVIOUS, PLAY, PAUSE, NEXT, GRID, BACK, UP, DOWN, CHECK, MENU, RADIO }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final android.graphics.RectF ring = new android.graphics.RectF();
    private Kind kind;
    private float progress = -1f;

    IconButton(Context context, Kind kind, int color) {
        super(context);
        this.kind = kind;
        paint.setColor(color);
    }

    void setKind(Kind kind) {
        if (this.kind != kind) {
            this.kind = kind;
            invalidate();
        }
    }

    /** Track position as a ring around the button, 0 to 1; negative hides it. */
    void setProgress(float value) {
        if (Math.abs(value - progress) > 0.002f) {
            progress = value;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (progress >= 0f) {
            float w = Math.min(getWidth(), getHeight()) * 0.05f;
            ring.set(w / 2f, w / 2f, getWidth() - w / 2f, getHeight() - w / 2f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(w);
            paint.setStrokeCap(Paint.Cap.ROUND);
            int color = paint.getColor();
            paint.setColor(0xFF3A3C44);
            c.drawArc(ring, 0, 360, false, paint);
            paint.setColor(Ui.YELLOW);
            c.drawArc(ring, -90, 360 * progress, false, paint);
            paint.setColor(color);
            paint.setStyle(Paint.Style.FILL);
        }
        float s = Math.min(getWidth(), getHeight()) / 100f;
        c.translate((getWidth() - 100 * s) / 2f, (getHeight() - 100 * s) / 2f);
        c.scale(s, s);
        switch (kind) {
            case PLAY:
                triangle(c, 36, 22, 36, 78, 80, 50);
                break;
            case PAUSE:
                c.drawRect(31, 24, 45, 76, paint);
                c.drawRect(55, 24, 69, 76, paint);
                break;
            case PREVIOUS:
                c.drawRect(22, 24, 32, 76, paint);
                triangle(c, 80, 24, 80, 76, 36, 50);
                break;
            case NEXT:
                c.drawRect(68, 24, 78, 76, paint);
                triangle(c, 20, 24, 20, 76, 64, 50);
                break;
            case BACK:
                triangle(c, 68, 20, 68, 80, 24, 50);
                break;
            case UP:
                triangle(c, 20, 68, 80, 68, 50, 24);
                break;
            case DOWN:
                triangle(c, 20, 32, 80, 32, 50, 76);
                break;
            case CHECK:
                path.rewind();
                path.moveTo(22, 52);
                path.lineTo(42, 72);
                path.lineTo(80, 28);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(13);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                break;
            case MENU:
                for (int bar = 0; bar < 3; bar++) c.drawRoundRect(22, 26 + bar * 20, 78, 36 + bar * 20, 5, 5, paint);
                break;
            case RADIO:
                c.scale(0.74f, 0.74f, 50, 50);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8);
                paint.setStrokeCap(Paint.Cap.ROUND);
                c.drawRoundRect(14, 40, 86, 84, 10, 10, paint);
                c.drawLine(26, 38, 74, 14, paint);
                c.drawCircle(36, 62, 10, paint);
                c.drawLine(60, 55, 73, 55, paint);
                c.drawLine(60, 69, 73, 69, paint);
                paint.setStyle(Paint.Style.FILL);
                break;
            case GRID:
                for (int row = 0; row < 3; row++) {
                    for (int col = 0; col < 3; col++) c.drawCircle(26 + col * 24, 26 + row * 24, 8, paint);
                }
                break;
        }
    }

    private void triangle(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3) {
        path.rewind();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        c.drawPath(path, paint);
    }
}
