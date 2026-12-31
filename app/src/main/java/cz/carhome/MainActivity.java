package cz.carhome;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.List;

/**
 * Home screen laid out for 1280x720: dock left, speed and media centre, clock and weather
 * right. While another app is in front everything heavy is released.
 */
public final class MainActivity extends Activity {
    private static final int YELLOW = Ui.YELLOW, BLACK = Ui.BLACK, CARD = Ui.CARD, MUTED = Ui.MUTED;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final QfSpeed qfSpeed = new QfSpeed(this::showSpeed);
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            speed.setSpeed(CarData.speed());
            updateDriving();
            status.refresh();
            updateProgress();
            handler.postDelayed(this, 1000);
        }
    };

    /** True between onStart and onStop; lets the boot retries know whether the unit's own launcher took over. */
    static volatile boolean visible;

    private float u;
    private StageView stage;
    private SpeedView speed;
    private LinearLayout dock;
    private int podSize = 92, podGap = 14;
    private View mediaStrip;
    private TextView mediaTitle, weatherTemp, weatherText;
    private WeatherIcon weatherIcon;
    private StatusView status;
    private boolean driving;
    private IconButton playButton;
    private View dimmer;
    private float appliedBrightness = -1f;
    private boolean editing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        u = Math.min(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) / 720f;
        build();
        setContentView(stage);
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        hideSystemBars();
        WebAdmin.start(this);
        UpdateJob.schedule(this);
        MediaWatcher.start(this);
        MediaWatcher.setOnChange(this::updateMedia);
        Brightness.start(this);
        Brightness.setOnChange(this::applyBrightness);
        applyBrightness();
        qfSpeed.start(this);
        Gps.start(this);
        status.start();
        Gps.setOnFix(() -> { showSpeed(); updateTrip(); });
        Place.setOnChange(this::updateTrip);
        Weather.start(this, this::updateWeather);
        buildDock();
        updateMedia();
        updateWeather();
        updateTrip();
        tick.run();
    }

    /** Another app took the screen: drop the background bitmap, icons, cover art and sensors. */
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        BootReceiver.cancelBringHome();
        return super.dispatchTouchEvent(event);
    }

    @Override protected void onStop() {
        visible = false;
        handler.removeCallbacks(tick);
        Weather.stop();
        status.stop();
        qfSpeed.stop(this);
        Gps.setOnFix(null);
        Place.setOnChange(null);
        Gps.stop();
        MediaWatcher.setOnChange(null);
        Brightness.setOnChange(null);
        editing = false;
        dock.removeAllViews();
        stage.release();
        super.onStop();
        // Not just hidden but gone: the window, its views and the graphics caches behind it are what
        // keep a stopped launcher heavy. Coming back to Home rebuilds it in a fraction of a second.
        if (!isChangingConfigurations()) finish();
    }

    /** The unit may switch its night mode with the lights; this activity handles uiMode itself. */
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        Brightness.refresh();
    }

    /** Dims the dashboard itself and, without the system right, the window backlight. */
    private void applyBrightness() {
        float day = Brightness.day();
        float key = Brightness.percent() + (Brightness.canWriteSystem(this) ? 1000f : 0f);
        dimmer.setAlpha((1f - day) * 0.4f);
        if (key == appliedBrightness) return;
        appliedBrightness = key;
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Brightness.canWriteSystem(this)
                ? android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                : Math.max(0.02f, Brightness.percent() / 100f);
        getWindow().setAttributes(lp);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) stage.release();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        Gps.start(this);
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) hideSystemBars();
    }

    private void hideSystemBars() { Ui.hideSystemBars(this); }

    // ---- layout ----------------------------------------------------------------------------

    private int px(float design) { return Math.round(design * u); }

    /** Moving (from 8 km/h) the stripes are veiled; they return when the car has stopped (under 3). */
    private void updateDriving() {
        float kmh = CarData.speed();
        if (Float.isNaN(kmh)) return;
        if (!driving && kmh >= 8f) driving = true;
        else if (driving && kmh < 3f) driving = false;
        stage.setDriving(driving);
    }

    private void build() {
        stage = new StageView(this);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(px(28), px(28), px(28), px(32));
        stage.addView(row, new ViewGroup.LayoutParams(MATCH, MATCH));

        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        row.addView(dock, new LinearLayout.LayoutParams(px(92), MATCH));

        LinearLayout centre = new LinearLayout(this);
        centre.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams centreLp = new LinearLayout.LayoutParams(0, MATCH, 1f);
        centreLp.setMargins(px(24), 0, px(24), 0);
        row.addView(centre, centreLp);
        speed = new SpeedView(this);
        centre.addView(speed, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        // The centre column sits between the dock and the clock column; shift the gauge to the middle of the screen.
        speed.setTranslationX(px(104));
        mediaStrip = buildMedia();

        row.addView(buildRight(), new LinearLayout.LayoutParams(px(300), MATCH));

        // The player floats over the bottom of the screen, so the gauge keeps its size when music starts.
        android.widget.FrameLayout.LayoutParams mediaLp = new android.widget.FrameLayout.LayoutParams(WRAP, px(88),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mediaLp.bottomMargin = px(20);
        stage.addView(mediaStrip, mediaLp);

        // Warm veil over everything; its alpha follows the time of day.
        dimmer = new View(this);
        dimmer.setBackgroundColor(0xFF3A2A18);        // a warm brown veil: night turns the whites amber, not blue-grey
        dimmer.setAlpha(0f);
        stage.addView(dimmer, new ViewGroup.LayoutParams(MATCH, MATCH));
    }

    /** Slim dark strip: play/pause on the near (left) edge and one line with the song or station. */
    private View buildMedia() {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(6), px(6), px(34), px(6));
        card.setBackground(flat(42, CARD));
        card.setOnClickListener(v -> {
            if (!MediaWatcher.info().access) startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });

        playButton = control(IconButton.Kind.PLAY, BLACK, 76, YELLOW, MediaWatcher::playPause);
        card.addView(playButton);

        mediaTitle = label(26, Color.WHITE, Typeface.NORMAL);
        mediaTitle.setSingleLine(false);
        mediaTitle.setMaxLines(2);          // song above, artist below; a long title wraps instead of being cut
        mediaTitle.setGravity(Gravity.CENTER);
        mediaTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mediaTitle.setPadding(px(22), 0, 0, 0);
        mediaTitle.setMaxWidth(px(560));
        card.addView(mediaTitle, new LinearLayout.LayoutParams(WRAP, WRAP));
        return card;
    }

    private IconButton control(IconButton.Kind kind, int color, int size, Integer circle, Runnable action) {
        IconButton button = new IconButton(this, kind, color);
        button.setOnClickListener(v -> action.run());
        Ui.pressable(button);
        if (circle != null) {
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(circle);
            // Inset, so the progress ring has room around the disc.
            button.setBackground(new android.graphics.drawable.InsetDrawable(disc, px(7)));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(size), px(size));
        lp.setMargins(px(4), 0, px(4), 0);
        button.setLayoutParams(lp);
        return button;
    }

    private View buildRight() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.END);

        status = new StatusView(this, u);
        column.addView(status, new LinearLayout.LayoutParams(MATCH, px(40)));
        column.addView(clock("HH:mm", 120, Color.WHITE, Typeface.BOLD));
        column.addView(clock("EEEE d. MMMM", 27, MUTED, Typeface.NORMAL));

        LinearLayout weather = new LinearLayout(this);
        weather.setGravity(Gravity.CENTER_VERTICAL);
        weather.setPadding(px(22), px(18), px(26), px(18));
        weather.setBackground(flat(36, CARD));
        weatherIcon = new WeatherIcon(this);
        weather.addView(weatherIcon, new LinearLayout.LayoutParams(px(96), px(96)));

        LinearLayout values = new LinearLayout(this);
        values.setOrientation(LinearLayout.VERTICAL);
        values.setGravity(Gravity.END);
        weatherTemp = label(84, YELLOW, Typeface.BOLD);
        weatherText = label(24, MUTED, Typeface.NORMAL);
        weatherTemp.setGravity(Gravity.END);
        weatherText.setGravity(Gravity.END);
        values.addView(weatherTemp);
        values.addView(weatherText);
        weather.addView(values, new LinearLayout.LayoutParams(0, WRAP, 1f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = px(36);
        column.addView(weather, lp);
        return column;
    }

    private TextClock clock(String format, float size, int color, int style) {
        TextClock clock = new TextClock(this);
        clock.setFormat24Hour(format);
        clock.setFormat12Hour(format);
        clock.setTextColor(color);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        clock.setTypeface(Typeface.create("sans-serif-condensed", style));
        clock.setGravity(Gravity.END);
        clock.setIncludeFontPadding(false);
        return clock;
    }

    private TextView label(float size, int color, int style) {
        TextView t = new TextView(this);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Typeface.create("sans-serif", style));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable flat(float radius, int color) { return Ui.flat(radius * u, color); }

    // ---- state -----------------------------------------------------------------------------

    /**
     * Pinned apps, then the radio and all-apps buttons. Holding the latter switches to ordering: every app
     * gets an up and a down arrow right next to it, and the button turns into a tick that ends it.
     */
    private void buildDock() {
        dock.removeAllViews();
        dock.getLayoutParams().width = editing ? ViewGroup.LayoutParams.WRAP_CONTENT : px(92);
        List<String> pins = Prefs.pins(this);
        // With every pin taken the two fixed buttons no longer fit at full size.
        boolean full = pins.size() >= Prefs.MAX_PINS;
        podSize = full ? 84 : 92;
        podGap = full ? 10 : 14;
        for (int i = 0; i < pins.size(); i++) {
            String pkg = pins.get(i);
            try {
                ImageView icon = new ImageView(this);
                icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
                icon.setOnClickListener(v -> Apps.launch(this, pkg));
                icon.setBackground(flat(26, CARD));
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(pod(icon));
                if (editing) {
                    row.addView(arrow(IconButton.Kind.UP, pkg, -1, i > 0));
                    row.addView(arrow(IconButton.Kind.DOWN, pkg, 1, i < pins.size() - 1));
                }
                addDockItem(row);
            } catch (PackageManager.NameNotFoundException e) {
                // Uninstalled since it was pinned; skip.
            }
        }
        dock.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        IconButton radio = new IconButton(this, IconButton.Kind.RADIO, YELLOW);
        radio.setBackground(flat(26, CARD));
        radio.setContentDescription("Rádio");
        radio.setOnClickListener(v -> startActivity(new Intent(this, RadioActivity.class)));
        LinearLayout radioRow = new LinearLayout(this);
        radioRow.addView(pod(radio));
        addDockItem(radioRow);
        IconButton all = new IconButton(this, editing ? IconButton.Kind.CHECK : IconButton.Kind.GRID, BLACK);
        all.setBackground(flat(26, YELLOW));
        all.setOnClickListener(v -> {
            if (editing) setEditing(false); else startActivity(new Intent(this, AppDrawerActivity.class));
        });
        all.setOnLongClickListener(v -> {
            setEditing(!editing);
            return true;
        });
        LinearLayout row = new LinearLayout(this);
        row.addView(pod(all));
        addDockItem(row);
    }

    private void setEditing(boolean on) {
        editing = on;
        buildDock();
    }

    /** A rounded pod, 92 px or a little less when the dock is full; the icon keeps a margin inside it. */
    private View pod(View item) {
        Ui.pressable(item);
        item.setPadding(px(14), px(14), px(14), px(14));
        item.setLayoutParams(new LinearLayout.LayoutParams(px(podSize), px(podSize)));
        return item;
    }

    private View arrow(IconButton.Kind kind, String pkg, int delta, boolean enabled) {
        IconButton b = new IconButton(this, kind, YELLOW);
        b.setBackground(flat(22, 0xFF26282E));
        b.setPadding(px(14), px(22), px(14), px(22));
        b.setAlpha(enabled ? 1f : 0.25f);
        if (enabled) {
            Ui.pressable(b);
            b.setOnClickListener(v -> {
                Prefs.movePin(this, pkg, delta);
                buildDock();
            });
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(70), px(podSize));
        lp.leftMargin = px(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void addDockItem(View item) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(podGap);
        dock.addView(item, lp);
    }
    private void updateMedia() {
        MediaWatcher.Info info = MediaWatcher.info();
        // Nothing playing or paused: hide the strip, except while access is missing (it carries the prompt).
        boolean idle = info.access && !info.playing && info.title == null;
        mediaStrip.setVisibility(idle ? View.GONE : View.VISIBLE);
        if (idle) return;
        mediaTitle.setText(!info.access ? "Povolit přístup k médiím"
                : info.title == null ? info.app
                : info.artist == null ? info.title : info.title + "\n" + info.artist);
        playButton.setKind(info.playing ? IconButton.Kind.PAUSE : IconButton.Kind.PLAY);
        updateProgress();
    }

    private void updateProgress() {
        playButton.setProgress(MediaWatcher.info().progress());
    }

    private void showSpeed() {
        speed.setSpeed(CarData.speed());
        updateDriving();
    }

    /** Nearest town and road, shown under the speed once the GPS knows them. */
    private void updateTrip() {
        speed.setTrip(Place.name(), Place.road());
    }

    private void updateWeather() {
        Weather.Now now = Weather.now();
        if (now != null) weatherIcon.set(now.kind, now.day);
        weatherTemp.setText(now == null ? "--°" : now.temp + "°");
        weatherText.setText(now == null ? "Počasí se načítá" : now.text);
    }
}
