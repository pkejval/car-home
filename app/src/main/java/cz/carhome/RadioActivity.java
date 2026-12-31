package cz.carhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Radio screen in place of the unit's FM app: station, frequency, seek and the tuner's presets. */
public final class RadioActivity extends Activity {
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;

    private float u;
    private TextView station;
    private TextView frequency;
    private TextView status;
    private final TextView[] presets = new TextView[QfRadio.presets.length];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        u = Math.min(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) / 720f;

        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(Ui.BLACK);
        root.setPadding(px(27), px(27), px(27), px(27));

        // Controls sit on the left edge, next to the driver.
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.BOTTOM);
        rail.addView(button(IconButton.Kind.BACK, v -> finish()), new LinearLayout.LayoutParams(px(88), px(88)));
        root.addView(rail, new LinearLayout.LayoutParams(px(88), MATCH));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, MATCH, 1f);
        rest.leftMargin = px(27);
        root.addView(content, rest);

        station = text("", 64, Ui.YELLOW);
        content.addView(station);

        LinearLayout tuner = new LinearLayout(this);
        tuner.setGravity(Gravity.CENTER_VERTICAL);
        tuner.addView(button(IconButton.Kind.PREVIOUS, v -> QfRadio.seek(false)), new LinearLayout.LayoutParams(px(120), px(120)));
        tuner.addView(step("−0,1", -10), new LinearLayout.LayoutParams(px(130), px(120)));
        frequency = text("", 150, Color.WHITE);
        tuner.addView(frequency, new LinearLayout.LayoutParams(0, WRAP, 1f));
        tuner.addView(step("+0,1", 10), new LinearLayout.LayoutParams(px(130), px(120)));
        tuner.addView(button(IconButton.Kind.NEXT, v -> QfRadio.seek(true)), new LinearLayout.LayoutParams(px(120), px(120)));
        content.addView(tuner, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < presets.length; i++) {
            int index = i;
            TextView preset = text("", 30, Color.WHITE);
            preset.setBackground(Ui.flat(px(22), Ui.CARD));
            preset.setOnClickListener(v -> {
                if (QfRadio.presets[index] > 0) QfRadio.tune(QfRadio.presets[index]);
            });
            Ui.pressable(preset);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, px(150), 1f);
            p.leftMargin = i == 0 ? 0 : px(12);
            row.addView(preset, p);
            presets[i] = preset;
        }
        content.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        status = text("", 18, Ui.MUTED);
        status.setGravity(Gravity.START);
        foot.addView(status, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView vendor = text("Rádio výrobce", 24, Ui.MUTED);
        vendor.setPadding(px(20), px(14), 0, px(4));
        vendor.setOnClickListener(v -> {
            Intent intent = getPackageManager().getLaunchIntentForPackage(QfRadio.VENDOR_PACKAGE);
            if (intent != null) startActivity(intent);
        });
        foot.addView(vendor);
        content.addView(foot, new LinearLayout.LayoutParams(MATCH, WRAP));

        setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart();
        QfRadio.onChange = this::show;
        QfRadio.connect(this);
        show();
    }

    @Override protected void onStop() {
        QfRadio.onChange = null;
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) Ui.hideSystemBars(this);
    }

    private void show() {
        station.setText(QfRadio.searching ? "Hledám…" : QfRadio.name.isEmpty() ? "Rádio" : QfRadio.name);
        frequency.setText(QfRadio.frequency > 0 ? mhz(QfRadio.frequency) : "--");
        for (int i = 0; i < presets.length; i++) {
            int f = QfRadio.presets[i];
            String name = f > 0 ? Prefs.stationName(this, f) : "";
            presets[i].setText(f <= 0 ? "–" : name.isEmpty() ? mhz(f) : name + "\n" + mhz(f));
            presets[i].setTextColor(f > 0 && f == QfRadio.frequency ? Ui.YELLOW : Color.WHITE);
        }
        status.setText(QfRadio.status + (QfRadio.stereo ? "  ·  stereo" : ""));
    }

    private static String mhz(int hundredths) { return String.format(Locale.GERMANY, "%.1f", hundredths / 100f); }

    private View step(String label, int delta) {
        TextView t = text(label, 34, Ui.MUTED);
        t.setOnClickListener(v -> {
            if (QfRadio.frequency > 0) QfRadio.tune(QfRadio.frequency + delta);
        });
        Ui.pressable(t);
        return t;
    }

    private IconButton button(IconButton.Kind kind, View.OnClickListener click) {
        IconButton b = new IconButton(this, kind, Ui.YELLOW);
        b.setBackground(Ui.flat(px(22), Ui.CARD));
        b.setOnClickListener(click);
        Ui.pressable(b);
        return b;
    }

    private TextView text(String value, float size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(0, size * u);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private int px(float units) { return Math.round(units * u); }
}
