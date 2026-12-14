package cz.carhome;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** All apps. Tap starts, long press pins or unpins on the home screen. Also shows the web address and PIN. */
public final class AppDrawerActivity extends Activity {
    private float u;
    private List<ResolveInfo> apps;
    private List<String> pins;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        u = Math.min(getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels) / 720f;
        apps = Apps.list(this);
        pins = Prefs.pins(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0C0E);
        root.setPadding(px(32), px(24), px(32), px(16));

        root.addView(text("Aplikace  ·  podržením připnete nebo odepnete aplikaci na domovské obrazovce",
                24, 0xFFFFC400, Gravity.START));

        GridView grid = new GridView(this);
        grid.setNumColumns(6);
        grid.setVerticalSpacing(px(12));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, i, id) -> {
            Apps.launch(this, apps.get(i).activityInfo.packageName);
            finish();
        });
        grid.setOnItemLongClickListener((p, v, i, id) -> {
            String pkg = apps.get(i).activityInfo.packageName;
            if (!Prefs.togglePin(this, pkg)) {
                Toast.makeText(this, "Nejvýše " + Prefs.MAX_PINS + " připnutých aplikací", Toast.LENGTH_SHORT).show();
            }
            pins = Prefs.pins(this);
            adapter.notifyDataSetChanged();
            return true;
        });
        root.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        StringBuilder footer = new StringBuilder("Ovládání z mobilu: ");
        List<String> addresses = WebAdmin.addresses();
        footer.append(addresses.isEmpty() ? "bez Wi-Fi" : TextUtils.join("  ", addresses));
        footer.append("   PIN ").append(Prefs.pin(this));
        root.addView(text(footer.toString(), 24, 0xFFB8BCC4, Gravity.START));
        if (!Brightness.canWriteSystem(this)) {
            TextView allow = text("Povolit řízení jasu celého systému (změna nastavení systému)", 24, 0xFFFFD60A, Gravity.START);
            allow.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName()))));
            root.addView(allow);
        }
        if (!Updater.canInstall(this)) {
            TextView allow = text("Povolit aktualizace z webu (instalace neznámých aplikací)", 24, 0xFFFFC400, Gravity.START);
            allow.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName()))));
            root.addView(allow);
        }
        setContentView(root);
    }

    private int px(float design) { return Math.round(design * u); }

    private TextView text(String value, float size, int color, int gravity) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * u);
        t.setGravity(gravity);
        t.setPadding(0, px(8), 0, px(8));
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
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                icon = new ImageView(AppDrawerActivity.this);
                tile.addView(icon, new LinearLayout.LayoutParams(px(76), px(76)));
                label = text("", 20, 0xFFFFFFFF, Gravity.CENTER);
                label.setSingleLine();
                label.setEllipsize(TextUtils.TruncateAt.END);
                tile.addView(label);
            } else {
                icon = (ImageView) tile.getChildAt(0);
                label = (TextView) tile.getChildAt(1);
            }
            PackageManager pm = getPackageManager();
            ResolveInfo app = apps.get(i);
            icon.setImageDrawable(app.loadIcon(pm));
            boolean pinned = pins.contains(app.activityInfo.packageName);
            label.setText((pinned ? "★ " : "") + app.loadLabel(pm));
            label.setTextColor(pinned ? 0xFFFFC400 : 0xFFFFFFFF);
            return tile;
        }
    }
}
