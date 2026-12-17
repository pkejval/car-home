package cz.carhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Weather symbol drawn with paths; emoji depend on the unit's fonts and showed up as boxes. */
final class WeatherIcon extends View {
    enum Kind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

    private static final int SUN = Ui.YELLOW, MOON = 0xFFE9E7D2, CLOUD = 0xFFC9CDD4, RAIN = 0xFF5BA8FF, FOG = 0xFF8E94A0;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path cut = new Path();
    private Kind kind = Kind.CLEAR;
    private boolean day = true;

    WeatherIcon(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    void set(Kind kind, boolean day) {
        if (this.kind != kind || this.day != day) {
            this.kind = kind;
            this.day = day;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 100f;
        c.translate((getWidth() - 100 * s) / 2f, (getHeight() - 100 * s) / 2f);
        c.scale(s, s);
        switch (kind) {
            case CLEAR:
                body(c, 50, 50, 1f);
                break;
            case PARTLY:
                body(c, 36, 36, 0.62f);
                cloud(c, 4, 10);
                break;
            case CLOUDY:
                cloud(c, 0, 0);
                break;
            case FOG:
                line.setColor(FOG);
                line.setStrokeWidth(8);
                for (int i = 0; i < 4; i++) c.drawLine(i % 2 == 0 ? 18 : 28, 24 + i * 17, i % 2 == 0 ? 82 : 90, 24 + i * 17, line);
                break;
            case DRIZZLE:
                cloud(c, 0, -8);
                drops(c, 2);
                break;
            case RAIN:
                cloud(c, 0, -8);
                drops(c, 3);
                break;
            case SNOW:
                cloud(c, 0, -8);
                fill.setColor(0xFFFFFFFF);
                for (int i = 0; i < 3; i++) c.drawCircle(32 + i * 18, 80 - (i % 2) * 6, 5.5f, fill);
                break;
            case STORM:
                cloud(c, 0, -8);
                path.rewind();
                path.moveTo(54, 56);
                path.lineTo(38, 78);
                path.lineTo(49, 78);
                path.lineTo(43, 96);
                path.lineTo(64, 70);
                path.lineTo(52, 70);
                path.close();
                fill.setColor(SUN);
                c.drawPath(path, fill);
                break;
        }
    }

    /** Sun by day (disc with rays), crescent moon by night, centred on (x, y). */
    private void body(Canvas c, float x, float y, float scale) {
        if (day) {
            fill.setColor(SUN);
            c.drawCircle(x, y, 19 * scale, fill);
            line.setColor(SUN);
            line.setStrokeWidth(7 * scale);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i;
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                c.drawLine(x + cos * 29 * scale, y + sin * 29 * scale, x + cos * 41 * scale, y + sin * 41 * scale, line);
            }
        } else {
            path.rewind();
            path.addCircle(x, y, 28 * scale, Path.Direction.CW);
            cut.rewind();
            cut.addCircle(x + 14 * scale, y - 9 * scale, 24 * scale, Path.Direction.CW);
            path.op(cut, Path.Op.DIFFERENCE);
            fill.setColor(MOON);
            c.drawPath(path, fill);
        }
    }

    private void cloud(Canvas c, float dx, float dy) {
        fill.setColor(CLOUD);
        c.drawCircle(36 + dx, 60 + dy, 17, fill);
        c.drawCircle(56 + dx, 50 + dy, 21, fill);
        c.drawCircle(75 + dx, 62 + dy, 14, fill);
        c.drawRoundRect(22 + dx, 60 + dy, 89 + dx, 77 + dy, 8.5f, 8.5f, fill);
    }

    private void drops(Canvas c, int count) {
        line.setColor(RAIN);
        line.setStrokeWidth(6);
        for (int i = 0; i < count; i++) {
            float x = (count == 2 ? 42 : 34) + i * 18;
            c.drawLine(x + 4, 78, x - 2, 92, line);
        }
    }
}
