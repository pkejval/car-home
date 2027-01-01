package cz.carhome;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The K706 tuner, driven through the vendor's MCU service as the built-in FM app does it. The service and
 * its listener exist only on the unit, hence reflection. Main thread only.
 */
final class QfRadio {
    static final String VENDOR_PACKAGE = "com.android.fmradio.ext";
    private static final int CMD_TUNER = 0xA0;
    private static final int PRESETS = TunerReport.PRESETS;
    private static final int REPORTS_KEPT = 60;
    private static final ArrayDeque<String> REPORTS = new ArrayDeque<>();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Object manager;
    private static Method send;
    private static Context app;
    private static MediaSession session;
    private static AudioFocusRequest focus;

    /** Frequency in hundredths of MHz (9340 = 93.40 MHz), 0 until the tuner reports or is told one. */
    static int frequency;
    static final int[] presets = new int[PRESETS];
    static String name = "";
    /** RDS radio text: most stations put the song playing there. */
    static String text = "";
    static boolean stereo;
    static boolean searching;
    /** As the tuner reports it; null until it has. */
    static Boolean alternativeFrequencies;
    private static boolean alternativeFrequenciesAsked;
    /** Why the tuner is unreachable, or what last arrived from it; for the screen's status line. */
    static String status = "";
    static Runnable onChange;

    private QfRadio() { }

    static boolean available(Context c) { return c.getSystemService("mcu_service") != null; }

