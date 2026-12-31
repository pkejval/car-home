package cz.carhome;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * The K706 tuner, driven through the vendor's MCU service as the built-in FM app does it. The service and
 * its listener exist only on the unit, hence reflection. Main thread only.
 */
final class QfRadio {
    static final String VENDOR_PACKAGE = "com.android.fmradio.ext";
    private static final int CMD_TUNER = 0xA0;
    private static final int PRESETS = 6;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Object manager;
    private static Method send;
    private static Context app;

    /** Frequency in hundredths of MHz (9340 = 93.40 MHz), 0 until the tuner reports or is told one. */
    static int frequency;
    static final int[] presets = new int[PRESETS];
    static String name = "";
    /** RDS radio text: most stations put the song playing there. */
    static String text = "";
    static boolean stereo;
    static boolean searching;
    /** Why the tuner is unreachable, or what last arrived from it; for the screen's status line. */
    static String status = "";
    static Runnable onChange;

    private QfRadio() { }

    static boolean available(Context c) { return c.getSystemService("mcu_service") != null; }

    /** Registers for tuner reports once per process; false when this unit has no reachable MCU service. */
    static boolean connect(Context c) {
        if (manager != null) return true;
        app = c.getApplicationContext();
        frequency = Prefs.radioFrequency(app);
        name = Prefs.stationName(app, frequency);
        Object service = app.getSystemService("mcu_service");
        if (service == null) {
            status = "Služba tuneru v jednotce není dostupná";
            return false;
        }
        try {
            send = service.getClass().getMethod("RPC_SendMcuMsgData", byte.class, byte[].class, int.class);
            Class<?> listener = Class.forName("android.qf.mcu.McuListener");
            Object proxy = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener},
                    (self, method, args) -> {
                        switch (method.getName()) {
                            case "onMcuInfoChanged":
                                byte[] data = (byte[]) args[0];
                                if (data != null) {
                                    byte[] copy = data.clone();
                                    MAIN.post(() -> receive(copy));
                                }
                                return null;
                            case "equals": return self == args[0];
                            case "hashCode": return System.identityHashCode(self);
                            case "toString": return "CarHomeRadio";
                            default: return null;
                        }
                    });
            service.getClass().getMethod("RPC_RequestMcuInfoChangedListener", listener).invoke(service, proxy);
            announce();
            manager = service;
            status = "Připojeno, čekám na data z tuneru";
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
            status = "Tuner nelze připojit: " + cause;
            Log.w(BootReceiver.TAG, status);
            return false;
        }
    }

    /** The vendor SDK names its package to the service before using it (transaction 1001). */
    @SuppressWarnings("PrivateApi")
    private static void announce() {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "mcu_service");
            if (binder == null) return;
            data.writeInterfaceToken(binder.getInterfaceDescriptor());
            data.writeString(app.getPackageName());
            binder.transact(1001, data, reply, 0);
        } catch (ReflectiveOperationException | android.os.RemoteException | RuntimeException e) {
            Log.w(BootReceiver.TAG, "Tuner announce failed: " + e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    static void tune(int hundredths) {
        if (!command(0x00, hundredths >> 8, hundredths)) return;
        show(hundredths);
        changed();
    }

    static void seek(boolean up) { command(up ? 0x02 : 0x01, 0, 0); }

    private static boolean command(int what, int a, int b) {
        if (manager == null) return false;
        byte[] payload = {(byte) what, (byte) a, (byte) b};
        try {
            send.invoke(manager, (byte) CMD_TUNER, payload, payload.length);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
            status = "Povel tuneru selhal: " + cause;
            changed();
            return false;
        }
    }

    /** Reports start with their type byte; the MCU sends many others, which are ignored. */
    private static void receive(byte[] d) {
        if (d.length < 2) return;
        switch (d[0] & 0xff) {
            case 0xB0: // flags: bit 0 auto-scan, bit 3 seek, bit 4 stereo
                searching = (d[1] & 0x09) != 0;
                stereo = (d[1] & 0x10) != 0;
                break;
            case 0xB1: // band, preset index, current frequency, then six presets, all big-endian
                if (d.length < 5 + 2 * PRESETS) return;
                int now = word(d, 3);
                if (now != frequency) show(now);
                for (int i = 0; i < PRESETS; i++) presets[i] = word(d, 5 + 2 * i);
                break;
            case 0xB6: // RDS station name, eight characters
                if (d.length < 9) return;
                String ps = clean(d, 8);
                if (ps.isEmpty() || searching) return;
                name = ps;
                Prefs.setStationName(app, frequency, ps);
                break;
            case 0xB7: // RDS radio text, followed by two bytes that are not part of it
                if (d.length < 4 || searching) return;
                text = clean(d, d.length - 3);
                break;
            default:
                return;
        }
        status = String.format("Poslední zpráva tuneru: %02X", d[0] & 0xff);
        changed();
    }

    private static void show(int hundredths) {
        frequency = hundredths;
        name = Prefs.stationName(app, hundredths);
        text = "";
        Prefs.setRadioFrequency(app, hundredths);
    }

    private static String clean(byte[] d, int length) {
        return new String(d, 1, length, StandardCharsets.UTF_8).replaceAll("\\p{Cntrl}+", " ").trim();
    }

    private static int word(byte[] d, int at) { return (d[at] & 0xff) << 8 | (d[at + 1] & 0xff); }

    private static void changed() {
        if (onChange != null) onChange.run();
    }
}
