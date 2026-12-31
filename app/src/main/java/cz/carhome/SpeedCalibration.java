package cz.carhome;

import java.util.Arrays;

/** Learns the scale of vehicle speed from steady, reliable GPS fixes. */
final class SpeedCalibration {
    private static final int SAMPLE_COUNT = 15;
    private static final long MAX_SAMPLE_SKEW_MS = 750;
    private final float[] ratios = new float[SAMPLE_COUNT];
    private int next;
    private int count;
    private long previousAt;
    private long pairedVehicleAt;
    private float previousGps = Float.NaN;
    private float factor = Float.NaN;

    void restore(float savedFactor) {
        if (supportedFactor(savedFactor)) factor = savedFactor;
    }

    float factor() { return factor; }

    void observe(float gpsKmh, long gpsAt, float vehicleKmh, long vehicleAt) {
        if (gpsAt <= previousAt) return;
        long interval = gpsAt - previousAt;
        boolean steady = interval >= 500 && interval <= 2_500
                && Math.abs(gpsKmh - previousGps) <= 2f * interval / 1_000f;
        previousGps = gpsKmh;
        previousAt = gpsAt;
        if (!steady || gpsKmh < 20f || vehicleKmh < 15f
                || vehicleAt <= pairedVehicleAt
                || Math.abs(gpsAt - vehicleAt) > MAX_SAMPLE_SKEW_MS) return;
        float ratio = gpsKmh / vehicleKmh;
        if (!supportedFactor(ratio)) return;
        pairedVehicleAt = vehicleAt;
        ratios[next] = ratio;
        next = (next + 1) % SAMPLE_COUNT;
        count = Math.min(count + 1, SAMPLE_COUNT);
        if (count < SAMPLE_COUNT) return;
        float[] sorted = ratios.clone();
        Arrays.sort(sorted);
        // A wide spread commonly means delayed, intermittent or inconsistent vehicle readings.
        if (sorted[11] - sorted[3] <= 0.06f) factor = sorted[SAMPLE_COUNT / 2];
    }

    float corrected(float vehicleKmh) {
        return vehicleKmh * factor;
    }

    private static boolean supportedFactor(float value) {
        return value >= 0.75f && value <= 1.25f;
    }
}
