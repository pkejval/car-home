package cz.carhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.RemoteException;
import android.os.IBinder;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * All apps, built for a display on the driver's right: the buttons sit on the left edge, nearest
 * the driver, with Back in the same spot as the all-apps button on the home screen. Tap starts an
 * app, long press pins or unpins it; the order of the pinned ones is set on the home screen.
 */
public final class AppDrawerActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private float u;
    private List<ResolveInfo> apps;
    private List<String> pins;
    private BaseAdapter adapter;
    private GridView grid;
    private LinearLayout settings;
    private ScrollView panel;
    private TextView diagnostics;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        u = Math.min(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) / 720f;
        apps = Apps.list(this);
        pins = Prefs.pins(this);

        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(Ui.BLACK);
        root.setPadding(px(28), px(28), px(28), px(32));

        grid = new GridView(this);
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        rail.addView(railButton(IconButton.Kind.MENU, Ui.CARD, Ui.YELLOW, v -> toggleSettings()));
        rail.addView(railButton(IconButton.Kind.UP, Ui.CARD, Ui.YELLOW, v -> page(-1)));
        rail.addView(railButton(IconButton.Kind.DOWN, Ui.CARD, Ui.YELLOW, v -> page(1)));
        rail.addView(railButton(IconButton.Kind.BACK, Ui.YELLOW, Ui.BLACK, v -> goHome()));
        root.addView(rail, new LinearLayout.LayoutParams(px(92), MATCH));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(0, MATCH, 1f);
        contentLp.leftMargin = px(28);
        root.addView(content, contentLp);

        grid.setNumColumns(5);
        grid.setHorizontalSpacing(px(14));
        grid.setVerticalSpacing(px(14));
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid.setSelector(android.R.color.transparent);
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, i, id) -> {
            Apps.launch(this, apps.get(i).activityInfo.packageName);
            finish();
        });
        grid.setOnItemLongClickListener((p, v, i, id) -> {
            choose(apps.get(i));
            return true;
        });
        content.addView(grid, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        panel = new ScrollView(this);
        panel.setVisibility(View.GONE);
        panel.addView(settings);
        content.addView(panel, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        diagnostics = text("", 20, Typeface.NORMAL, Color.LTGRAY);
        diagnostics.setSingleLine(false);
        diagnostics.setEllipsize(null);
        settings.addView(diagnostics);
        ResolveInfo home = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        if (home == null || !getPackageName().equals(home.activityInfo.packageName)) {
            settings.addView(action("Nastavit Car Home jako výchozí domovskou aplikaci (nyní: "
                    + (home == null ? "žádná" : home.activityInfo.packageName) + ")", new Intent(Settings.ACTION_HOME_SETTINGS)));
        }
        // A system app with a raised HOME priority (e.g. com.android.provision) beats the user's choice;
        // its system page is the only place an app can send them to switch it off.
        if (home != null && !"android".equals(home.activityInfo.packageName)
                && !getPackageName().equals(home.activityInfo.packageName)) {
            settings.addView(action("Zakázat aplikaci, která drží Home (" + home.activityInfo.packageName + ")",
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + home.activityInfo.packageName))));
        }
        settings.addView(action("Tlačítko Home a probuzení (zapnout v Usnadnění)",
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        TextView retry = text("", 24, Typeface.BOLD, Ui.YELLOW);
        retry.setPadding(0, px(14), 0, px(14));
        retry.setOnClickListener(v -> {
            Prefs.setBootRetry(this, !Prefs.bootRetry(this));
            retry.setText(retryLabel());
        });
        retry.setText(retryLabel());
        settings.addView(retry);
        if (!Settings.canDrawOverlays(this)) {
            settings.addView(action("Povolit zobrazení přes jiné aplikace (start po zapnutí jednotky)",
                    new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        }
        if (!Brightness.canWriteSystem(this)) {
            settings.addView(action("Povolit řízení jasu celého systému", new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName()))));
        }
        if (!Updater.canInstall(this)) {
            settings.addView(action("Povolit aktualizace z webu", new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()))));
        }
        // Units often hide the way to USB/Wi-Fi debugging; this opens it directly.
        // The system refuses the developer screen until it is unlocked (7 taps on the build number in About).
        if (Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) {
            settings.addView(action("Vývojářské možnosti (ADB)", new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)));
        } else {
            settings.addView(action("Odemknout vývojářské možnosti: 7× klepnout na číslo sestavení",
                    new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)));
        }
        setContentView(root);
    }

    /** Setup rows live behind the menu button so they do not clutter the app list. */
    private void toggleSettings() {
        boolean show = panel.getVisibility() != View.VISIBLE;
        panel.setVisibility(show ? View.VISIBLE : View.GONE);
        showDiagnostics();
        grid.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    /** Long press: pin or unpin, and uninstall for apps the user installed. */
    private void choose(ResolveInfo app) {
        String pkg = app.activityInfo.packageName;
        boolean user = (app.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0
                && !pkg.equals(getPackageName());
        String[] items = user
                ? new String[]{pins.contains(pkg) ? "Odepnout" : "Připnout", "Odinstalovat"}
                : new String[]{pins.contains(pkg) ? "Odepnout" : "Připnout"};
        new android.app.AlertDialog.Builder(this).setTitle(app.loadLabel(getPackageManager())).setItems(items, (dialog, which) -> {
            if (which == 1) {
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
            } else if (!Prefs.togglePin(this, pkg)) {
                Toast.makeText(this, "Nejvýše " + Prefs.MAX_PINS + " připnutých aplikací", Toast.LENGTH_SHORT).show();
            }
            pins = Prefs.pins(this);
            adapter.notifyDataSetChanged();
        }).show();
    }

    /** Home is destroyed while this screen is up (see MainActivity.onStop), so Back has to start it again. */
    private void goHome() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { goHome(); }

    @Override protected void onResume() {
        super.onResume();
        Ui.hideSystemBars(this);
        // Back from an uninstall: drop apps that are gone.
        apps = Apps.list(this);
        if (adapter != null) adapter.notifyDataSetChanged();
        showDiagnostics();
    }

    private void showDiagnostics() {
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            version = "?";
        }
        diagnostics.setText("Verze " + version
                + "  ·  služba usnadnění: " + (HomeKeyService.connected ? "BĚŽÍ" : "NEBĚŽÍ")
                + "\nPoslední klávesa: " + Prefs.noted(this, "key")
                + "\nPoslední probuzení: " + Prefs.noted(this, "wake")
                + "\nPoslední start: " + Prefs.noted(this, "boot")
                + "\nSlužba tuneru (MCU): " + mcuService());
    }

    /**
     * Whether an ordinary app can reach the vendor service the built-in radio drives the tuner through.
     * Only looks the service up and reads its interface name; nothing is sent to it.
     */
    @SuppressWarnings("PrivateApi")
    private static String mcuService() {
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "mcu_service");
            return binder == null ? "nedostupná" : "dostupná (" + binder.getInterfaceDescriptor() + ")";
        } catch (ReflectiveOperationException | RemoteException | SecurityException e) {
            return "nedostupná (" + e.getClass().getSimpleName() + ")";
        }
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) Ui.hideSystemBars(this);
    }

    private int px(float design) { return Math.round(design * u); }

    /** Scroll by almost a screen, so no swiping is needed while driving. */
    private void page(int direction) {
        grid.smoothScrollBy(Math.round(direction * grid.getHeight() * 0.85f), 250);
    }

    private IconButton railButton(IconButton.Kind kind, int background, int icon, View.OnClickListener click) {
        IconButton b = new IconButton(this, kind, icon);
        b.setBackground(Ui.flat(26 * u, background));
        b.setPadding(px(16), px(16), px(16), px(16));
        b.setOnClickListener(click);
        Ui.pressable(b);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(92), px(92));
        lp.topMargin = px(14);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String value, float size, int style, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setTypeface(Typeface.create("sans-serif", style));
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** A large, tappable yellow text row that opens a system settings screen. */
    private String retryLabel() {
        return Prefs.bootRetry(this) ? "Po zapnutí a probuzení skočit na Car Home: ANO" : "Po zapnutí a probuzení skočit na Car Home: NE";
    }

    private TextView action(String label, Intent intent) {
        TextView t = text(label, 24, Typeface.BOLD, Ui.YELLOW);
        t.setPadding(0, px(14), 0, px(14));
        t.setOnClickListener(v -> {
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                // A unit may ship without this screen; the general settings are the next best thing.
                try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (ActivityNotFoundException ignored) { /* none at all */ }
            }
        });
        return t;
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int i) { return apps.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View reuse, ViewGroup parent) {
            LinearLayout tile = reuse instanceof LinearLayout ? (LinearLayout) reuse : new LinearLayout(AppDrawerActivity.this);
            ImageView icon;
            TextView label;
            if (tile.getChildCount() == 0) {
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(px(8), px(10), px(8), px(8));
                tile.setLayoutParams(new AbsListView.LayoutParams(MATCH, px(150)));
                icon = new ImageView(AppDrawerActivity.this);
                tile.addView(icon, new LinearLayout.LayoutParams(px(72), px(72)));
                label = text("", 22, Typeface.NORMAL, 0xFFFFFFFF);
                label.setGravity(Gravity.CENTER);
                label.setPadding(0, px(6), 0, px(6));
                tile.addView(label, new LinearLayout.LayoutParams(MATCH, WRAP));
            } else {
                icon = (ImageView) tile.getChildAt(0);
                label = (TextView) tile.getChildAt(1);
            }
            PackageManager pm = getPackageManager();
            ResolveInfo app = apps.get(i);
            icon.setImageDrawable(app.loadIcon(pm));
            label.setText(app.loadLabel(pm));
            boolean pinned = pins.contains(app.activityInfo.packageName);
            GradientDrawable background = Ui.flat(26 * u, Ui.CARD);
            if (pinned) background.setStroke(Math.max(2, px(3)), Ui.YELLOW);
            tile.setBackground(background);
            return tile;
        }
    }
}
