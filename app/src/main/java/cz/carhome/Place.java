package cz.carhome;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Nearest town or village and the road underneath (OpenStreetMap Nominatim, no key). Looked up from
 * the GPS fix after moving 25 m, the network at most every 5 seconds, so a parked car costs nothing.
 */
final class Place {
    private static final long MIN_GAP_MS = 5_000;
    private static final float MIN_MOVE_M = 25f;
    private static final String[] KEYS = {"village", "town", "city", "municipality", "hamlet", "suburb", "county"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile String name, road;
    private static volatile Location from;
    private static volatile boolean busy;
    private static volatile Runnable onChange;
    private static long netAt = -MIN_GAP_MS;

    private Place() { }

    static String name() { return name; }

    /** Road number (I/34, D1) or street name under the car, or null. */
    static String road() { return road; }

    /** Called on the main thread; null detaches the dashboard. */
    static void setOnChange(Runnable change) { onChange = change; }

    /** Main thread only; called for every GPS fix. */
    static void update(Context context, Location fix) {
        Location last = from;
        if (busy || (fix.hasAccuracy() && fix.getAccuracy() > 50f) || (last != null && fix.distanceTo(last) < MIN_MOVE_M)) return;
        busy = true;
        from = fix;
        PlaceCache cache = PlaceCache.get(context);
        new Thread(() -> lookup(cache, fix), "place").start();
    }

    private static void notifyChange() {
        MAIN.post(() -> { Runnable change = onChange; if (change != null) change.run(); });
    }

    /**
     * Czech numbered roads come back as a bare number ("34"); the road class tells which kind it is.
     * A ref that the name does not already carry (D1) goes in front of a real street name.
     */
    private static String road(JSONObject result, JSONObject address) {
        String street = address.optString("road", "");
        if (street.isEmpty()) return null;
        if (street.matches("\\d+")) {
            switch (result.optString("type")) {
                case "primary": case "trunk": return "I/" + street;
                case "secondary": return "II/" + street;
                case "tertiary": return "III/" + street;
                default: return street;
            }
        }
        JSONObject extra = result.optJSONObject("extratags");
        String ref = extra == null ? "" : extra.optString("ref", "");
        return !ref.isEmpty() && !street.contains(ref) ? ref + " · " + street : street;
    }

    private static void lookup(PlaceCache cache, Location fix) {
        try {
            String[] hit = cache.find(fix);
            if (hit != null) {
                name = hit[0];
                road = hit[1];
                notifyChange();
                return;
            }
            // Only the network is rationed; the cache answers at every step.
            long now = SystemClock.elapsedRealtime();
            if (now - netAt < MIN_GAP_MS) {
                from = null;
                return;
            }
            netAt = now;
            JSONObject result = new JSONObject(Weather.read(String.format(Locale.ROOT,
                    "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&addressdetails=1&extratags=1"
                            + "&accept-language=cs&lat=%.5f&lon=%.5f", fix.getLatitude(), fix.getLongitude())));
            JSONObject address = result.getJSONObject("address");
            String found = null;
            for (String key : KEYS) {
                if (address.has(key)) {
                    found = address.getString(key);
                    break;
                }
            }
            name = found;
            road = road(result, address);
            if (name != null) cache.put(fix, name, road);
            notifyChange();
        } catch (Exception e) {
            // Offline or rate limited: forget the position so the next fix retries after the pause.
            from = null;
            Log.w(BootReceiver.TAG, "Place failed: " + e.getMessage());
        } finally {
            busy = false;
        }
    }
}
