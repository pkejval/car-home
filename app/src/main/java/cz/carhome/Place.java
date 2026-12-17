package cz.carhome;

import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Name of the nearest town or village (OpenStreetMap Nominatim, no key). Looked up from the GPS
 * fix only after moving a kilometre and a half, at most once a minute, so it costs next to nothing.
 */
final class Place {
    private static final long MIN_GAP_MS = 60_000;
    private static final float MIN_MOVE_M = 1500f;
    private static final String[] KEYS = {"village", "town", "city", "municipality", "hamlet", "suburb", "county"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile String name;
    private static volatile Location from;
    private static volatile boolean busy;
    private static volatile Runnable onChange;
    private static long at = -MIN_GAP_MS;

    private Place() { }

    static String name() { return name; }

    /** Called on the main thread; null detaches the dashboard. */
    static void setOnChange(Runnable change) { onChange = change; }

    /** Main thread only; called for every GPS fix. */
    static void update(Location fix) {
        long now = SystemClock.elapsedRealtime();
        Location last = from;
        if (busy || now - at < MIN_GAP_MS || (last != null && fix.distanceTo(last) < MIN_MOVE_M)) return;
        busy = true;
        at = now;
        from = fix;
        new Thread(() -> lookup(fix), "place").start();
    }

    private static void lookup(Location fix) {
        try {
            JSONObject address = new JSONObject(Weather.read(String.format(Locale.ROOT,
                    "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=12&addressdetails=1"
                            + "&accept-language=cs&lat=%.5f&lon=%.5f", fix.getLatitude(), fix.getLongitude())))
                    .getJSONObject("address");
            for (String key : KEYS) {
                if (address.has(key)) {
                    name = address.getString(key);
                    break;
                }
            }
            MAIN.post(() -> { Runnable change = onChange; if (change != null) change.run(); });
        } catch (Exception e) {
            // Offline or rate limited: forget the position so the next fix retries after the pause.
            from = null;
            Log.w(BootReceiver.TAG, "Place failed: " + e.getMessage());
        } finally {
            busy = false;
        }
    }
}
