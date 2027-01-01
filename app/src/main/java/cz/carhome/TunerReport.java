package cz.carhome;

/** Decodes the MCU's tuner reports. Plain Java, so it is tested off the unit. */
final class TunerReport {
    static final int FLAGS = 0xB0, BAND = 0xB1, RDS = 0xB3, NAME = 0xB6, TEXT = 0xB7;
    static final int PRESETS = 6;

    private TunerReport() { }

    /** The MCU reports the whole car; the tuner's types are B0 to B8. */
    static boolean isTuner(byte[] d) {
        return d != null && d.length >= 2 && (d[0] & 0xff) >= 0xB0 && (d[0] & 0xff) <= 0xB8;
    }

    static boolean searching(byte[] d) { return (d[1] & 0x09) != 0; }   // auto-scan or seek

    static boolean stereo(byte[] d) { return (d[1] & 0x10) != 0; }

    /** Whether the tuner follows a station to its alternative frequencies. */
    static boolean alternativeFrequencies(byte[] d) { return (d[1] & 0x01) != 0; }

    /** Current frequency and the six presets in hundredths of MHz, or null when the report is too short. */
    static int[] band(byte[] d) {
        if (d.length < 5 + 2 * PRESETS) return null;
        int[] out = new int[1 + PRESETS];
        out[0] = word(d, 3);
        for (int i = 0; i < PRESETS; i++) out[1 + i] = word(d, 5 + 2 * i);
        return out;
    }

    /** RDS station name, eight characters; empty when there is none. */
    static String name(byte[] d) { return d.length < 9 ? "" : clean(d, 8); }

    /** RDS radio text; the report ends with two bytes that are not part of it. */
    static String text(byte[] d) { return d.length < 4 ? "" : clean(d, d.length - 3); }

    private static String clean(byte[] d, int length) {
        return new String(d, 1, length, java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\p{Cntrl}+", " ").trim();
    }

    private static int word(byte[] d, int at) { return (d[at] & 0xff) << 8 | (d[at + 1] & 0xff); }
}
