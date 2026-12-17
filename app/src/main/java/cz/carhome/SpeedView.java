package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Map;

/**
 * The dominant element: a big speed number inside a 240 degree segmented arc. The arc runs from
 * 0 to 200 km/h with 100 km/h straight up, lights up yellow, then orange above 90 and red above
 * 130, and marks 50, 90 and 130 (town, road, motorway) with notches that appear once passed.
 */
final class SpeedView extends View {
    // Drawn in a fixed 840x460 design space and scaled to fit.
    private static final float DESIGN_W = 540f, DESIGN_H = 510f, CX = 270f, CY = 252f;
    private static final float RADIUS = 222f, STROKE = 18f;
    private static final float MAX_KMH = 200f, DEG_PER_KMH = 1.2f, SEGMENT_KMH = 2f;
    private static final int[] MARKS = {50, 90, 130};
    private static final int YELLOW = StageView.YELLOW, ORANGE = 0xFFFF6A00, RED = 0xFFFF1F1F, HOT = 0xFFFF0A5A, OFF = 0xFF212228;
    private static final int DIM = 0xFF6E7480;

    private final Paint number = text(0xFFFFFFFF, 214f, Typeface.create("sans-serif-black", Typeface.ITALIC));
    private final Paint unit = text(YELLOW, 34f, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    private final Paint extra = text(0xFFB8BCC4, 26f, Typeface.create("sans-serif", Typeface.NORMAL));
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(CX - RADIUS, CY - RADIUS, CX + RADIUS, CY + RADIUS);

    private final Paint mark = text(0xFFFFFFFF, 34f, Typeface.create("sans-serif-black", Typeface.ITALIC));
    private final Paint place = text(0xFFFFFFFF, 44f, Typeface.create("sans-serif", Typeface.BOLD));
    private final Paint heading = text(0xFFB8BCC4, 36f, Typeface.create("sans-serif", Typeface.BOLD));
    private final Paint roadPaint = text(0xFFB8BCC4, 30f, Typeface.create("sans-serif", Typeface.NORMAL));
    private String placeName, headingText, roadName;
    private long popAt;
    private int lit = -1;
    private float target, shown;
    private boolean known;

    SpeedView(Context context) {
        super(context);
        mark.setTextSkewX(-0.2f);
        place.setTextAlign(Paint.Align.LEFT);
        heading.setTextAlign(Paint.Align.LEFT);
        number.setLetterSpacing(-0.05f);
        number.setTextSkewX(-0.2f);          // sporty slant, like the car
        unit.setLetterSpacing(0.3f);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(STROKE);
        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeWidth(6f);
        tick.setStrokeCap(Paint.Cap.ROUND);
    }

    private static Paint text(int color, float size, Typeface face) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(face);
        p.setTextAlign(Paint.Align.CENTER);
        return p;
    }

