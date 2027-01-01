package cz.carhome;

import android.os.SystemClock;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Live vehicle values shown on the dashboard.
 */
final class CarData {
    private static final long STALE_MS = 5_000;
    private static final long VEHICLE_STALE_MS = 2_500;
    private static final SpeedCalibration speedCalibration = new SpeedCalibration();

    private static float gpsKmh = Float.NaN;
    private static long gpsAt;
    private static boolean gpsReliable;
    private static float vehicleKmh = Float.NaN;
    private static long vehicleAt;

    /** The car's last shared record, as received, for working out what else it carries. */
    static volatile byte[] vehicleRecord;

    /** Headlights on, as the unit reports them; the screen dims. */
    static volatile boolean headlights;

    /** Battery voltage in volts, NaN until a CAN reader supplies it; the status line shows it then. */
    static volatile float voltage = Float.NaN;

    /** Additional readings in display order, e.g. "Chladivo" to "88 °C". */
    static final Map<String, String> extras = Collections.synchronizedMap(new LinkedHashMap<>());

    private CarData() { }

    static synchronized float setGpsSpeed(float displayKmh, float rawKmh, long at, boolean reliable) {
        if (at <= gpsAt) return speedCalibration.factor();
        gpsKmh = displayKmh;
        gpsAt = at;
        gpsReliable = reliable;
        speedCalibration.observe(rawKmh, at, vehicleKmh, vehicleAt);
        return speedCalibration.factor();
    }

    static synchronized void setVehicleSpeed(float kmh, long at) {
        vehicleKmh = kmh;
        vehicleAt = at;
    }

    static synchronized void clearVehicleSpeed() {
        vehicleKmh = Float.NaN;
        vehicleAt = 0;
    }

    static synchronized void restoreSpeedFactor(float factor) {
        if (Float.isNaN(speedCalibration.factor())) speedCalibration.restore(factor);
    }

    static synchronized float rawVehicleSpeed() {
        return SystemClock.elapsedRealtime() - vehicleAt < VEHICLE_STALE_MS ? vehicleKmh : Float.NaN;
    }

    static synchronized float vehicleSpeedCorrectionPercent() {
        return (speedCalibration.factor() - 1f) * 100f;
    }

    /**
     * Vehicle speed leads (precise and smooth), scaled by what GPS has taught us, because the car's figure
     * reads high. Until that scale is learned GPS is shown, and the raw vehicle figure only without GPS.
     */
    static synchronized float speed() {
        long now = SystemClock.elapsedRealtime();
        float vehicle = now - vehicleAt < VEHICLE_STALE_MS ? vehicleKmh : Float.NaN;
        float corrected = speedCalibration.corrected(vehicle);
        if (!Float.isNaN(corrected)) return corrected;
        float gps = now - gpsAt < STALE_MS ? gpsKmh : Float.NaN;
        if (Float.isNaN(vehicle) || (gpsReliable && !Float.isNaN(gps))) return gps;
        return vehicle;
    }
}
