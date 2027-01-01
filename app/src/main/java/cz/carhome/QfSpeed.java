package cz.carhome;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;

/** Receives the vehicle speed published by the K706 firmware. */
final class QfSpeed extends BroadcastReceiver {
    private static final String ACTION = "com.qf.vehicle.action.DATA_SHARE";
    private static final String EXTRA = "extra_DATA_SHARE";
    private static final String JUKE = "[Nissan] - [Juke] - [10-14]";
    private final Runnable onSpeed;
    private boolean registered;

    /** @param onSpeed run on the main thread after each new vehicle reading */
    QfSpeed(Runnable onSpeed) { this.onSpeed = onSpeed; }

    void start(Context context) {
        String profile = Settings.System.getString(context.getContentResolver(), "can_current_car_mode");
        if (registered || !JUKE.equals(profile)) return;
        CarData.restoreSpeedFactor(Prefs.vehicleSpeedFactor(context));
        IntentFilter filter = new IntentFilter(ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(this, filter, Manifest.permission.WRITE_SECURE_SETTINGS,
                    null, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(this, filter, Manifest.permission.WRITE_SECURE_SETTINGS, null);
        }
        registered = true;
    }

    void stop(Context context) {
        if (!registered) return;
        context.unregisterReceiver(this);
        registered = false;
        CarData.clearVehicleSpeed();
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!registered || !ACTION.equals(intent.getAction())) return;
        if (Settings.System.getInt(context.getContentResolver(), "KeyGotSpeedDataFromCanbox", 0) == 0) return;
        if (Settings.System.getInt(context.getContentResolver(), "KeyGotSpeedDataFromOdb", 0) != 0) return;
        byte[] record = intent.getByteArrayExtra(EXTRA);
        int kmh = VehicleRecord.speed(record);
        if (kmh < 0) return;
        CarData.vehicleRecord = record;
        CarData.setVehicleSpeed(kmh, SystemClock.elapsedRealtime());
        onSpeed.run();
    }
}
