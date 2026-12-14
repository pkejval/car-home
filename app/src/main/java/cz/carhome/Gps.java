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

    private Gps() { }

    /** Last fix since the process started, or null. */
    static Location last() { return last; }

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
    }

    @Override public void onLocationChanged(Location location) {
        last = location;
        float kmh = location.hasSpeed() ? location.getSpeed() * 3.6f : Float.NaN;
        // Standing still, GPS reports a few km/h of noise.
        CarData.setSpeed(kmh < 2f ? 0f : kmh);
    }

    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { }
    @Override public void onProviderDisabled(String provider) { }
}
