package cz.carhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/** Brings the web administration and media tracking up after boot, and the dashboard back after a self-update. */
public final class BootReceiver extends BroadcastReceiver {
    static final String TAG = "CarHome";

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable pending;

    /** Puts the dashboard in front, and again later: the unit's radio or launcher starts after us and covers it. */
    static void bringHome(Context context) {
        Context app = context.getApplicationContext();
        bring(app, () -> startHome(app));
    }

    /** The same for another app: the navigation that was in front before sleep. */
    static void bring(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        bring(app, () -> app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    private static void bring(Context app, Runnable show) {
        cancelBringHome();
        show.run();
        if (!Prefs.bootRetry(app)) return;
        pending = show;
        for (long delay : new long[]{3_000, 8_000, 15_000}) HANDLER.postDelayed(pending, delay);
    }

    /** The driver touched the dashboard, so whatever they open next must stay in front. */
    static void cancelBringHome() {
        if (pending != null) HANDLER.removeCallbacks(pending);
        pending = null;
    }

    private static void startHome(Context context) {
        if (!MainActivity.visible) context.startActivity(new Intent(context, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void onReceive(Context context, Intent intent) {
        Prefs.note(context, "boot", String.valueOf(intent.getAction()).replace("android.intent.action.", ""));
        WebAdmin.start(context);
        MediaWatcher.start(context);
        Brightness.start(context);
        UpdateJob.schedule(context);
        // After boot the unit shows its own screen; Android 14 lets us in front only with the overlay right
        // or the accessibility service.
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) startHome(context.getApplicationContext());
        else bringHome(context);
    }
}
