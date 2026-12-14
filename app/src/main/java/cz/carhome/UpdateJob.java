package cz.carhome;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import org.json.JSONException;

import java.io.IOException;

/**
 * Checks GitHub for a newer release a few times a day. The system runs this only while the network
 * is up and holds nothing between runs, so it costs no memory or CPU the rest of the time.
 */
public final class UpdateJob extends JobService {
    private static final int ID = 1;
    private static final long INTERVAL_MS = 6L * 60 * 60 * 1000;

    /** Safe to call repeatedly: an already scheduled job is left alone. */
    public static void schedule(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        boolean debug = (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (debug) {                                    // a development build must never replace itself
            scheduler.cancel(ID);
            return;
        }
        if (scheduler.getPendingJob(ID) != null) return;
        scheduler.schedule(new JobInfo.Builder(ID, new ComponentName(context, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(INTERVAL_MS)
                .setPersisted(true)                     // survives reboot (RECEIVE_BOOT_COMPLETED)
                .build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!Updater.canInstall(this)) return false;    // permission missing; nothing to do
        new Thread(() -> {
            try {
                Updater.installLatestRelease(getApplicationContext());
            } catch (IOException | JSONException | RuntimeException e) {
                Log.w(BootReceiver.TAG, "Update check failed: " + e.getMessage());
            }
            jobFinished(params, false);
        }, "update-check").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }  // retry later
}
