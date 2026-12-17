package cz.carhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.widget.FrameLayout;

/**
 * Dashboard background: flat black with two Juke-style "boomerang" bands (yellow with a black
 * pinstripe, echoing the car's boomerang daytime lights and the yellow dash trim). Rendered once
 * into a bitmap and dropped by {@link #release()} when the launcher goes to the background, so a
 * fullscreen map and music app get the memory.
 */
final class StageView extends FrameLayout {
    static final int YELLOW = 0xFFFFD60A;
    private static final float BIG = 0.72f;
    private Bitmap background;
    private Path bands;
    private boolean driving;
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);

    StageView(Context context) {
        super(context);
        setWillNotDraw(false);
        veil.setColor(0xB808080A);
        veil.setStyle(Paint.Style.FILL_AND_STROKE);
        veil.setStrokeWidth(3f);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        bands = null;
        release();
    }

    /** While driving the bright yellow bands are veiled, so only the speed pulls the eye. */
    void setDriving(boolean on) {
        if (driving != on) {
            driving = on;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (background == null) background = render(getWidth(), getHeight());
        canvas.drawBitmap(background, 0, 0, null);
        if (driving) {
            if (bands == null) {
                int w = getWidth(), h = getHeight();
                bands = band(w, h);
                Path small = new Path(bands);
                Matrix m = new Matrix();
                m.setScale(0.5f, 0.5f, w, h);
                m.preRotate(180f, w / 2f, h / 2f);
                small.transform(m);
                m.setScale(BIG, BIG, 0, 0);
                bands.transform(m);
                bands.addPath(small);
            }
            canvas.drawPath(bands, veil);
        }
    }

    void release() {
        if (background != null) {
            background.recycle();
            background = null;
        }
    }

    private static Bitmap render(int w, int h) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        c.drawColor(0xFF08080A);
        // Barely-there lift behind the speed so the number does not sit on a dead flat black.
        p.setShader(new RadialGradient(w * 0.46f, h * 0.38f, h * 0.75f, 0xFF1B1B20, 0x0008080A, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        c.save();                                                // top left, big but kept clear of the dock
        c.scale(BIG, BIG, 0, 0);
        boomerang(c, p, w, h);
        c.restore();
        c.save();                                                // bottom right, small
        c.scale(0.5f, 0.5f, w, h);
        c.rotate(180f, w / 2f, h / 2f);
        boomerang(c, p, w, h);
        c.restore();
        return bitmap;
    }

    /** A tapering crescent from the left edge sweeping up to the top edge, with a black pinstripe. */
    private static Path band(int w, int h) {
        Path band = new Path();
        band.moveTo(0, 0.78f * h);
        band.cubicTo(0, 0.30f * h, 0.20f * w, 0, 0.46f * w, 0);
        band.cubicTo(0.27f * w, 0.16f * h, 0.15f * w, 0.36f * h, 0, 0.78f * h);
        band.close();
        return band;
    }

    private static void boomerang(Canvas c, Paint p, int w, int h) {
        Path band = band(w, h);
        p.setStyle(Paint.Style.FILL);
        p.setColor(YELLOW);
        c.drawPath(band, p);

        // Two black pinstripes, one third and two thirds of the way across the band.
        c.save();
        c.clipPath(band);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(3f, h / 110f));
        p.setColor(0xFF08080A);
        for (float f : new float[]{0.33f, 0.67f}) {
            Path stripe = new Path();
            stripe.moveTo(0, 0.78f * h);
            stripe.cubicTo(0.15f * w * f, (0.30f + 0.06f * f) * h, (0.20f + 0.07f * f) * w, 0.16f * f * h, 0.46f * w, 0);
            c.drawPath(stripe, p);
        }
        c.restore();
        p.setStyle(Paint.Style.FILL);
    }
}
