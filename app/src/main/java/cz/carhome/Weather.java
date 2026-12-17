package cz.carhome;

import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Current weather from Open-Meteo (no API key), refreshed every 15 minutes while the dashboard is visible. */
final class Weather {
    static final class Now {
        final int temp;
        final WeatherIcon.Kind kind;
        final boolean day;
        final String text;
        Now(int temp, WeatherIcon.Kind kind, boolean day, String text) {
            this.temp = temp; this.kind = kind; this.day = day; this.text = text;
        }
    }

    private static final long PERIOD_MS = 15 * 60_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Now now;
    private static Context app;
    private static Runnable onChange;
    private static long fetchedAt = -PERIOD_MS;
    private static boolean running;

    private static final Runnable POLL = new Runnable() {
        @Override public void run() {
            if (!running) return;
            fetchedAt = SystemClock.elapsedRealtime();
            new Thread(Weather::fetch, "weather").start();
            MAIN.postDelayed(this, PERIOD_MS);
        }
    };

    private Weather() { }

    static Now now() { return now; }

    /** Main thread only. Coming back to the dashboard does not refetch fresh data. */
    static void start(Context context, Runnable change) {
        app = context.getApplicationContext();
        onChange = change;
        running = true;
        MAIN.removeCallbacks(POLL);
        MAIN.postDelayed(POLL, Math.max(0, fetchedAt + PERIOD_MS - SystemClock.elapsedRealtime()));
    }

    static void stop() {
        running = false;
        onChange = null;
        MAIN.removeCallbacks(POLL);
    }

    private static void fetch() {
        Location fix = Gps.last();
        double[] where = fix != null ? new double[]{fix.getLatitude(), fix.getLongitude()} : Prefs.location(app);
        String url = String.format(Locale.ROOT,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,weather_code,is_day&timezone=auto", where[0], where[1]);
        try {
            JSONObject current = new JSONObject(read(url)).getJSONObject("current");
            int code = current.getInt("weather_code");
            boolean day = current.getInt("is_day") == 1;
            now = new Now((int) Math.round(current.getDouble("temperature_2m")), kind(code), day, text(code));
            MAIN.post(() -> { if (onChange != null) onChange.run(); });
        } catch (Exception e) {
            // Keep showing the previous value; the next poll tries again.
            Log.w(BootReceiver.TAG, "Weather failed: " + e.getMessage());
        }
    }

    static String read(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestProperty("User-Agent", "car-home");   // Nominatim insists on one
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    // WMO weather interpretation codes.
    private static WeatherIcon.Kind kind(int code) {
        if (code == 0) return WeatherIcon.Kind.CLEAR;
        if (code <= 2) return WeatherIcon.Kind.PARTLY;
        if (code == 3) return WeatherIcon.Kind.CLOUDY;
        if (code <= 48) return WeatherIcon.Kind.FOG;
        if (code <= 57) return WeatherIcon.Kind.DRIZZLE;
        if (code <= 67 || (code >= 80 && code <= 82)) return WeatherIcon.Kind.RAIN;
        if (code <= 77 || code == 85 || code == 86) return WeatherIcon.Kind.SNOW;
        return WeatherIcon.Kind.STORM;
    }

    private static String text(int code) {
        if (code == 0) return "Jasno";
        if (code <= 2) return "Polojasno";
        if (code == 3) return "Zataženo";
        if (code <= 48) return "Mlha";
        if (code <= 57) return "Mrholení";
        if (code <= 67) return "Déšť";
        if (code <= 77) return "Sněžení";
        if (code <= 82) return "Přeháňky";
        if (code <= 86) return "Sněhové přeháňky";
        return "Bouřka";
    }
}
