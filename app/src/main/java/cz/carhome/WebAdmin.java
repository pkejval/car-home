package cz.carhome;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.location.Location;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Remote control over Wi-Fi: media keys, app launcher, location and self-update.
 * Everything under /api needs the PIN from the app drawer in the X-Pin header.
 */
public final class WebAdmin {
    public static final int PORT = 8080;
    private static final int MAX_JSON_BYTES = 16 * 1024;
    private static final int MAX_FAILURES = 5;
    private static final long LOCKOUT_MS = 60_000;
    private static final String OK ="{\"ok\":true}";

    private static Context app;
    private static Thread thread;
    private static int failures;
    private static long lockedUntil;

    private WebAdmin() { }

    private static final class HttpError extends Exception {
        final int code;
        HttpError(int code, String message) { super(message); this.code = code; }
    }

    public static synchronized void start(Context context) {
        if (thread != null) return;
        app = context.getApplicationContext();
        thread = new Thread(WebAdmin::serve, "web-admin");
        thread.setDaemon(true);
        thread.start();
    }

    /** Addresses under which the administration is reachable, e.g. http://192.168.1.20:8080 */
    public static List<String> addresses() {
        List<String> result = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address) result.add("http://" + address.getHostAddress() + ":" + PORT);
                }
            }
        } catch (IOException ignored) {
            // No network yet.
        }
        return result;
    }

    private static void serve() {
        try (ServerSocket server = new ServerSocket(PORT)) {
            while (true) handle(server.accept());
        } catch (IOException e) {
            Log.e(BootReceiver.TAG, "Web server stopped: " + e.getMessage());
        } finally {
            synchronized (WebAdmin.class) { thread = null; }
        }
    }

    private static void handle(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(15_000);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            try {
                String request = readLine(in);
                String[] parts = request == null ? new String[0] : request.split(" ");
                if (parts.length < 2) return;
                Map<String, String> headers = new HashMap<>();
                for (String line; (line = readLine(in)) != null && !line.isEmpty(); ) {
                    int colon = line.indexOf(':');
                    if (colon > 0) headers.put(line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
                long length = headers.containsKey("content-length") ? Long.parseLong(headers.get("content-length")) : 0;
                String path = parts[1].split("\\?")[0];

                if (parts[0].equals("GET") && path.equals("/")) {
                    reply(out, 200, "text/html; charset=utf-8", asset("admin.html"));
                    return;
                }
                if (!path.startsWith("/api/")) throw new HttpError(404, "Nenalezeno");
                authorize(headers.get("x-pin"));
                reply(out, 200, "application/json; charset=utf-8", route(parts[0] + " " + path, in, length).getBytes(StandardCharsets.UTF_8));
            } catch (HttpError e) {
                reply(out, e.code, "application/json; charset=utf-8", error(e.getMessage()));
            } catch (Exception e) {
                Log.w(BootReceiver.TAG, "Request failed", e);
                reply(out, 500, "application/json; charset=utf-8", error("Chyba: " + e.getMessage()));
            }
        } catch (IOException ignored) {
            // Client went away.
        }
    }

    /** Constant-time PIN check with a lockout against guessing. */
    private static synchronized void authorize(String given) throws HttpError {
        long now = System.currentTimeMillis();
        if (now < lockedUntil) throw new HttpError(429, "Příliš mnoho pokusů, zkuste to za minutu");
        byte[] expected = Prefs.pin(app).getBytes(StandardCharsets.UTF_8);
        byte[] actual = (given == null ? "" : given).getBytes(StandardCharsets.UTF_8);
        if (MessageDigest.isEqual(expected, actual)) {
            failures = 0;
            return;
        }
        if (++failures >= MAX_FAILURES) {
            failures = 0;
            lockedUntil = now + LOCKOUT_MS;
        }
        throw new HttpError(401, "Špatný PIN");
    }

    private static String route(String route, InputStream in, long length) throws Exception {
        switch (route) {
            case "GET /api/state":
                return state().toString();
            case "GET /api/apps":
                return apps().toString();
            case "POST /api/media":
                switch (json(in, length).optString("action")) {
                    case "play_pause": MediaWatcher.playPause(); break;
                    case "next": MediaWatcher.next(); break;
                    case "previous": MediaWatcher.previous(); break;
                    default: throw new HttpError(400, "Neznámá akce");
                }
                return OK;
            case "POST /api/brightness": {
                JSONObject body = json(in, length);
                if (body.has("mode")) {
                    try {
                        Prefs.setBrightnessMode(app, Brightness.Mode.valueOf(body.getString("mode")));
                    } catch (IllegalArgumentException e) {
                        throw new HttpError(400, "Neznámý režim");
                    }
                }
                if (body.has("min")) Prefs.setMinBrightness(app, body.getInt("min"));
                Brightness.refresh();
                return OK;
            }
            case "POST /api/launch":
                if (!Apps.launch(app, json(in, length).optString("package"))) throw new HttpError(404, "Aplikace nenalezena");
                return OK;
            case "POST /api/location": {
                JSONObject body = json(in, length);
                double lat = body.getDouble("lat"), lon = body.getDouble("lon");
                if (!(lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180)) throw new HttpError(400, "Neplatná poloha");
                Prefs.setLocation(app, lat, lon);
                return OK;
            }
            case "POST /api/update":
                if (!Updater.canInstall(app)) throw new HttpError(409, "Povolte instalaci neznámých aplikací pro Car Home");
                new Thread(() -> {
                    try { Updater.installLatestRelease(app); } catch (IOException | JSONException ignored) { /* status is set */ }
                }, "update").start();
                return OK;
            case "POST /api/install":
                if (!Updater.canInstall(app)) throw new HttpError(409, "Povolte instalaci neznámých aplikací pro Car Home");
                if (length <= 0) throw new HttpError(411, "Chybí délka APK");
                if (length > Updater.MAX_APK_BYTES) throw new HttpError(413, "APK je příliš velké");
                Updater.install(app, new Bounded(in, length), length);
                return OK;
            default:
                throw new HttpError(404, "Nenalezeno");
        }
    }

    private static JSONObject state() throws JSONException, android.content.pm.PackageManager.NameNotFoundException {
        JSONObject state = new JSONObject();
        PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
        state.put("version", info.versionName);
        float speed = CarData.speed();
        state.put("speed", Float.isNaN(speed) ? JSONObject.NULL : Math.round(speed));
        JSONObject extras = new JSONObject();
        synchronized (CarData.extras) {
            for (Map.Entry<String, String> e : CarData.extras.entrySet()) extras.put(e.getKey(), e.getValue());
        }
        state.put("extras", extras);
        MediaWatcher.Info media = MediaWatcher.info();
        state.put("media", new JSONObject().put("access", media.access).put("playing", media.playing)
                .put("app", media.app == null ? JSONObject.NULL : media.app)
                .put("title", media.title == null ? JSONObject.NULL : media.title)
                .put("artist", media.artist == null ? JSONObject.NULL : media.artist));
        Weather.Now now = Weather.now();
        state.put("weather", now == null ? JSONObject.NULL : new JSONObject().put("temp", now.temp).put("text", now.text));
        Location fix = Gps.last();
        double[] where = fix != null ? new double[]{fix.getLatitude(), fix.getLongitude()} : Prefs.location(app);
        state.put("location", new JSONObject().put("lat", where[0]).put("lon", where[1]).put("gps", fix != null));
        state.put("brightness", new JSONObject().put("mode", Prefs.brightnessMode(app).name())
                .put("min", Prefs.minBrightness(app)).put("percent", Brightness.percent())
                .put("system", Brightness.canWriteSystem(app)));
        state.put("update", Updater.status());
        return state;
    }

    private static JSONArray apps() throws JSONException {
        JSONArray result = new JSONArray();
        for (ResolveInfo r : Apps.list(app)) {
            result.put(new JSONObject().put("package", r.activityInfo.packageName)
                    .put("label", r.loadLabel(app.getPackageManager()).toString()));
        }
        return result;
    }

    private static JSONObject json(InputStream in, long length) throws IOException, JSONException, HttpError {
        if (length > MAX_JSON_BYTES) throw new HttpError(413, "Požadavek je příliš velký");
        byte[] body = new byte[(int) length];
        for (int read = 0, n; read < body.length; read += n) {
            if ((n = in.read(body, read, body.length - read)) == -1) throw new IOException("Neúplný požadavek");
        }
        return new JSONObject(new String(body, StandardCharsets.UTF_8));
    }

    private static byte[] asset(String name) throws IOException {
        try (InputStream in = app.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private static byte[] error(String message) {
        try {
            return new JSONObject().put("error", message).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            return "{}".getBytes(StandardCharsets.UTF_8);
        }
    }

    private static void reply(OutputStream out, int code, String type, String body) throws IOException {
        reply(out, code, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void reply(OutputStream out, int code, String type, byte[] body) throws IOException {
        out.write(("HTTP/1.1 " + code + " X\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    /** One header line without the line break; null at end of stream. */
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int b; (b = in.read()) != -1; ) {
            if (b == '\n') return line.toString("UTF-8").trim();
            if (line.size() > 8192) throw new IOException("Hlavička je příliš dlouhá");
            line.write(b);
        }
        return line.size() == 0 ? null : line.toString("UTF-8").trim();
    }

    /** Exposes exactly {@code limit} bytes of the socket, so the installer sees end of file at the APK's end. */
    private static final class Bounded extends InputStream {
        private final InputStream in;
        private long left;
        Bounded(InputStream in, long limit) { this.in = in; this.left = limit; }
        @Override public int read() throws IOException {
            if (left <= 0) return -1;
            int b = in.read();
            if (b >= 0) left--;
            return b;
        }
        @Override public int read(byte[] buffer, int offset, int count) throws IOException {
            if (left <= 0) return -1;
            int n = in.read(buffer, offset, (int) Math.min(count, left));
            if (n > 0) left -= n;
            return n;
        }
    }
}
