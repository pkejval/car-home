package cz.carhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** Radio screen in place of the unit's FM app: station, frequency, seek and saved stations. */
public final class RadioActivity extends Activity {
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;

    private float u;
    private TextView station;
    private TextView frequency;
    private TextView song;
    private TextView status;
    private TextView save;
    private TextView mute;
    private TextView follow;
    private LinearLayout tiles;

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
        song = text("", 32, Ui.MUTED);
        song.setSingleLine(true);
        content.addView(song, new LinearLayout.LayoutParams(MATCH, WRAP));

        // The big buttons go round the saved stations: that is what gets pressed while driving.
        LinearLayout tuner = new LinearLayout(this);
        tuner.setGravity(Gravity.CENTER_VERTICAL);
        tuner.addView(button(IconButton.Kind.PREVIOUS, v -> QfRadio.step(-1)), new LinearLayout.LayoutParams(px(140), px(140)));
        frequency = text("", 150, Color.WHITE);
        tuner.addView(frequency, new LinearLayout.LayoutParams(0, WRAP, 1f));
        tuner.addView(button(IconButton.Kind.NEXT, v -> QfRadio.step(1)), new LinearLayout.LayoutParams(px(140), px(140)));
        content.addView(tuner, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        LinearLayout tuning = new LinearLayout(this);
        tuning.addView(pill("◀ Hledat", v -> QfRadio.seek(false)), slot(0));
        tuning.addView(pill("−0,1", v -> step(-10)), slot(1));
        save = pill("", v -> {
            if (QfRadio.frequency <= 0) return;
            Prefs.toggleFavouriteStation(this, QfRadio.frequency);
            show();
        });
        tuning.addView(save, slot(2));
        tuning.addView(pill("+0,1", v -> step(10)), slot(3));
        tuning.addView(pill("Hledat ▶", v -> QfRadio.seek(true)), slot(4));
        LinearLayout.LayoutParams below = new LinearLayout.LayoutParams(MATCH, px(90));
        below.bottomMargin = px(16);
        content.addView(tuning, below);

        tiles = new LinearLayout(this);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(tiles);
        content.addView(scroll, new LinearLayout.LayoutParams(MATCH, px(150)));

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        status = text("", 18, Ui.MUTED);
        status.setGravity(Gravity.START);
        foot.addView(status, new LinearLayout.LayoutParams(0, WRAP, 1f));
        mute = footer("", v -> QfRadio.setMuted(!QfRadio.muted()));
        foot.addView(mute);
        follow = footer("", v -> QfRadio.toggleAlternatives());
        foot.addView(follow);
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
        if (QfRadio.connect(this)) QfRadio.takeKeys();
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
        song.setText(QfRadio.text);
        frequency.setText(QfRadio.frequency > 0 ? QfRadio.mhz(QfRadio.frequency) : "--");
        boolean saved = Prefs.favouriteStations(this).contains(QfRadio.frequency);
        save.setText(saved ? "★ Uloženo" : "☆ Uložit");
        save.setTextColor(saved ? Ui.YELLOW : Color.WHITE);
        tiles.removeAllViews();
        for (int f : QfRadio.stations()) {
            String name = Prefs.stationName(this, f);
            TextView tile = pill(name.isEmpty() ? QfRadio.mhz(f) : name + "\n" + QfRadio.mhz(f), v -> QfRadio.tune(f));
            if (f == QfRadio.frequency) tile.setTextColor(Ui.YELLOW);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(176), MATCH);
            p.rightMargin = px(12);
            tiles.addView(tile, p);
        }
        mute.setText(QfRadio.muted() ? "Zapnout zvuk" : "Ztlumit");
        mute.setTextColor(QfRadio.muted() ? Ui.YELLOW : Ui.MUTED);
        boolean af = QfRadio.alternativeFrequencies == null ? Prefs.radioAlternatives(this) : QfRadio.alternativeFrequencies;
        follow.setText(af ? "Přelaďování: ANO" : "Přelaďování: NE");
        status.setText(QfRadio.status + (QfRadio.stereo ? "  ·  stereo" : ""));
    }

    private TextView footer(String label, View.OnClickListener click) {
        TextView t = text(label, 24, Ui.MUTED);
        t.setPadding(px(20), px(14), px(20), px(4));
        t.setOnClickListener(click);
        Ui.pressable(t);
        return t;
    }

    private void step(int delta) {
        if (QfRadio.frequency > 0) QfRadio.tune(QfRadio.frequency + delta);
    }

    private TextView pill(String label, View.OnClickListener click) {
        TextView t = text(label, 30, Color.WHITE);
        t.setBackground(Ui.flat(px(22), Ui.CARD));
        t.setOnClickListener(click);
        Ui.pressable(t);
        return t;
    }

    private LinearLayout.LayoutParams slot(int i) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, MATCH, 1f);
        p.leftMargin = i == 0 ? 0 : px(12);
        return p;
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
