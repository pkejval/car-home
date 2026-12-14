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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.List;

/**
 * Home screen laid out for 1280x720: app shortcuts left, speed and media centre, clock and
 * weather right. While another app is in front everything heavy is released.
 */
public final class MainActivity extends Activity {
    private static final int YELLOW = 0xFFFFC400;
    private static final int PANEL = 0xCC14161A;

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
    private LinearLayout pinBar;
    private TextView mediaApp, mediaTitle, mediaArtist, weatherGlyph, weatherTemp, weatherText;
    private IconButton playButton;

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
        Gps.start(this);
        Weather.start(this, this::updateWeather);
        buildPins();
        updateMedia();
        updateWeather();
        tick.run();
    }

    /** Another app took the screen: drop the background bitmap, icons and sensors. */
    @Override protected void onStop() {
        handler.removeCallbacks(tick);
        Weather.stop();
        Gps.stop();
        MediaWatcher.setOnChange(null);
        pinBar.removeAllViews();
        stage.release();
        super.onStop();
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
        row.setPadding(px(24), px(28), px(24), px(28));
        stage.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pinBar = new LinearLayout(this);
        pinBar.setOrientation(LinearLayout.VERTICAL);
        row.addView(pinBar, new LinearLayout.LayoutParams(px(100), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout centre = new LinearLayout(this);
        centre.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams centreLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        centreLp.setMargins(px(24), 0, px(24), 0);
        row.addView(centre, centreLp);
        speed = new SpeedView(this);
        centre.addView(speed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        centre.addView(buildMedia(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(150)));

        row.addView(buildRight(), new LinearLayout.LayoutParams(px(310), ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View buildMedia() {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(px(28), px(12), px(20), px(12));
        card.setBackground(panel(26, PANEL, 0x55FFC400));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setOnClickListener(v -> {
            if (!MediaWatcher.info().access) startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });
        mediaApp = label(22, YELLOW, Typeface.BOLD);
        mediaTitle = label(36, Color.WHITE, Typeface.BOLD);
        mediaArtist = label(26, 0xFFB8BCC4, Typeface.NORMAL);
        texts.addView(mediaApp);
        texts.addView(mediaTitle);
        texts.addView(mediaArtist);
        card.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        card.addView(control(IconButton.Kind.PREVIOUS, Color.WHITE, 96, null, MediaWatcher::previous));
        playButton = control(IconButton.Kind.PLAY, Color.BLACK, 110, YELLOW, MediaWatcher::playPause);
        card.addView(playButton);
        card.addView(control(IconButton.Kind.NEXT, Color.WHITE, 96, null, MediaWatcher::next));
        return card;
    }

    private IconButton control(IconButton.Kind kind, int color, int size, Integer circle, Runnable action) {
        IconButton button = new IconButton(this, kind, color);
        button.setOnClickListener(v -> action.run());
        if (circle != null) {
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(circle);
            button.setBackground(disc);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(size), px(size));
        lp.setMargins(px(6), 0, px(6), 0);
        button.setLayoutParams(lp);
        return button;
    }

    private View buildRight() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.END);

        TextClock time = clock("HH:mm", 112, Color.WHITE, Typeface.BOLD);
        TextClock date = clock("EEEE d. MMMM", 28, YELLOW, Typeface.NORMAL);
        column.addView(time);
        column.addView(date);

        LinearLayout weather = new LinearLayout(this);
        weather.setOrientation(LinearLayout.VERTICAL);
        weather.setGravity(Gravity.END);
        weather.setPadding(px(24), px(16), px(24), px(16));
        weather.setBackground(panel(26, PANEL, 0x55FFC400));
        weatherGlyph = label(78, Color.WHITE, Typeface.NORMAL);
        weatherTemp = label(96, YELLOW, Typeface.BOLD);
        weatherText = label(28, 0xFFB8BCC4, Typeface.NORMAL);
        for (TextView t : new TextView[]{weatherGlyph, weatherTemp, weatherText}) {
            t.setGravity(Gravity.END);
            weather.addView(t);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(40);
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
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable panel(float radius, int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radius * u);
        d.setColor(fill);
        d.setStroke(Math.max(1, px(2)), stroke);
        return d;
    }

    // ---- state -----------------------------------------------------------------------------

    private void buildPins() {
        pinBar.removeAllViews();
        List<String> pins = Prefs.pins(this);
        for (String pkg : pins) {
            try {
                ImageView icon = new ImageView(this);
                icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
                icon.setOnClickListener(v -> Apps.launch(this, pkg));
                addTile(icon);
            } catch (PackageManager.NameNotFoundException e) {
                // Uninstalled since it was pinned; skip.
            }
        }
        IconButton all = new IconButton(this, IconButton.Kind.GRID, YELLOW);
        all.setOnClickListener(v -> startActivity(new Intent(this, AppDrawerActivity.class)));
        addTile(all);
    }

    private void addTile(View tile) {
        tile.setPadding(px(16), px(16), px(16), px(16));
        tile.setBackground(panel(22, PANEL, 0x33FFC400));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(100), px(100));
        lp.bottomMargin = px(12);
        pinBar.addView(tile, lp);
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
        playButton.setKind(info.playing ? IconButton.Kind.PAUSE : IconButton.Kind.PLAY);
    }

    private void updateWeather() {
        Weather.Now now = Weather.now();
        weatherGlyph.setText(now == null ? "" : now.glyph);
        weatherTemp.setText(now == null ? "--°" : now.temp + "°");
        weatherText.setText(now == null ? "Počasí se načítá" : now.text);
    }
}
