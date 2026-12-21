package cz.carhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Brings the web administration and media tracking up after boot, and the dashboard back after a self-update. */
public final class BootReceiver extends BroadcastReceiver {
    static final String TAG = "CarHome";

    @Override public void onReceive(Context context, Intent intent) {
        WebAdmin.start(context);
        MediaWatcher.start(context);
        Brightness.start(context);
        UpdateJob.schedule(context);
        // After boot the unit shows its own launcher; Android 14 lets us in front only with the overlay right.
        context.startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
