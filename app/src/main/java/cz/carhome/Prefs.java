package cz.carhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Persistent settings: web PIN, pinned apps and the fallback weather location. */
final class Prefs {
    static final int MAX_PINS = 5;
    /** Offered on first start if installed: mapy.cz, Google Maps, YouTube Music, Spotify, Waze. */
    private static final String[] DEFAULT_PINS = {
            "cz.seznam.mapy", "com.google.android.apps.maps", "com.google.android.apps.youtube.music",
            "com.spotify.music", "com.waze"};

    private Prefs() { }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("car-home", Context.MODE_PRIVATE);
    }

    /** Six-digit PIN protecting the web administration; generated on first use. */
    static synchronized String pin(Context c) {
        String pin = sp(c).getString("pin", null);
        if (pin == null) {
            pin = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1_000_000));
            sp(c).edit().putString("pin", pin).apply();
        }
        return pin;
    }

    static synchronized List<String> pins(Context c) {
        String stored = sp(c).getString("pins", null);
        if (stored != null) return stored.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(stored.split("\n")));
        List<String> pins = new ArrayList<>();
        for (String pkg : DEFAULT_PINS) {
            if (pins.size() < MAX_PINS && c.getPackageManager().getLaunchIntentForPackage(pkg) != null) pins.add(pkg);
        }
        return pins;
    }

    /** @return false when the bar is full and the app could not be pinned. */
    static synchronized boolean togglePin(Context c, String pkg) {
        List<String> pins = pins(c);
        if (!pins.remove(pkg)) {
            if (pins.size() >= MAX_PINS) return false;
            pins.add(pkg);
        }
        sp(c).edit().putString("pins", String.join("\n", pins)).apply();
        return true;
    }

    static Brightness.Mode brightnessMode(Context c) {
        return Brightness.Mode.valueOf(sp(c).getString("brightnessMode", Brightness.Mode.AUTO.name()));
    }

    static void setBrightnessMode(Context c, Brightness.Mode mode) {
        sp(c).edit().putString("brightnessMode", mode.name()).apply();
    }

    /** Backlight in percent at full night; 15 % by default. */
    static int minBrightness(Context c) { return sp(c).getInt("minBrightness", 15); }

    static void setMinBrightness(Context c, int percent) {
        sp(c).edit().putInt("minBrightness", Math.max(2, Math.min(100, percent))).apply();
    }

    /** Weather location used until the first GPS fix: {lat, lon}. Defaults to Prague. */
    static double[] location(Context c) {
        return new double[]{
                Double.parseDouble(sp(c).getString("lat", "50.0755")),
                Double.parseDouble(sp(c).getString("lon", "14.4378"))};
    }

    static void setLocation(Context c, double lat, double lon) {
        sp(c).edit().putString("lat", Double.toString(lat)).putString("lon", Double.toString(lon)).apply();
    }
}