    /** Registers for tuner reports once per process; false when this unit has no reachable MCU service. */
    static boolean connect(Context c) {
        if (manager != null) return true;
        app = c.getApplicationContext();
        frequency = Prefs.radioFrequency(app);
        name = Prefs.stationName(app, frequency);
        Object service = app.getSystemService("mcu_service");
        if (service == null) {
            status = "Služba tuneru v jednotce není dostupná";
            return false;
        }
        try {
            send = service.getClass().getMethod("RPC_SendMcuMsgData", byte.class, byte[].class, int.class);
            Class<?> listener = Class.forName("android.qf.mcu.McuListener");
            Object proxy = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener},
                    (self, method, args) -> {
                        switch (method.getName()) {
                            case "onMcuInfoChanged":
                                byte[] data = (byte[]) args[0];
                                // The MCU reports the whole car here; only the tuner's reports go further.
                                if (TunerReport.isTuner(data)) {
                                    byte[] copy = data.clone();
                                    MAIN.post(() -> receive(copy));
                                }
                                return null;
                            case "equals": return self == args[0];
                            case "hashCode": return System.identityHashCode(self);
                            case "toString": return "CarHomeRadio";
                            default: return null;
                        }
                    });
            service.getClass().getMethod("RPC_RequestMcuInfoChangedListener", listener).invoke(service, proxy);
            announce();
            manager = service;
            status = "Připojeno, čekám na data z tuneru";
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
            status = "Tuner nelze připojit: " + cause;
            Log.w(BootReceiver.TAG, status);
            return false;
        }
    }

    /** The vendor SDK names its package to the service before using it (transaction 1001). */
    @SuppressWarnings("PrivateApi")
    private static void announce() {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String.class).invoke(null, "mcu_service");
            if (binder == null) return;
            data.writeInterfaceToken(binder.getInterfaceDescriptor());
            data.writeString(app.getPackageName());
            binder.transact(1001, data, reply, 0);
        } catch (ReflectiveOperationException | android.os.RemoteException | RuntimeException e) {
            Log.w(BootReceiver.TAG, "Tuner announce failed: " + e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /**
     * Makes the radio the media source, so the steering wheel's next and previous go round the saved
     * stations, with the screen closed too, until another app takes the audio focus. Needs {@link #connect}.
     */
    static void takeKeys() {
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        if (session == null) {
            session = new MediaSession(app, "CarHomeRadio");
            session.setCallback(new MediaSession.Callback() {
                @Override public void onSkipToNext() { step(1); }
                @Override public void onSkipToPrevious() { step(-1); }
                @Override public void onPlay() { setMuted(false); }
                @Override public void onPause() { setMuted(true); }
            }, MAIN);
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(change -> {
                        if (change != AudioManager.AUDIOFOCUS_LOSS) return;
                        if (muted()) setMuted(false);   // whoever took over must be heard
                        session.setActive(false);
                    }, MAIN).build();
        }
        app.getSystemService(AudioManager.class).requestAudioFocus(focus);
        session.setActive(true);
        playbackState(muted());
        describe();
        playSilence(attributes);
    }

    /** Android hands media buttons to whoever played audio last; the tuner's sound does not count as ours. */
    private static void playSilence(AudioAttributes attributes) {
        short[] silence = new short[4410];
        try {
            AudioTrack track = new AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(silence.length * 2).build();
            track.write(silence, 0, silence.length);
            track.play();
            MAIN.postDelayed(track::release, 500);
        } catch (RuntimeException e) {
            Log.w(BootReceiver.TAG, "Silent track failed: " + e);
        }
    }

    /** Station and radio text for the home screen's player and anything else reading media sessions. */
    private static void describe() {
        if (session == null || frequency <= 0) return;
        String at = mhz(frequency) + " MHz";
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, name.isEmpty() ? at : name)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, !text.isEmpty() ? text : name.isEmpty() ? null : at)
                .build());
    }

    static String mhz(int hundredths) {
        return String.format(Locale.GERMANY, "%.1f", hundredths / 100f);
    }

    /** The saved stations; before any is saved, the tuner's own presets. */
    static List<Integer> stations() {
        List<Integer> list = Prefs.favouriteStations(app);
        if (list.isEmpty()) {
            for (int f : presets) if (f > 0 && !list.contains(f)) list.add(f);
        }
        return list;
    }

    /** Tunes the next (1) or previous (-1) station in the list, going round. */
    static void step(int direction) {
        List<Integer> list = stations();
        if (list.isEmpty()) return;
        int at = list.indexOf(frequency);
        tune(list.get(at < 0 ? 0 : (at + direction + list.size()) % list.size()));
    }

    static void tune(int hundredths) {
        if (!command(0x00, hundredths >> 8, hundredths)) return;
        show(hundredths);
        changed();
    }

    static void seek(boolean up) { command(up ? 0x02 : 0x01, 0, 0); }

    private static boolean command(int what, int a, int b) {
        if (manager == null) return false;
        byte[] payload = {(byte) what, (byte) a, (byte) b};
        try {
            send.invoke(manager, (byte) CMD_TUNER, payload, payload.length);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
            status = "Povel tuneru selhal: " + cause;
            changed();
            return false;
        }
    }

    /** Reports start with their type byte. They repeat, so only a change reaches the screen and the session. */
    private static void receive(byte[] d) {
        log(d);
        String before = state();
        switch (d[0] & 0xff) {
            case TunerReport.FLAGS:
                searching = TunerReport.searching(d);
                stereo = TunerReport.stereo(d);
                break;
            case TunerReport.BAND:
                int[] band = TunerReport.band(d);
                if (band == null) return;
                if (band[0] != frequency) show(band[0]);
                System.arraycopy(band, 1, presets, 0, PRESETS);
                break;
            case TunerReport.RDS:
                alternativeFrequencies = TunerReport.alternativeFrequencies(d);
                // Ask once for what the driver wants, so a tuner that ignores it is not toggled for ever.
                if (!alternativeFrequenciesAsked && alternativeFrequencies != Prefs.radioAlternatives(app)) {
                    alternativeFrequenciesAsked = true;
                    command(0x11, 0, 0);
                }
                break;
            case TunerReport.NAME:
                String ps = TunerReport.name(d);
                if (ps.isEmpty() || searching) return;
                name = ps;
                Prefs.setStationName(app, frequency, ps);
                break;
            case TunerReport.TEXT:
                if (searching) return;
                text = TunerReport.text(d);
                break;
            default:
                return;
        }
        status = "Tuner odpovídá";
        if (!state().equals(before)) changed();
    }

    /** The driver's choice to follow stations to their other frequencies; the command only toggles. */
    static void toggleAlternatives() {
        boolean wanted = alternativeFrequencies == null ? !Prefs.radioAlternatives(app) : !alternativeFrequencies;
        Prefs.setRadioAlternatives(app, wanted);
        command(0x11, 0, 0);
        changed();
    }

    /** The tuner has no mute of its own (the vendor app's does nothing), so the media volume is muted. */
    static void setMuted(boolean mute) {
        app.getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                mute ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, 0);
        playbackState(mute);
        changed();
    }

    static boolean muted() {
        return app != null && app.getSystemService(AudioManager.class).isStreamMute(AudioManager.STREAM_MUSIC);
    }

    private static void playbackState(boolean paused) {
        if (session == null) return;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)
                .setState(paused ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_PLAYING,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN, paused ? 0f : 1f)
                .build());
    }

    private static void log(byte[] d) {
        synchronized (REPORTS) {
            if (REPORTS.size() >= REPORTS_KEPT) REPORTS.removeFirst();
            REPORTS.add(SystemClock.elapsedRealtime() / 1000 + " " + VehicleRecord.hex(d));
        }
    }

    /** The last tuner reports with their time in seconds since boot, for the web administration. */
    static List<String> reports() {
        synchronized (REPORTS) {
            return new ArrayList<>(REPORTS);
        }
    }

    private static String state() {
        return frequency + "|" + searching + stereo + "|" + name + "|" + text + "|" + alternativeFrequencies + Arrays.toString(presets) + status;
    }

    private static void show(int hundredths) {
        frequency = hundredths;
        name = Prefs.stationName(app, hundredths);
        text = "";
        Prefs.setRadioFrequency(app, hundredths);
    }

    private static void changed() {
        describe();
        if (onChange != null) onChange.run();
    }
}
