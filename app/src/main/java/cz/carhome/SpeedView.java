package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.view.View;

import java.util.Map;

/**
 * The dominant element: a seven-segment speed readout (unlit segments stay faintly visible,
 * like a real display) inside concentric rings, with a glowing 270° arc and lit ticks.
 */
final class SpeedView extends View {
    // Drawn in a fixed 840x460 design space and scaled to fit.
    private static final float DESIGN_W = 840f, DESIGN_H = 460f, CX = 420f, CY = 225f, R = 192f;
    private static final float START = 135f, SWEEP = 270f, MAX_KMH = 240f;
    private static final int MINOR_TICKS = 48, AMBER = 0xFFFF8A00, YELLOW = 0xFFFFC400, LEMON = 0xFFFFE45C;

    // Seven-segment display geometry (design units).
    private static final float DIGIT_W = 68f, DIGIT_H = 134f, THICK = 16f, GAP = 2.5f, PITCH = 88f, SKEW = -0.16f;
    // Segments a..g: top, upper right, lower right, bottom, lower left, upper left, middle.
    private static final int[] MASKS = {0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110,
            0b1101101, 0b1111101, 0b0000111, 0b1111111, 0b1101111};

    private final Paint track = stroke(0xFF20232A, 20f);
    private final Paint arc = stroke(YELLOW, 20f);
    private final Paint arcGlow = stroke(0x30FFC400, 44f);
    private final Paint tick = stroke(0, 3f);
    private final Paint ring = stroke(0x30FFC400, 2f);
    private final Paint segmentOn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint segmentGlow = stroke(0x1FFFC400, 18f);
    private final Paint segmentHalo = stroke(0x66FFE45C, 5f);
    private final Paint segmentOff = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unit = text(YELLOW, 32f, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    private final Paint extra = text(0xFFB8BCC4, 26f, Typeface.create("sans-serif", Typeface.NORMAL));
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(CX - R, CY - R, CX + R, CY + R);
    private final Path[] segments = new Path[7];

    private float target, shown;
    private boolean known;

    SpeedView(Context context) {
        super(context);
        for (Paint p : new Paint[]{track, arc, arcGlow, tick}) p.setStrokeCap(Paint.Cap.ROUND);
        segmentGlow.setStrokeJoin(Paint.Join.ROUND);
        segmentHalo.setStrokeJoin(Paint.Join.ROUND);
        segmentOn.setColor(0xFFFFF3C4);
        segmentOff.setColor(0x16FFC400);
        unit.setLetterSpacing(0.3f);
        buildSegments();

        // Amber at the start of the arc blends to bright yellow at full scale.
        SweepGradient sweep = new SweepGradient(CX, CY, new int[]{AMBER, YELLOW, LEMON, LEMON},
                new float[]{0f, 0.45f, 0.75f, 1f});
        Matrix rotate = new Matrix();
        rotate.setRotate(START, CX, CY);
        sweep.setLocalMatrix(rotate);
        arc.setShader(sweep);
    }

    private void buildSegments() {
        float half = THICK / 2f, x0 = half + GAP, x1 = DIGIT_W - half - GAP, mid = DIGIT_H / 2f;
        segments[0] = horizontal(x0, x1, half);
        segments[3] = horizontal(x0, x1, DIGIT_H - half);
        segments[6] = horizontal(x0, x1, mid);
        segments[5] = vertical(half, half + GAP, mid - GAP);
        segments[1] = vertical(DIGIT_W - half, half + GAP, mid - GAP);
        segments[4] = vertical(half, mid + GAP, DIGIT_H - half - GAP);
        segments[2] = vertical(DIGIT_W - half, mid + GAP, DIGIT_H - half - GAP);
    }

    /** Hexagonal bar with pointed ends, like a real segment. */
    private static Path horizontal(float x0, float x1, float y) {
        float h = THICK / 2f;
        Path p = new Path();
        p.moveTo(x0, y);
        p.lineTo(x0 + h, y - h);
        p.lineTo(x1 - h, y - h);
        p.lineTo(x1, y);
        p.lineTo(x1 - h, y + h);
        p.lineTo(x0 + h, y + h);
        p.close();
        return p;
    }

    private static Path vertical(float x, float y0, float y1) {
        float h = THICK / 2f;
        Path p = new Path();
        p.moveTo(x, y0);
        p.lineTo(x + h, y0 + h);
        p.lineTo(x + h, y1 - h);
        p.lineTo(x, y1);
        p.lineTo(x - h, y1 - h);
        p.lineTo(x - h, y0 + h);
        p.close();
        return p;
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

        // Ease towards the target so the arc glides between 1 Hz GPS updates.
        if (Math.abs(target - shown) > 0.3f) {
            shown += (target - shown) * 0.2f;
            postInvalidateOnAnimation();
        } else {
            shown = target;
        }
        float fraction = Math.min(shown, MAX_KMH) / MAX_KMH;

        // Glow disc and concentric rings behind the readout.
        fill.setShader(new RadialGradient(CX, CY, R, 0x30FFC400, 0x00FFC400, Shader.TileMode.CLAMP));
        c.drawCircle(CX, CY, R, fill);
        fill.setShader(null);
        c.drawCircle(CX, CY, R - 64f, ring);
        ring.setAlpha(0x1A);
        c.drawCircle(CX, CY, R - 92f, ring);
        ring.setAlpha(0x30);

        c.drawArc(oval, START, SWEEP, false, track);
        if (fraction > 0.002f) {
            c.drawArc(oval, START, SWEEP * fraction, false, arcGlow);
            c.drawArc(oval, START, SWEEP * fraction, false, arc);
            tip(c, START + SWEEP * fraction);
        }
        ticks(c, fraction);

        digits(c);
        c.drawText(known ? "KM/H" : "BEZ GPS", CX, CY + 112f, unit);

        StringBuilder line = new StringBuilder();
        synchronized (CarData.extras) {
            for (Map.Entry<String, String> e : CarData.extras.entrySet()) {
                if (line.length() > 0) line.append("   ·   ");
                line.append(e.getKey()).append(' ').append(e.getValue());
            }
        }
        if (line.length() > 0) c.drawText(line.toString(), CX, CY + 210f, extra);
    }

    /** Three slanted digits; leading zeros stay unlit. Without a speed, only the middle bars glow. */
    private void digits(Canvas c) {
        int value = known ? Math.min(Math.round(shown), 999) : 0;
        float left = CX - (PITCH * 2 + DIGIT_W) / 2f + SKEW * DIGIT_H / 2f;
        for (int i = 0; i < 3; i++) {
            int place = (int) Math.pow(10, 2 - i);
            boolean leading = value < place && i < 2;
            int mask = !known ? 0b1000000 : leading ? 0 : MASKS[(value / place) % 10];
            c.save();
            c.translate(left + i * PITCH, CY + 62f);
            c.skew(SKEW, 0f);
            c.translate(0f, -DIGIT_H);
            for (int seg = 0; seg < 7; seg++) {
                boolean lit = (mask >> seg & 1) != 0;
                if (lit) {
                    c.drawPath(segments[seg], segmentGlow);
                    c.drawPath(segments[seg], segmentHalo);
                }
                c.drawPath(segments[seg], lit ? segmentOn : segmentOff);
            }
            c.restore();
        }
    }

    /** Bright head at the end of the arc. */
    private void tip(Canvas c, float degrees) {
        double a = Math.toRadians(degrees);
        float x = CX + (float) Math.cos(a) * R, y = CY + (float) Math.sin(a) * R;
        fill.setShader(new RadialGradient(x, y, 30f, 0x99FFE45C, 0x00FFE45C, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 30f, fill);
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, 7f, fill);
    }

    private void ticks(Canvas c, float fraction) {
        for (int i = 0; i <= MINOR_TICKS; i++) {
            boolean major = i % 8 == 0;                       // every 40 km/h
            float at = i / (float) MINOR_TICKS;
            double a = Math.toRadians(START + SWEEP * at);
            float outer = R - 28f, inner = outer - (major ? 24f : 12f);
            tick.setColor(at <= fraction ? (major ? 0xFFFFFFFF : 0xFFFFC400) : (major ? 0x66FFFFFF : 0x33FFFFFF));
            tick.setStrokeWidth(major ? 4f : 2.5f);
            c.drawLine(CX + (float) Math.cos(a) * inner, CY + (float) Math.sin(a) * inner,
                    CX + (float) Math.cos(a) * outer, CY + (float) Math.sin(a) * outer, tick);
        }
    }
}
