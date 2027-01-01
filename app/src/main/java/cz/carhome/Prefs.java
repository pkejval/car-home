package cz.carhome;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import android.text.TextUtils;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Persistent settings: pinned apps and the fallback weather location. */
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

    /** Moves a pinned app one place up (-1) or down (+1); does nothing at the ends. */
    static synchronized void movePin(Context c, String pkg, int delta) {
        List<String> pins = pins(c);
        int from = pins.indexOf(pkg), to = from + delta;
        if (from < 0 || to < 0 || to >= pins.size()) return;
        pins.add(to, pins.remove(from));
        sp(c).edit().putString("pins", String.join("\n", pins)).apply();
    }

    static Brightness.Mode brightnessMode(Context c) {
        return Brightness.Mode.valueOf(sp(c).getString("brightnessMode", Brightness.Mode.AUTO.name()));
    }

    static void setBrightnessMode(Context c, Brightness.Mode mode) {
        sp(c).edit().putString("brightnessMode", mode.name()).apply();
    }

    /** After boot, take the screen back from the unit's own launcher (6 and 15 s); off so navigation is never pushed aside. */
    /** What the unit last sent us, shown in the drawer: there is no other way to see it without ADB. */
    static void note(Context c, String event, String detail) {
        String time = new SimpleDateFormat("d.M. HH:mm:ss", Locale.ROOT).format(new Date());
        sp(c).edit().putString("note." + event, time + " " + detail).apply();
    }

    static String noted(Context c, String event) { return sp(c).getString("note." + event, "nikdy"); }

    static boolean radioAlternatives(Context c) { return sp(c).getBoolean("radioAlternatives", true); }

    static void setRadioAlternatives(Context c, boolean on) { sp(c).edit().putBoolean("radioAlternatives", on).apply(); }

    static int radioFrequency(Context c) { return sp(c).getInt("radioFrequency", 0); }

    static void setRadioFrequency(Context c, int hundredths) { sp(c).edit().putInt("radioFrequency", hundredths).apply(); }

    /** RDS names heard so far, so presets can show them before the tuner visits them again. */
    static String stationName(Context c, int hundredths) { return sp(c).getString("station." + hundredths, ""); }

    static void setStationName(Context c, int hundredths, String name) {
        sp(c).edit().putString("station." + hundredths, name).apply();
    }

    /** Frequencies the driver saved, lowest first. */
    static List<Integer> favouriteStations(Context c) {
        List<Integer> list = new ArrayList<>();
        for (String f : sp(c).getString("favourites", "").split(",")) {
            if (!f.isEmpty()) list.add(Integer.parseInt(f));
        }
        return list;
    }

    static void toggleFavouriteStation(Context c, int hundredths) {
        List<Integer> list = favouriteStations(c);
        if (!list.remove(Integer.valueOf(hundredths))) list.add(hundredths);
        Collections.sort(list);
        sp(c).edit().putString("favourites", TextUtils.join(",", list)).apply();
    }

    static boolean bootRetry(Context c) { return sp(c).getBoolean("bootRetry", true); }

    static void setBootRetry(Context c, boolean on) { sp(c).edit().putBoolean("bootRetry", on).apply(); }

    static float vehicleSpeedFactor(Context c) {
        return sp(c).getFloat("qfJukeSpeedFactor", Float.NaN);
    }

    static void saveVehicleSpeedFactor(Context c, float factor) {
        SharedPreferences prefs = sp(c);
        float saved = prefs.getFloat("qfJukeSpeedFactor", Float.NaN);
        if (Float.isNaN(saved) || Math.abs(saved - factor) >= 0.003f) {
            prefs.edit().putFloat("qfJukeSpeedFactor", factor).apply();
        }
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
