package cz.carhome;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.util.Log;

/** GPS speed and position; runs only while the dashboard is visible. */
final class Gps implements LocationListener {
    private static final Gps INSTANCE = new Gps();
    private static Context app;
    private static boolean on;
    private static volatile Location last;
    private static volatile Runnable onFix;
    private static float smooth = Float.NaN;

    private Gps() { }

    /** Last fix since the process started, or null. */
    static Location last() { return last; }

    /** True while the last fix is a few seconds old at most. */
    static boolean fresh() {
        Location fix = last;
        return fix != null && android.os.SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos() < 5_000_000_000L;
    }

    /** Called on the main thread after every fix; null detaches the dashboard. */
    static void setOnFix(Runnable change) { onFix = change; }

    static synchronized void start(Context context) {
        if (on || context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return;
        app = context.getApplicationContext();
        try {
            ((LocationManager) app.getSystemService(Context.LOCATION_SERVICE))
                    .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, INSTANCE, Looper.getMainLooper());
            on = true;
        } catch (RuntimeException e) {
            // No GPS provider on this unit; the speed simply stays unknown.
            Log.w(BootReceiver.TAG, "GPS unavailable: " + e.getMessage());
        }
    }

    static synchronized void stop() {
        if (!on) return;
        ((LocationManager) app.getSystemService(Context.LOCATION_SERVICE)).removeUpdates(INSTANCE);
        on = false;
        smooth = Float.NaN;
    }

    @Override public void onLocationChanged(Location location) {
        last = location;
        float kmh = location.hasSpeed() ? location.getSpeed() * 3.6f : Float.NaN;
        if (Float.isNaN(kmh)) {
            smooth = Float.NaN;
        } else {
            // Standing still, GPS reports a few km/h of noise. Between fixes the reading jitters by a
            // km/h or two: average it, but follow real braking and acceleration at once.
            float raw = kmh < 2f ? 0f : kmh;
            smooth = Float.isNaN(smooth) || Math.abs(raw - smooth) > 10f || (raw == 0f && smooth < 6f)
                    ? raw : smooth + (raw - smooth) * 0.5f;
        }
        boolean hasAccuracy = location.hasSpeedAccuracy();
        boolean accurate = hasAccuracy && location.getSpeedAccuracyMetersPerSecond() <= 1f
                && !location.isFromMockProvider();
        long at = location.getElapsedRealtimeNanos() / 1_000_000L;
        float factor = CarData.setGpsSpeed(smooth, accurate ? kmh : Float.NaN, at,
                !hasAccuracy || accurate);
        if (!Float.isNaN(factor)) Prefs.saveVehicleSpeedFactor(app, factor);
        Place.update(app, location);
        Runnable change = onFix;
        if (change != null) change.run();
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }
}
