package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Map;

/**
 * The dominant element: a huge flat speed number with a slim segmented bar below that lights
 * up from yellow through orange to red as the speed rises.
 */
final class SpeedView extends View {
    // Drawn in a fixed 840x460 design space and scaled to fit.
    private static final float DESIGN_W = 840f, DESIGN_H = 500f, CX = 420f;
    private static final float BAR_LEFT = 90f, BAR_RIGHT = 750f, BAR_TOP = 414f, BAR_HEIGHT = 20f;
    private static final int PILLS = 60;
    private static final float MAX_KMH = 240f;
    private static final int YELLOW = StageView.YELLOW, ORANGE = 0xFFFF7A00, RED = 0xFFFF3B2F, OFF = 0xFF212228;

    private final Paint number = text(0xFFFFFFFF, 330f, Typeface.create("sans-serif-black", Typeface.NORMAL));
    private final Paint unit = text(YELLOW, 34f, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    private final Paint extra = text(0xFFB8BCC4, 26f, Typeface.create("sans-serif", Typeface.NORMAL));
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float target, shown;
    private boolean known;

    SpeedView(Context context) {
        super(context);
        number.setLetterSpacing(-0.04f);
        unit.setLetterSpacing(0.3f);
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

        // Ease towards the target so the bar glides between 1 Hz GPS updates.
        if (Math.abs(target - shown) > 0.3f) {
            shown += (target - shown) * 0.2f;
            postInvalidateOnAnimation();
        } else {
            shown = target;
        }

        number.setColor(known ? 0xFFFFFFFF : 0xFF34353B);
        c.drawText(known ? Integer.toString(Math.round(shown)) : "--", CX, 318f, number);
        unit.setColor(known ? YELLOW : 0xFF6E7480);
        c.drawText(known ? "KM/H" : "BEZ GPS", CX, 370f, unit);

        float lit = Math.min(shown, MAX_KMH) / MAX_KMH * PILLS;
        float pitch = (BAR_RIGHT - BAR_LEFT) / PILLS, width = pitch * 0.68f;
        for (int i = 0; i < PILLS; i++) {
            float fill = Math.max(0f, Math.min(1f, lit - i));       // the last pill fades in
            float x = BAR_LEFT + i * pitch;
            rect.set(x, BAR_TOP, x + width, BAR_TOP + BAR_HEIGHT);
            pill.setColor(fill > 0f ? withAlpha(heat(i / (float) (PILLS - 1)), fill) : OFF);
            c.drawRoundRect(rect, width / 2f, width / 2f, pill);
        }

        StringBuilder line = new StringBuilder();
        synchronized (CarData.extras) {
            for (Map.Entry<String, String> e : CarData.extras.entrySet()) {
                if (line.length() > 0) line.append("   ·   ");
                line.append(e.getKey()).append(' ').append(e.getValue());
            }
        }
        if (line.length() > 0) c.drawText(line.toString(), CX, 486f, extra);
    }

    /** Yellow up to about 150 km/h, then orange and red. */
    private static int heat(float t) {
        return t < 0.6f ? mix(YELLOW, ORANGE, t / 0.6f) : mix(ORANGE, RED, (t - 0.6f) / 0.4f);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16 & 255) * (1 - t)) + ((b >> 16 & 255) * t));
        int g = Math.round(((a >> 8 & 255) * (1 - t)) + ((b >> 8 & 255) * t));
        int bl = Math.round(((a & 255) * (1 - t)) + ((b & 255) * t));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    private static int withAlpha(int color, float alpha) {
        return mix(OFF, color, alpha);
    }
}
