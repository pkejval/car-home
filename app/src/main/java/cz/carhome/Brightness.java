package cz.carhome;

import android.content.Context;
import android.content.res.Configuration;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

/**
 * Day/night brightness for the whole unit. It runs for as long as the process lives (not only
 * while the dashboard is visible), so a fullscreen map dims at dusk too.
 *
 * <p>How bright it is follows the darkest of: the sun's height at the car's position (smooth
 * twilight), the unit's own night mode (most units flip it with the illumination wire when the
 * lights come on) and {@link CarData#headlights} (for a CAN reader). A manual mode overrides all.
 */
final class Brightness {
    enum Mode { AUTO, DAY, NIGHT }

    private static final long PERIOD_MS = 5_000;   // headlights in a tunnel should not wait longer
    /** Daylight share while the lights are on: dim, but not as dark as the deep of night. */
    private static final float LIGHTS_ON = 0.2f;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Context app;
    private static boolean started;
    private static volatile float day = 1f;          // 0 = night, 1 = full daylight
    private static int written = -1;
    private static Runnable onChange;

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            update();
            readHeadlights();
            MAIN.postDelayed(this, PERIOD_MS);
        }
    };

    private Brightness() { }

    /** Idempotent. */
    static synchronized void start(Context context) {
        if (started) return;
        started = true;
        app = context.getApplicationContext();
        MAIN.post(TICK);
    }

    /** Main thread. The dashboard hooks in to dim itself and, without system rights, the window. */
    static void setOnChange(Runnable change) { onChange = change; }

    /** Re-evaluate now, e.g. after the mode changed. Safe from any thread. */
    static void refresh() { MAIN.post(Brightness::update); }

    static float day() { return day; }

    /** Backlight in percent for the current day/night state. */
    static int percent() { return Math.round(Prefs.minBrightness(app) + (100 - Prefs.minBrightness(app)) * day); }

    /** True when the app may change the system brightness (user granted "Modify system settings"). */
    static boolean canWriteSystem(Context context) { return Settings.System.canWrite(context); }

    /** Only a unit with the vendor's MCU service has the property; elsewhere nothing is spawned. */
    private static void readHeadlights() {
        if (app.getSystemService("mcu_service") == null) return;
        new Thread(() -> {
            String value = QfProperty.get("sys.qf.vehicle.headlight_state");
            boolean on = "true".equals(value) || "1".equals(value);
            MAIN.post(() -> {
                if (on == CarData.headlights) return;
                CarData.headlights = on;
                update();
            });
        }, "headlights").start();
    }

    private static void update() {
        Mode mode = Prefs.brightnessMode(app);
        float target;
        if (mode == Mode.DAY) {
            target = 1f;
        } else if (mode == Mode.NIGHT) {
            target = 0f;
        } else {
            target = sun();
            boolean unitNight = (app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            if (unitNight || CarData.headlights) target = Math.min(target, LIGHTS_ON);
        }
        day = target;
        write();
        if (onChange != null) onChange.run();
    }

    private static void write() {
        if (!canWriteSystem(app)) return;
        int level = Math.round(percent() * 255 / 100f);
        if (Math.abs(level - written) < 2 && level != 0) return;   // ignore tiny drifts
        try {
            Settings.System.putInt(app.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(app.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(1, level));
            written = level;
        } catch (SecurityException e) {
            Log.w(BootReceiver.TAG, "Cannot set brightness: " + e.getMessage());
        }
    }

    /** 0 in the night, 1 in daylight, linear between 6° below and 6° above the horizon. */
    private static float sun() {
        Location fix = Gps.last();
        double[] where = fix != null ? new double[]{fix.getLatitude(), fix.getLongitude()} : Prefs.location(app);
        double altitude = sunAltitude(System.currentTimeMillis(), where[0], where[1]);
        return (float) Math.max(0, Math.min(1, (altitude + 6) / 12));
    }

    /** Sun's height above the horizon in degrees (low-precision astronomical formula, good to about 0.1°). */
    static double sunAltitude(long utcMillis, double latDeg, double lonDeg) {
        double n = utcMillis / 86_400_000.0 + 2440587.5 - 2451545.0;      // days since J2000.0
        double meanLongitude = (280.460 + 0.9856474 * n) % 360;
        double anomaly = Math.toRadians((357.528 + 0.9856003 * n) % 360);
        double lambda = Math.toRadians(meanLongitude + 1.915 * Math.sin(anomaly) + 0.020 * Math.sin(2 * anomaly));
        double obliquity = Math.toRadians(23.439 - 0.0000004 * n);
        double rightAscension = Math.atan2(Math.cos(obliquity) * Math.sin(lambda), Math.cos(lambda));
        double declination = Math.asin(Math.sin(obliquity) * Math.sin(lambda));
        double siderealHours = (18.697374558 + 24.06570982441908 * n) % 24;
        double hourAngle = Math.toRadians((siderealHours * 15 + lonDeg) % 360) - rightAscension;
        double lat = Math.toRadians(latDeg);
        return Math.toDegrees(Math.asin(Math.sin(lat) * Math.sin(declination)
                + Math.cos(lat) * Math.cos(declination) * Math.cos(hourAngle)));
    }
}
