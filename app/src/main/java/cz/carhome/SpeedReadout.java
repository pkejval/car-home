package cz.carhome;

/** The number shown for the speed: calm enough to read at a glance. The ring stays continuous. */
final class SpeedReadout {
    /** The reading has to leave the shown number by this much, so x.5 does not flip back and forth. */
    private static final float BAND_KMH = 0.8f;
    private static final long STEP_HOLD_MS = 800, JUMP_HOLD_MS = 300;

    private int value = -1;
    private long changedAt;

    /** @param kmh the latest reading (not NaN) */
    int update(float kmh, long now) {
        int next = Math.round(kmh);
        if (value >= 0) {
            if (Math.abs(kmh - value) < BAND_KMH) return value;
            if (now - changedAt < (Math.abs(next - value) <= 1 ? STEP_HOLD_MS : JUMP_HOLD_MS)) return value;
        }
        value = next;
        changedAt = now;
        return value;
    }

    void reset() { value = -1; }
}
