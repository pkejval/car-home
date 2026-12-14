package cz.carhome;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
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
    private static final int YELLOW = StageView.YELLOW;
    private static final int BLACK = 0xFF08080A;
    private static final int CARD = 0xFF17181C;
    private static final int MUTED = 0xFFB8BCC4;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            speed.setSpeed(CarData.speed());
            handler.postDelayed(this, 1000);
        }
    };

    private float u;
    private StageView stage;
    private SpeedView speed;
    private LinearLayout dock;
    private ImageView mediaArt;
    private TextView mediaNote, mediaApp, mediaTitle, mediaArtist, weatherGlyph, weatherTemp, weatherText;
    private IconButton playButton;
    private View dimmer;
    private float appliedBrightness = -1f;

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
        hideSystemBars();
        WebAdmin.start(this);
        MediaWatcher.start(this);
        MediaWatcher.setOnChange(this::updateMedia);
        Brightness.start(this);
        Brightness.setOnChange(this::applyBrightness);
        applyBrightness();
        Gps.start(this);
        Weather.start(this, this::updateWeather);
        buildDock();
        updateMedia();
        updateWeather();
        tick.run();
    }

    /** Another app took the screen: drop the background bitmap, icons, cover art and sensors. */
    @Override protected void onStop() {
        handler.removeCallbacks(tick);
        Weather.stop();
        Gps.stop();
        MediaWatcher.setOnChange(null);
        Brightness.setOnChange(null);
        dock.removeAllViews();
        mediaArt.setImageDrawable(null);
        stage.release();
        super.onStop();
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
        dimmer.setAlpha((1f - day) * 0.3f);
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

    @SuppressWarnings("deprecation") // WindowInsetsController needs API 30; minSdk is 26
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---- layout ----------------------------------------------------------------------------

    private int px(float design) { return Math.round(design * u); }

    private void build() {
        stage = new StageView(this);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(px(28), px(28), px(28), px(32));
        stage.addView(row, new ViewGroup.LayoutParams(MATCH, MATCH));

        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        row.addView(dock, new LinearLayout.LayoutParams(px(92), MATCH));

        LinearLayout centre = new LinearLayout(this);
        centre.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams centreLp = new LinearLayout.LayoutParams(0, MATCH, 1f);
        centreLp.setMargins(px(24), 0, px(24), 0);
        row.addView(centre, centreLp);
        speed = new SpeedView(this);
        centre.addView(speed, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        centre.addView(buildMedia(), new LinearLayout.LayoutParams(MATCH, px(136)));

        row.addView(buildRight(), new LinearLayout.LayoutParams(px(300), MATCH));

        // Black veil over everything; its alpha follows the time of day.
        dimmer = new View(this);
        dimmer.setBackgroundColor(Color.BLACK);
        dimmer.setAlpha(0f);
        stage.addView(dimmer, new ViewGroup.LayoutParams(MATCH, MATCH));
    }

    private View buildMedia() {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(14), px(14), px(22), px(14));
        card.setBackground(flat(36, YELLOW));

        FrameLayout art = new FrameLayout(this);
        art.setBackground(flat(24, BLACK));
        art.setClipToOutline(true);
        art.setOutlineProvider(rounded(22));
        mediaArt = new ImageView(this);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.addView(mediaArt, new FrameLayout.LayoutParams(MATCH, MATCH));
        mediaNote = label(60, YELLOW, Typeface.NORMAL);
        mediaNote.setText("♪");
        mediaNote.setGravity(Gravity.CENTER);
        art.addView(mediaNote, new FrameLayout.LayoutParams(MATCH, MATCH));
        card.addView(art, new LinearLayout.LayoutParams(px(108), px(108)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(px(22), 0, px(10), 0);
        texts.setOnClickListener(v -> {
            if (!MediaWatcher.info().access) startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });
        mediaApp = label(20, 0x99000000, Typeface.BOLD);
        mediaApp.setLetterSpacing(0.12f);
        mediaTitle = label(36, BLACK, Typeface.BOLD);
        mediaArtist = label(24, 0xB3000000, Typeface.NORMAL);
        texts.addView(mediaApp);
        texts.addView(mediaTitle);
        texts.addView(mediaArtist);
        card.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));

        card.addView(control(IconButton.Kind.PREVIOUS, BLACK, 84, null, MediaWatcher::previous));
        playButton = control(IconButton.Kind.PLAY, YELLOW, 104, BLACK, MediaWatcher::playPause);
        card.addView(playButton);
        card.addView(control(IconButton.Kind.NEXT, BLACK, 84, null, MediaWatcher::next));
        return card;
    }

    private IconButton control(IconButton.Kind kind, int color, int size, Integer circle, Runnable action) {
        IconButton button = new IconButton(this, kind, color);
        button.setOnClickListener(v -> action.run());
        pressable(button);
        if (circle != null) {
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(circle);
            button.setBackground(disc);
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

        column.addView(clock("HH:mm", 120, Color.WHITE, Typeface.BOLD));
        column.addView(clock("EEEE d. MMMM", 27, YELLOW, Typeface.NORMAL));

        LinearLayout weather = new LinearLayout(this);
        weather.setGravity(Gravity.CENTER_VERTICAL);
        weather.setPadding(px(22), px(18), px(26), px(18));
        weather.setBackground(flat(36, CARD));
        weatherGlyph = label(76, Color.WHITE, Typeface.NORMAL);
        weather.addView(weatherGlyph, new LinearLayout.LayoutParams(WRAP, WRAP));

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

    private GradientDrawable flat(float radius, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radius * u);
        d.setColor(color);
        return d;
    }

    private ViewOutlineProvider rounded(float radius) {
        return new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius * u);
            }
        };
    }

    /** Quick shrink while pressed so touches feel answered on a resistive-feeling unit. */
    private static void pressable(View view) {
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

    // ---- state -----------------------------------------------------------------------------

    private void buildDock() {
        dock.removeAllViews();
        List<String> pins = Prefs.pins(this);
        for (String pkg : pins) {
            try {
                ImageView icon = new ImageView(this);
                icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
                icon.setOnClickListener(v -> Apps.launch(this, pkg));
                icon.setBackground(flat(26, CARD));
                addDockItem(icon);
            } catch (PackageManager.NameNotFoundException e) {
                // Uninstalled since it was pinned; skip.
            }
        }
        View spacer = new View(this);
        dock.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
        IconButton all = new IconButton(this, IconButton.Kind.GRID, BLACK);
        all.setBackground(flat(26, YELLOW));
        all.setOnClickListener(v -> startActivity(new Intent(this, AppDrawerActivity.class)));
        addDockItem(all);
    }

    /** Every dock item is a 92 px rounded pod; icons keep a margin inside it. */
    private void addDockItem(View item) {
        pressable(item);
        item.setPadding(px(14), px(14), px(14), px(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(92), px(92));
        lp.bottomMargin = px(14);
        dock.addView(item, lp);
    }

    private void updateMedia() {
        MediaWatcher.Info info = MediaWatcher.info();
        if (!info.access) {
            mediaApp.setText("MÉDIA");
            mediaTitle.setText("Povolit přístup k médiím");
            mediaArtist.setText("Klepněte a zapněte Car Home");
        } else if (info.title == null && info.app == null) {
            mediaApp.setText("MÉDIA");
            mediaTitle.setText("Nic nehraje");
            mediaArtist.setText("");
        } else {
            mediaApp.setText(info.app == null ? "" : info.app.toUpperCase());
            mediaTitle.setText(info.title == null ? "" : info.title);
            mediaArtist.setText(info.artist == null ? "" : info.artist);
        }
        mediaArt.setImageBitmap(info.art);
        mediaNote.setVisibility(info.art == null ? View.VISIBLE : View.GONE);
        playButton.setKind(info.playing ? IconButton.Kind.PAUSE : IconButton.Kind.PLAY);
    }

    private void updateWeather() {
        Weather.Now now = Weather.now();
        weatherGlyph.setText(now == null ? "" : now.glyph);
        weatherTemp.setText(now == null ? "--°" : now.temp + "°");
        weatherText.setText(now == null ? "Počasí se načítá" : now.text);
    }
}
