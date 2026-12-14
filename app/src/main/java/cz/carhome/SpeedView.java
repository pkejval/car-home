package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Map;

/** The dominant element: 270° gauge, big speed number and extra CAN readings underneath. */
final class SpeedView extends View {
    // Drawn in a fixed 840x440 design space and scaled to fit.
    private static final float DESIGN_W = 840f, DESIGN_H = 440f, CX = 420f, CY = 215f, R = 185f;
    private static final float START = 135f, SWEEP = 270f, MAX_KMH = 240f;

    private final Paint track = stroke(0xFF2A2D33, 24f);
    private final Paint glow = stroke(0x40FFC400, 44f);
    private final Paint progress = stroke(0xFFFFC400, 24f);
    private final Paint tick = stroke(0x66FFFFFF, 3f);
    private final Paint number = text(0xFFFFFFFF, 210f, Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC));
    private final Paint unit = text(0xFFFFC400, 38f, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    private final Paint extra = text(0xFFB8BCC4, 28f, Typeface.create("sans-serif", Typeface.NORMAL));
    private final RectF oval = new RectF(CX - R, CY - R, CX + R, CY + R);

    private float target, shown;
    private boolean known;

    SpeedView(Context context) {
        super(context);
        progress.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeCap(Paint.Cap.ROUND);
    }

    private static Paint stroke(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        p.setStrokeWidth(width);
        return p;
    }

    private static Paint text(int color, float size, Typeface face) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(face);
        p.setTextAlign(Paint.Align.CENTER);
        return p;
    }

    /** @param kmh speed, or NaN when unknown. */
    void setSpeed(float kmh) {
        known = !Float.isNaN(kmh);
        target = known ? kmh : 0f;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / DESIGN_W, getHeight() / DESIGN_H);
        c.translate((getWidth() - DESIGN_W * s) / 2f, (getHeight() - DESIGN_H * s) / 2f);
        c.scale(s, s);

        // Ease towards the target so the needle glides between 1 Hz GPS updates.
        if (Math.abs(target - shown) > 0.3f) {
            shown += (target - shown) * 0.2f;
            postInvalidateOnAnimation();
        } else {
            shown = target;
        }

        c.drawArc(oval, START, SWEEP, false, track);
        float sweep = SWEEP * Math.min(shown, MAX_KMH) / MAX_KMH;
        if (sweep > 0.5f) {
            c.drawArc(oval, START, sweep, false, glow);
            c.drawArc(oval, START, sweep, false, progress);
        }
        for (int i = 0; i <= 12; i++) {
            double a = Math.toRadians(START + SWEEP * i / 12f);
            float inner = R - (i % 2 == 0 ? 52f : 44f), outer = R - 36f;
            c.drawLine(CX + (float) Math.cos(a) * inner, CY + (float) Math.sin(a) * inner,
                    CX + (float) Math.cos(a) * outer, CY + (float) Math.sin(a) * outer, tick);
        }

        c.drawText(known ? Integer.toString(Math.round(shown)) : "--", CX, CY + 70f, number);
        c.drawText(known ? "km/h" : "bez GPS", CX, CY + 122f, unit);

        StringBuilder line = new StringBuilder();
        synchronized (CarData.extras) {
            for (Map.Entry<String, String> e : CarData.extras.entrySet()) {
                if (line.length() > 0) line.append("   ·   ");
                line.append(e.getKey()).append(' ').append(e.getValue());
            }
        }
        if (line.length() > 0) c.drawText(line.toString(), CX, CY + 195f, extra);
    }
}
