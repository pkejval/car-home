package cz.carhome;

/** The 79-byte car-body record the K706 firmware shares. Only the speed's place in it is known. */
final class VehicleRecord {
    private VehicleRecord() { }

    /** Speed in km/h (big-endian at bytes 7 and 8), or -1 when this is no such record. */
    static int speed(byte[] data) {
        if (data == null || data.length != 79 || data[0] != 0x2e || data[1] != 0x02) return -1;
        int speed = (data[7] & 0xff) << 8 | (data[8] & 0xff);
        return speed <= 250 ? speed : -1;
    }

    static String hex(byte[] data) {
        StringBuilder out = new StringBuilder(data.length * 2);
        for (byte b : data) out.append(String.format("%02x", b & 0xff));
        return out.toString();
    }
}
