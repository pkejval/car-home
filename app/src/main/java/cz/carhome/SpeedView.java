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
    private final Paint place = text(0xFFF2F3F5, 40f, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    private final Paint roadPaint = text(0xFF9DA2AC, 30f, Typeface.create("sans-serif", Typeface.NORMAL));
    private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private static final float PLACE_W = 340f;      // the ring's open bottom: wider text would touch its ends
    private String placeName, roadRef, roadStreet;
    private String[] placeLines;
    private float placeSize;
    private long popAt;
    private int lit = -1;
    private float target, shown;
    private boolean known;
    private final SpeedReadout readout = new SpeedReadout();

    SpeedView(Context context) {
        super(context);
        mark.setTextSkewX(-0.2f);
        place.setTextAlign(Paint.Align.LEFT);
        roadPaint.setTextAlign(Paint.Align.LEFT);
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

    /** Nearest town and road under the speed; either may be null. */
    void setTrip(String placeName, String roadName) {
        if (placeName == null ? this.placeName != null : !placeName.equals(this.placeName)) {
            this.placeName = placeName;
            layoutPlace();
        }
        // A road number (D1, I/35) becomes a small chip, the street name stays plain text.
        int dot = roadName == null ? -1 : roadName.indexOf(" · ");
        String first = roadName == null ? null : dot < 0 ? roadName : roadName.substring(0, dot);
        boolean ref = first != null && first.matches("D\\d+|I{1,3}/\\d+");
        this.roadRef = ref ? first : null;
        this.roadStreet = ref ? (dot < 0 ? null : roadName.substring(dot + 3)) : roadName;
        invalidate();
    }

    /** @param kmh speed, or NaN when unknown. */
    void setSpeed(float kmh) {
        known = !Float.isNaN(kmh);
        target = known ? kmh : 0f;
        if (!known) readout.reset();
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
        c.drawText(known ? Integer.toString(readout.update(target, SystemClock.uptimeMillis())) : "--", CX - 30f, 306f, number);   // the slant pushes the digits right; pull them back to the ring's centre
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

        // Under the speed: the town (one line, or two when it is long), then the road (number chip + street).
        float last = known ? 392f : 424f;
        if (placeLines != null) {
            place.setTextSize(placeSize);
            float lineGap = placeSize * 1.1f;
            last = (known ? 392f : 424f) - (placeLines.length - 1) * (lineGap + 4f);
            for (int i = 0; i < placeLines.length; i++) {
                c.drawText(placeLines[i], CX - place.measureText(placeLines[i]) / 2f, last, place);
                if (i < placeLines.length - 1) last += lineGap;
            }
        }
        if (roadRef != null || roadStreet != null) {
            float size = 30f, refW, gap, streetW;
            do {                                           // shrink until it fits, never cut
                roadPaint.setTextSize(size);
                refW = roadRef == null ? 0f : roadPaint.measureText(roadRef) + 28f;
                gap = roadRef == null || roadStreet == null ? 0f : 14f;
                streetW = roadStreet == null ? 0f : roadPaint.measureText(roadStreet);
                size -= 1f;
            } while (refW + gap + streetW > 460f && size > 18f);
            float left = CX - (refW + gap + streetW) / 2f;
            float line = last + 46f;
            if (roadRef != null) chip(c, roadRef, roadPaint, left, line - 11f, 42f, 0xFF2A2B31, YELLOW);
            if (roadStreet != null) c.drawText(roadStreet, left + refW + gap, line, roadPaint);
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

    /** A rounded dark chip with centred text, its middle at {@code centreY}. */
    private void chip(Canvas c, String text, Paint paint, float x, float centreY, float height, int background, int color) {
        float w = paint.measureText(text) + 28f;
        box.set(x, centreY - height / 2f, x + w, centreY + height / 2f);
        chip.setColor(background);
        c.drawRoundRect(box, height / 2f, height / 2f, chip);
        int old = paint.getColor();
        paint.setColor(color);
        c.drawText(text, x + 14f, centreY + paint.getTextSize() * 0.36f, paint);
        paint.setColor(old);
    }

    /** One line of 40 down to 30, else two lines (34 down to 22), else one line shrunk; text is never cut. */
    private void layoutPlace() {
        placeLines = null;
        if (placeName == null) return;
        for (float s = 40f; s >= 30f; s -= 2f) {
            place.setTextSize(s);
            if (place.measureText(placeName) <= PLACE_W) {
                placeLines = new String[]{placeName};
                placeSize = s;
                return;
            }
        }
        for (float s = 34f; s >= 22f; s -= 2f) {
            place.setTextSize(s);
            String[] two = split(placeName);
            if (two != null && Math.max(place.measureText(two[0]), place.measureText(two[1])) <= PLACE_W) {
                placeLines = two;
                placeSize = s;
                return;
            }
        }
        float s = 30f;                                   // no place to break: shrink the single line
        place.setTextSize(s);
        while (s > 16f && place.measureText(placeName) > PLACE_W) place.setTextSize(s -= 1f);
        placeLines = new String[]{placeName};
        placeSize = s;
    }

    /** The most even break after a space or hyphen, or null when there is none. */
    private String[] split(String s) {
        String[] best = null;
        float width = Float.MAX_VALUE;
        for (int i = 1; i < s.length() - 1; i++) {
            char ch = s.charAt(i);
            if (ch != ' ' && ch != '-') continue;
            String a = s.substring(0, ch == '-' ? i + 1 : i).trim(), b = s.substring(i + 1).trim();
            float w = Math.max(place.measureText(a), place.measureText(b));
            if (w < width) {
                width = w;
                best = new String[]{a, b};
            }
        }
        return best;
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
