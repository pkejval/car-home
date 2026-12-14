package cz.carhome;

import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;

/** Small view helpers shared by the home screen and the app list. */
final class Ui {
    static final int YELLOW = StageView.YELLOW;
    static final int BLACK = 0xFF08080A;
    static final int CARD = 0xFF17181C;
    static final int MUTED = 0xFFB8BCC4;

    private Ui() { }

    static GradientDrawable flat(float radiusPx, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radiusPx);
        d.setColor(color);
        return d;
    }

    /** Hides the status and navigation bars; they return briefly on a swipe from the edge. */
    @SuppressWarnings("deprecation") // WindowInsetsController needs API 30; minSdk is 26
    static void hideSystemBars(android.app.Activity activity) {
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /** Quick shrink while pressed so every touch is visibly answered. */
    static void pressable(View view) {
        view.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start(); break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: v.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); break;
                default: break;
            }
            return false;
        });
    }
}
