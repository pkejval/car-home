package cz.carhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** Brings the web administration and media tracking up after boot, and the dashboard back after a self-update. */
public final class BootReceiver extends BroadcastReceiver {
    static final String TAG = "CarHome";

    private static void startHome(Context context) {
        if (!MainActivity.visible) context.startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void onReceive(Context context, Intent intent) {
        WebAdmin.start(context);
        MediaWatcher.start(context);
        Brightness.start(context);
        UpdateJob.schedule(context);
        // After boot the unit shows its own launcher; Android 14 lets us in front only with the overlay right.
        Context app = context.getApplicationContext();
        startHome(app);
        // The unit's own launcher often starts a few seconds later and covers us; take the screen back.
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()) && Prefs.bootRetry(app)) {
            Handler handler = new Handler(Looper.getMainLooper());
            handler.postDelayed(() -> startHome(app), 6_000);
            handler.postDelayed(() -> startHome(app), 15_000);
        }
    }
}
