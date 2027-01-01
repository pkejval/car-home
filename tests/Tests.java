package cz.carhome;

/** Off-device tests of the pure logic: javac these with the classes under test, then java -ea. */
public final class Tests {
    public static void main(String[] args) {
        calibration();
        tuner();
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

    private static void tuner() {
        check(TunerReport.isTuner(new byte[]{(byte) 0xB1, 0}), "band report");
        check(!TunerReport.isTuner(new byte[]{0x22, 0}), "the car's other reports are left out");
        check(!TunerReport.isTuner(new byte[]{(byte) 0xB1}), "a bare type byte");
        byte[] flags = {(byte) 0xB0, 0x18};
        check(TunerReport.searching(flags) && TunerReport.stereo(flags), "flags");
        check(TunerReport.alternativeFrequencies(new byte[]{(byte) 0xB3, 1}), "AF on");
        byte[] band = new byte[17];
        band[0] = (byte) 0xB1;
        band[3] = 0x24;
        band[4] = 0x7c;
        band[15] = 0x27;
        band[16] = (byte) 0x88;
        int[] decoded = TunerReport.band(band);
        check(decoded[0] == 9340 && decoded[6] == 10120, "frequency and last preset");
        check(TunerReport.band(new byte[10]) == null, "a short band report");
        byte[] name = "?IMPULS  ".getBytes();
        check(TunerReport.name(name).equals("IMPULS"), "station name");
        check(TunerReport.text("?Song\u0000\u0000".getBytes()).equals("Song"), "radio text without the trailer");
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
