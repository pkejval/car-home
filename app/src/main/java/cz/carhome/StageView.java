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
 * Dashboard background: graphite, a warm yellow glow, Juke-style yellow bands with black
 * racing stripes. Rendered once into a bitmap and
 * dropped by {@link #release()} when the launcher goes to the background, so a fullscreen
 * map and music app get the memory.
 */
final class StageView extends FrameLayout {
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

        p.setShader(new LinearGradient(0, 0, w, h, 0xFF050607, 0xFF14161B, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // Racing bands first, so the glow and the car sit on top of them.
        band(c, p, w, h, 0.02f, 0.17f, 0x30);
        band(c, p, w, h, 0.70f, 0.78f, 0x24);

        // Warm light behind the speedometer.
        p.setShader(new RadialGradient(w * 0.44f, h * 0.40f, h * 0.80f,
                new int[]{0x44FFC400, 0x14FFB000, 0x00FFC400}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);


        // Vignette keeps the corners calm and the text readable.
        p.setShader(new RadialGradient(w / 2f, h / 2f, w * 0.75f,
                new int[]{0x00000000, 0x00000000, 0xA0000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // Accent along the bottom edge fading out to the right.
        p.setShader(new LinearGradient(0, 0, w, 0, new int[]{0xFFFFC400, 0xFFFFC400, 0x00FFC400},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, h - Math.max(3, h / 140f), w, h, p);
        return bitmap;
    }

    /** Yellow band between x0 and x1 (fractions of the width at the bottom) leaning right, with two black stripes. */
    private static void band(Canvas c, Paint p, int w, int h, float x0, float x1, int alpha) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor((alpha << 24) | 0xFFC400);
        c.drawPath(slanted(w, h, x0, x1), p);
        float width = x1 - x0;
        p.setColor(0x99000000);
        c.drawPath(slanted(w, h, x0 + width * 0.28f, x0 + width * 0.42f), p);
        c.drawPath(slanted(w, h, x0 + width * 0.58f, x0 + width * 0.72f), p);
        // Crisp edges make the band read as paint, not fog.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2f, h / 240f));
        p.setColor(0xB0FFC400);
        c.drawLine(x0 * w, h, x0 * w + 0.22f * w, 0, p);
        c.drawLine(x1 * w, h, x1 * w + 0.22f * w, 0, p);
        p.setStyle(Paint.Style.FILL);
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
