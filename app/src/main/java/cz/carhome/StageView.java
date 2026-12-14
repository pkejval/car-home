package cz.carhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.widget.FrameLayout;

/**
 * Dashboard background: graphite with a yellow glow and Juke-style yellow bands with black
 * racing stripes. Rendered once into a bitmap and dropped by {@link #release()} when the
 * launcher goes to the background, so a fullscreen map and music app get the memory.
 */
final class StageView extends FrameLayout {
    private static final int YELLOW = 0xFFFFC400;
    private Bitmap background;

    StageView(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { release(); }

    @Override protected void onDraw(Canvas canvas) {
        if (background == null) background = render(getWidth(), getHeight());
        canvas.drawBitmap(background, 0, 0, null);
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

        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF090A0C, 0xFF16181D, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // Warm glow behind the speedometer.
        p.setShader(new RadialGradient(w * 0.5f, h * 0.42f, h * 0.85f, 0x40FFC400, 0x00FFC400, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Fine diagonal hatch, like a carbon weave.
        p.setColor(0x0CFFFFFF);
        p.setStrokeWidth(Math.max(1f, h / 480f));
        for (float x = -h; x < w; x += h / 26f) c.drawLine(x, h, x + h, 0, p);

        // Two yellow bands with black stripes, dimmed so the content stays readable.
        band(c, p, w, h, 0.00f, 0.13f, 0x40);
        band(c, p, w, h, 0.60f, 0.66f, 0x30);

        // Bright accent along the bottom edge.
        p.setColor(YELLOW);
        c.drawRect(0, h - h / 90f, w, h, p);
        return bitmap;
    }

    /** Yellow band between x0 and x1 (fractions of the width at the bottom) leaning right, with two black stripes. */
    private static void band(Canvas c, Paint p, int w, int h, float x0, float x1, int alpha) {
        p.setColor((alpha << 24) | 0xFFC400);
        c.drawPath(slanted(w, h, x0, x1), p);
        float width = x1 - x0;
        p.setColor((alpha << 24) | 0x000000);
        c.drawPath(slanted(w, h, x0 + width * 0.25f, x0 + width * 0.40f), p);
        c.drawPath(slanted(w, h, x0 + width * 0.60f, x0 + width * 0.75f), p);
    }

    private static Path slanted(int w, int h, float x0, float x1) {
        float lean = 0.22f * w;
        Path path = new Path();
        path.moveTo(x0 * w, h);
        path.lineTo(x1 * w, h);
        path.lineTo(x1 * w + lean, 0);
        path.lineTo(x0 * w + lean, 0);
        path.close();
        return path;
    }
}