    /** Nearest town, direction of travel and road under the speed; any may be null. */
    void setTrip(String placeName, String headingText, String roadName) {
        this.placeName = placeName;
        this.headingText = headingText;
        this.roadName = roadName;
        invalidate();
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
        c.drawText(known ? Integer.toString(Math.round(shown)) : "--", CX - 30f, 306f, number);   // the slant pushes the digits right; pull them back to the ring's centre
        // The number alone says km/h; only a missing GPS needs a word.
        unit.setColor(DIM);
        if (!known) c.drawText("BEZ GPS", CX, 354f, unit);

        // Fixed empty ring, filled by the speed: the part reached fades in at the tip and follows the heat colour.
        arc.setColor(OFF);
        c.drawArc(oval, angle(0), MAX_KMH * DEG_PER_KMH, false, arc);
        float sweep = SEGMENT_KMH * DEG_PER_KMH + 0.4f;        // slight overlap hides seams
        for (float v = 0; known && v < Math.min(shown, MAX_KMH); v += SEGMENT_KMH) {
            float fill = Math.min(1f, (shown - v) / SEGMENT_KMH);
            arc.setColor(mix(0xFF000000, heat(v + SEGMENT_KMH / 2f), fill));
            c.drawArc(oval, angle(v), sweep, false, arc);
        }

        // Notches at 50 / 90 / 130 sit in the colour of the empty ring. Only the highest one reached is
        // lit and shows its number, popping in the heat colour of that speed; lower ones are dimmed.
        long now = SystemClock.uptimeMillis();
        int top = -1;
        for (int i = 0; known && i < MARKS.length; i++) if (shown >= MARKS[i]) top = i;
        if (top != lit && top >= 0) popAt = now;
        lit = top;
        for (int i = 0; i < MARKS.length; i++) {
            int m = MARKS[i];
            double a = Math.toRadians(angle(m));
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            tick.setColor(i == lit ? 0xFFFFFFFF : i < lit ? DIM : OFF);
            c.drawLine(CX + cos * (RADIUS - STROKE), CY + sin * (RADIUS - STROKE),
                    CX + cos * (RADIUS + STROKE * 0.75f), CY + sin * (RADIUS + STROKE * 0.75f), tick);
            if (i != lit) continue;
            float t = Math.min(1f, (now - popAt) / 500f);
            if (t < 1f) postInvalidateOnAnimation();
            float scale = 1f + 0.6f * (1f - t) * (1f - t);
            // The 50 sits outside the ring: inside it would collide with a three-digit speed.
            float r = m == 50 ? RADIUS + STROKE + 26f : RADIUS - STROKE - 28f, x = CX + cos * r, y = CY + sin * r;
            mark.setColor(heat(m));
            mark.setAlpha(Math.round(255 * Math.min(1f, t * 4f)));
            c.save();
            c.scale(scale, scale, x, y);
            c.drawText(Integer.toString(m), x, y + 12f, mark);
            c.restore();
        }

        // Where we are (town, then the road) and which way we head (compass code) under the speed.
        float base = known ? 384f : 416f;
        if (placeName != null || headingText != null) {
            String h = headingText == null ? "" : headingText;
            heading.setTextSize(36f);
            float gap = placeName == null || h.isEmpty() ? 0f : 22f;
            // Long names shrink to 70 %, then are cut with an ellipsis.
            float k = placeName == null ? 1f : Math.max(0.7f, Math.min(1f,
                    500f / Math.max(1f, place.measureText(placeName) + gap + heading.measureText(h))));
            place.setTextSize(44f * k);
            heading.setTextSize(36f * k);
            String p = placeName == null ? "" : fit(placeName, place, 500f - gap * k - heading.measureText(h));
            float left = CX - (place.measureText(p) + gap * k + heading.measureText(h)) / 2f;
            c.drawText(p, left, base, place);
            c.drawText(h, left + place.measureText(p) + gap * k, base, heading);
        }
        if (roadName != null) {
            roadPaint.setTextSize(30f);
            c.drawText(fit(roadName, roadPaint, 500f), CX, base + 38f, roadPaint);
        }

        StringBuilder line = new StringBuilder();
        synchronized (CarData.extras) {
            for (Map.Entry<String, String> e : CarData.extras.entrySet()) {
                if (line.length() > 0) line.append("   ·   ");
                line.append(e.getKey()).append(' ').append(e.getValue());
            }
        }
        if (line.length() > 0) c.drawText(line.toString(), CX, 500f, extra);
    }

    /** The text cut with an ellipsis until it fits the width. */
    private static String fit(String s, Paint paint, float width) {
        if (paint.measureText(s) <= width) return s;
        int n = s.length();
        while (n > 1 && paint.measureText(s, 0, n) + paint.measureText("…") > width) n--;
        return s.substring(0, n) + "…";
    }

    /** Canvas angle in degrees (0 = 3 o'clock, clockwise): 100 km/h at the top, 1.2 degrees per km/h. */
    private static float angle(float kmh) {
        return -90f + (kmh - 100f) * DEG_PER_KMH;
    }

    /** Yellow up to 90 km/h, then quickly orange (110), red (130) and a hot crimson at 200. */
    private static int heat(float kmh) {
        return kmh <= 90f ? YELLOW
                : kmh <= 110f ? mix(YELLOW, ORANGE, (kmh - 90f) / 20f)
                : kmh <= 130f ? mix(ORANGE, RED, (kmh - 110f) / 20f)
                : mix(RED, HOT, Math.min(1f, (kmh - 130f) / 70f));
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16 & 255) * (1 - t)) + ((b >> 16 & 255) * t));
        int g = Math.round(((a >> 8 & 255) * (1 - t)) + ((b >> 8 & 255) * t));
        int bl = Math.round(((a & 255) * (1 - t)) + ((b & 255) * t));
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
}
