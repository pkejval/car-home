package cz.carhome;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Sends the Home key to Car Home on units where a system app outranks the chosen launcher, and
 * brings it back after sleep.
 * It subscribes to no events and reads no window content; off until the user enables it.
 */
public final class HomeKeyService extends AccessibilityService {
    /** Waking from sleep is no boot, and only a live process hears the screen come on. */
    private final BroadcastReceiver wake = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            Prefs.note(context, "wake", "rozsvícení");
            if (Prefs.bootRetry(context)) BootReceiver.bringHome(context);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        registerReceiver(wake, new IntentFilter(Intent.ACTION_SCREEN_ON));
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
    }

    @Override public void onInterrupt() {
    }
}
