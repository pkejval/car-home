package cz.carhome;

/** Off-device tests of the pure logic: javac these with the classes under test, then java -ea. */
public final class Tests {
    public static void main(String[] args) {
        calibration();
        vehicle();
        readout();
        System.out.println("OK");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** Fixes a second apart at a steady speed, each with a car reading taken at the same moment. */
    private static void drive(SpeedCalibration c, float gps, float car, int fixes, long from) {
        for (int i = 0; i < fixes; i++) c.observe(gps, from + i * 1000L, car, from + i * 1000L);
    }

    private static void calibration() {
        SpeedCalibration c = new SpeedCalibration();
        drive(c, 90f, 96f, 15, 1000);
        check(Float.isNaN(c.factor()), "fourteen steady pairs are not enough");
        drive(c, 90f, 96f, 1, 16000);
        check(Math.abs(c.factor() - 0.9375f) < 0.001f, "factor is GPS over car");
        check(Math.abs(c.corrected(96f) - 90f) < 0.01f, "correction applies the factor");

        SpeedCalibration slow = new SpeedCalibration();
        drive(slow, 15f, 16f, 40, 1000);
        check(Float.isNaN(slow.factor()), "nothing is learned below 20 km/h");

        SpeedCalibration wrong = new SpeedCalibration();
        wrong.restore(2f);
        check(Float.isNaN(wrong.factor()), "an implausible saved factor is refused");
    }

    private static void readout() {
        SpeedReadout r = new SpeedReadout();
        check(r.update(49.4f, 0) == 49, "first reading");
        check(r.update(49.6f, 2000) == 49, "no flipping around a half");
        check(r.update(49.9f, 3000) == 50, "a real change shows");
        check(r.update(48.9f, 3500) == 50, "one step waits");
        check(r.update(48.9f, 3900) == 49, "then shows");
        check(r.update(60f, 4300) == 60, "a jump is not held back long");
        r.reset();
        check(r.update(30f, 4301) == 30, "after a gap");
    }

    private static void vehicle() {
        byte[] record = new byte[79];
        record[0] = 0x2e;
        record[1] = 0x02;
        record[8] = 90;
        check(VehicleRecord.speed(record) == 90, "speed");
        record[7] = 1;
        check(VehicleRecord.speed(record) == -1, "an impossible speed");
        check(VehicleRecord.speed(new byte[5]) == -1 && VehicleRecord.speed(null) == -1, "not a record");
    }
}
