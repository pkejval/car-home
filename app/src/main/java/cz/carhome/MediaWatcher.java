package cz.carhome;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

/** Tracks the active media session (radio, YouTube Music, Spotify, Bluetooth audio…). */
final class MediaWatcher {
    /** Immutable snapshot; safe to read from any thread. */
    static final class Info {
        final boolean access, playing;
        final String app, title, artist;
        /** Cover art scaled to at most {@link #ART_PX}, or null. */
        final Bitmap art;
        Info(boolean access, boolean playing, String app, String title, String artist, Bitmap art) {
            this.access = access; this.playing = playing; this.app = app; this.title = title;
            this.artist = artist; this.art = art;
        }
    }

    private static final int ART_PX = 192;
    private static final Info NO_ACCESS = new Info(false, false, null, null, null, null);
    private static final Info IDLE = new Info(true, false, null, null, null, null);

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;
    private static MediaSessionManager manager;
    private static ComponentName listener;
    private static boolean registered;
    private static MediaController controller;
    private static volatile Info info = NO_ACCESS;
    private static volatile Runnable onChange;

    private static final MediaSessionManager.OnActiveSessionsChangedListener SESSIONS =
            controllers -> select(controllers);

    private static final MediaController.Callback CALLBACK = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) { publish(); }
        @Override public void onPlaybackStateChanged(PlaybackState state) { publish(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    private MediaWatcher() { }

    static Info info() { return info; }

    /** Called on the main thread; null detaches the dashboard. */
    static void setOnChange(Runnable change) { onChange = change; }

    /**
     * Idempotent. Call again after the user grants notification access: until then
     * Android refuses to list sessions and the info says {@code access == false}.
     */
    static synchronized void start(Context context) {
        if (registered) return;
        app = context.getApplicationContext();
        manager = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
        listener = new ComponentName(app, MediaListener.class);
        refresh();
    }

    private static synchronized void refresh() {
        try {
            if (!registered) {
                manager.addOnActiveSessionsChangedListener(SESSIONS, listener);
                registered = true;
            }
            select(manager.getActiveSessions(listener));
        } catch (SecurityException e) {
            info = NO_ACCESS;
            notifyChange();
        }
    }

    private static synchronized void select(List<MediaController> controllers) {
        MediaController best = null;
        if (controllers != null) {
            for (MediaController c : controllers) {
                PlaybackState state = c.getPlaybackState();
                if (state != null && state.getState() == PlaybackState.STATE_PLAYING) { best = c; break; }
                if (best == null) best = c;
            }
        }
        if (controller != null) controller.unregisterCallback(CALLBACK);
        controller = best;
        if (best != null) best.registerCallback(CALLBACK);
        publish();
    }

    private static synchronized void publish() {
        if (controller == null) {
            info = IDLE;
        } else {
            MediaMetadata meta = controller.getMetadata();
            PlaybackState state = controller.getPlaybackState();
            info = new Info(true, state != null && state.getState() == PlaybackState.STATE_PLAYING,
                    label(controller.getPackageName()),
                    text(meta, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                    text(meta, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    art(meta));
        }
        notifyChange();
    }

    /** Players hand over full-size covers; keep only a thumbnail so the memory stays small. */
    private static Bitmap art(MediaMetadata meta) {
        if (meta == null) return null;
        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (art == null || Math.max(art.getWidth(), art.getHeight()) <= ART_PX) return art;
        float scale = ART_PX / (float) Math.max(art.getWidth(), art.getHeight());
        return Bitmap.createScaledBitmap(art, Math.round(art.getWidth() * scale), Math.round(art.getHeight() * scale), true);
    }

    private static void notifyChange() {
        Runnable change = onChange;
        if (change != null) MAIN.post(change);
    }

    private static String text(MediaMetadata meta, String first, String second) {
        if (meta == null) return null;
        String value = meta.getString(first);
        return value != null ? value : meta.getString(second);
    }

    private static String label(String pkg) {
        try {
            PackageManager pm = app.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    static synchronized void playPause() {
        if (controller == null) return;
        if (info.playing) controller.getTransportControls().pause(); else controller.getTransportControls().play();
    }

    static synchronized void next() { if (controller != null) controller.getTransportControls().skipToNext(); }

    static synchronized void previous() { if (controller != null) controller.getTransportControls().skipToPrevious(); }
}
