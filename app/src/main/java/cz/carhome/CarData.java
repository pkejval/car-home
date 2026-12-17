package cz.carhome;

import android.os.SystemClock;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Live vehicle values shown on the dashboard. Today only GPS feeds the speed;
 * a CAN/OBD reader fills {@link #extras} (label to text) and may overwrite the speed.
 */
final class CarData {
    private static final long STALE_MS = 5_000;

    private static volatile float speedKmh = Float.NaN;
    private static volatile long speedAt;

    /** Headlights on; set by a CAN reader, which dims the screen. Until one exists it stays false. */
    static volatile boolean headlights;

    /** Battery voltage in volts, NaN until a CAN reader supplies it; the status line shows it then. */
    static volatile float voltage = Float.NaN;

    /** Additional readings in display order, e.g. "Chladivo" to "88 °C". */
    static final Map<String, String> extras = Collections.synchronizedMap(new LinkedHashMap<>());

    private CarData() { }

    static void setSpeed(float kmh) {
        speedKmh = kmh;
        speedAt = SystemClock.elapsedRealtime();
    }

    /** Current speed in km/h, or NaN when no source delivered a value recently. */
    static float speed() {
        return SystemClock.elapsedRealtime() - speedAt < STALE_MS ? speedKmh : Float.NaN;
    }
}
