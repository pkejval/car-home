package cz.carhome;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Sends the Home key to Car Home on units where a system app outranks the chosen launcher, and
 * brings it back after sleep, or the navigation when that was in front.
 * It learns only which app is in front and reads no window content; off until the user enables it.
 */
public final class HomeKeyService extends AccessibilityService {
    /** Waking from sleep is no boot, and only a live process hears the screen come on. */
    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                beforeSleep = front;
                return;
            }
            Prefs.note(context, "wake", "rozsvícení");
            if (!Prefs.bootRetry(context)) return;
            Intent navigation = navigation(context, beforeSleep);
            if (navigation == null) BootReceiver.bringHome(context);
            else BootReceiver.bring(context, navigation);
        }
    };

    private String front;
    private String beforeSleep;

    /** How to bring that app back, when it is a navigation: one that opens map positions. */
    private static Intent navigation(Context context, String pkg) {
        if (pkg == null) return null;
        Intent map = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")).setPackage(pkg);
        if (context.getPackageManager().resolveActivity(map, 0) == null) return null;
        return context.getPackageManager().getLaunchIntentForPackage(pkg);
    }

    @Override public void onCreate() {
        super.onCreate();
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(wake, screen);
    }

    /** True while the system has the service bound, i.e. the user enabled it and it survived. */
    static volatile boolean connected;

    @Override protected void onServiceConnected() {
        connected = true;
    }

    @Override public void onDestroy() {
        connected = false;
        unregisterReceiver(wake);
        super.onDestroy();
    }

    @Override protected boolean onKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            Prefs.note(this, "key", KeyEvent.keyCodeToString(event.getKeyCode()));
        }
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        return true;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence pkg = event.getPackageName();
        // System bars and keyboards have no launcher entry and do not count as the app in front.
        if (pkg != null && !pkg.toString().equals(front)
                && getPackageManager().getLaunchIntentForPackage(pkg.toString()) != null) front = pkg.toString();
    }

    @Override public void onInterrupt() {
    }
}
