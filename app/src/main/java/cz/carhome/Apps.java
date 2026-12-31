package cz.carhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import java.util.Collections;
import java.util.List;

/** Installed launchable apps. */
final class Apps {
    private Apps() { }

    /** Launchable apps except this one, sorted by label. */
    static List<ResolveInfo> list(Context c) {
        PackageManager pm = c.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        apps.removeIf(r -> r.activityInfo.packageName.equals(c.getPackageName()));
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        return apps;
    }

    static boolean launch(Context c, String pkg) {
        // Our own screen stands in for the unit's FM app wherever the tuner is reachable.
        if (QfRadio.VENDOR_PACKAGE.equals(pkg) && QfRadio.available(c)) {
            c.startActivity(new Intent(c, RadioActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
        Intent intent = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent == null) return false;
        c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
