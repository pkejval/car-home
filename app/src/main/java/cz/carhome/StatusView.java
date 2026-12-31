package cz.carhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * The slim status line shows network strength and the vehicle supply voltage when available.
 * The listeners only run while the dashboard is visible.
 */
final class StatusView extends View {
    private static final int ON = 0xFFD5D8DE, OFF = 0xFF3A3C44;
    private static final float H = 40f;
    private static final String QF_VOLTAGE_CHANGED = "com.qf.action.update_battery_power";
    private static final String QF_VOLTAGE_PROPERTY = "sys.qf.update_battery_power";

    private final float u;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private float batteryVolts = Float.NaN;
    private float qfVolts = Float.NaN;
    private boolean voltageReceiverRegistered;
    private boolean voltageReadPending;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final ConnectivityManager manager;
    private volatile boolean wifi, cellular, online;
    private volatile float strength = 1f;           // 0..1; 1 when the system does not say
    private boolean registered;

    private final BroadcastReceiver voltageReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            readQfVoltage();
        }
    };

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
            online = true;
            wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
            strength = 1f;
            if (Build.VERSION.SDK_INT >= 29 && caps.getSignalStrength() != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) {
                int dbm = caps.getSignalStrength();
                strength = wifi ? clamp((dbm + 90) / 40f) : clamp((dbm + 120) / 50f);
            }
            invalidate();
        }

        @Override public void onLost(Network network) {
            online = false;
            invalidate();
        }
    };

    StatusView(Context context, float u) {
        super(context);
        this.u = u;
        this.context = context;
        manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        text.setTextSize(28f);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    void start() {
        if (!voltageReceiverRegistered) {
            IntentFilter filter = new IntentFilter(QF_VOLTAGE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(voltageReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(voltageReceiver, filter);
            }
            voltageReceiverRegistered = true;
            readQfVoltage();
        }
        if (registered) return;
        try {
            manager.registerDefaultNetworkCallback(callback, main);
            registered = true;
        } catch (RuntimeException e) {
            // No connectivity service rights; the icon simply stays "offline".
        }
    }

    void stop() {
        if (voltageReceiverRegistered) {
            context.unregisterReceiver(voltageReceiver);
            voltageReceiverRegistered = false;
        }
        if (!registered) return;
        manager.unregisterNetworkCallback(callback);
        registered = false;
    }

    private void readQfVoltage() {
        if (voltageReadPending) return;
        voltageReadPending = true;
        new Thread(() -> {
            float volts = readQfVoltageProperty();
            main.post(() -> {
                voltageReadPending = false;
                if (!voltageReceiverRegistered) return;
                qfVolts = volts;
                invalidate();
            });
        }, "supply-voltage").start();
    }

    /** QF exposes the supply voltage in tenths of a volt, outside the Android battery API. */
    private static float readQfVoltageProperty() {
        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/getprop", QF_VOLTAGE_PROPERTY).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String value = reader.readLine();
                if (value == null || value.isEmpty()) return Float.NaN;
                int tenths = Integer.parseInt(value.trim());
                return tenths >= 80 && tenths <= 170 ? tenths / 10f : Float.NaN;
            }
        } catch (IOException | NumberFormatException | SecurityException e) {
            return Float.NaN;
        } finally {
            if (process != null) process.destroy();
        }
    }

    /**
     * Once a second: some units report the supply voltage as a "battery". Only a plausible 12 V
     * system value counts; a CAN reader, once there is one, overrides it through CarData.voltage.
     */
    void refresh() {
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int mv = battery == null ? 0 : battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        batteryVolts = mv >= 8000 && mv <= 17000 ? mv / 1000f : Float.NaN;
        invalidate();
    }

    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    @Override protected void onDraw(Canvas c) {
        c.scale(u, u);
        float width = getWidth() / u;
        float v = CarData.voltage;
        if (Float.isNaN(v)) v = qfVolts;
        if (Float.isNaN(v)) v = batteryVolts;
        String volts = Float.isNaN(v) ? null : String.format(java.util.Locale.ROOT, "%.1f V", v);
        float total = 46f + (volts == null ? 0f : 24f + text.measureText(volts));
        float x = width - total;                       // right-aligned in the clock column

        if (volts != null) {                           // the voltage is always the leftmost item
            text.setColor(ON);
            c.drawText(volts, x, H / 2f + 10f, text);
            x += text.measureText(volts) + 24f;
        }
        icon(c, x);
    }

    /** Wi-Fi fan or mobile-signal bars, lit by strength; all dark while offline. */
    private void icon(Canvas c, float x) {
        float f = online ? strength : 0f;
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (cellular && !wifi) {
            int lit = online ? Math.max(1, Math.round(f * 4)) : 0;
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                paint.setColor(i < lit ? ON : OFF);
                float h = 10f + i * 7f;
                c.drawRoundRect(x + 4 + i * 10f, H - 4 - h, x + 4 + i * 10f + 7f, H - 4, 2f, 2f, paint);
            }
            return;
        }
        int lit = online ? Math.max(1, Math.round(f * 3)) : 0;
        float cx = x + 23f, cy = H - 6f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4.5f);
        for (int i = 1; i <= 3; i++) {
            paint.setColor(i <= lit ? ON : OFF);
            float r = i * 9f;
            arc.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(arc, -135f, 90f, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(online ? ON : OFF);
        c.drawCircle(cx, cy, 3.5f, paint);
    }
}
