package com.mohamed.salah;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.database.ContentObserver;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

/**
 * Plays the adhan from a foreground service, which is what lets the sound arrive
 * with the app closed and the phone locked.
 *
 * Three ways to stop it, and all three work without opening anything:
 *   - the media controls on the lock screen, which this registers a MediaSession
 *     for, so the stop button is there without expanding the notification;
 *   - the stop action on the notification itself;
 *   - the volume keys. A change to the media volume while the adhan plays ends
 *     it, which is what a hand reaching for the phone at five in the morning
 *     does first. One limit worth knowing: if the volume is already at the top
 *     and he presses up again, nothing changes, so nothing is delivered.
 */
public class AdhanService extends Service {

    static final String ACTION_STOP = "com.mohamed.salah.STOP";
    private static final int NOTE_ID = 7;
    private static final long MAX_MS = 6 * 60 * 1000L;   // a stuck player must not ring all night

    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private MediaSession session;
    private ContentObserver volume;
    private boolean finishing = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable guard = new Runnable() {
        @Override public void run() { finish(); }
    };

    static void stop(Context c) {
        Intent i = new Intent(c, AdhanService.class);
        i.setAction(ACTION_STOP);
        c.startService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        session = new MediaSession(this, "salah-adhan");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onStop() { finish(); }
            @Override public void onPause() { finish(); }
        });
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finish();
            return START_NOT_STICKY;
        }

        String name = intent != null ? intent.getStringExtra("name") : null;
        if (name == null || name.isEmpty()) name = "الصلاة";

        finishing = false;
        startForeground(NOTE_ID, notification(name));
        watchVolume();
        play(name);
        return START_NOT_STICKY;
    }

    /** A volume key press moves the media volume, and that is what we listen for. */
    private void watchVolume() {
        if (volume != null) return;
        volume = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean selfChange) { finish(); }
        };
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor("volume_music"), false, volume);
    }

    private Notification notification(String name) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openApp = PendingIntent.getActivity(this, 1, open, flags);

        Intent stopIntent = new Intent(this, AdhanService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, flags);

        Notification.Action stopAction =
                new Notification.Action.Builder(null, "إيقاف الأذان", stopPi).build();

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, Scheduler.CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("أذان " + name)
                .setContentText("اضغط لإيقافه")
                .setSmallIcon(R.drawable.ic_stat_adhan)
                .setOngoing(true)
                .setContentIntent(openApp)
                .addAction(stopAction);

        // Media style, with the stop action in the compact view, is what puts a
        // control on the lock screen and in the media carousel without a swipe.
        Notification.MediaStyle style = new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0);
        b.setStyle(style);
        return b.build();
    }

    /**
     * الفجر له تسجيله، وفيه «الصلاة خير من النوم». باقي الصلوات على التسجيل
     * القديم. الاختيار جاي من شيت الإعدادات في الصفحة، والافتراضي شغال.
     */
    private String assetFor(String name) {
        String n = name == null ? "" : name.trim();
        boolean fajr = n.contains("الفجر") || "fajr".equalsIgnoreCase(n);
        if (!fajr) return "adhan.mp3";
        boolean want = getSharedPreferences(Scheduler.PREFS, MODE_PRIVATE)
                .getBoolean("fajrAdhan", true);
        if (!want) return "adhan.mp3";
        String found = fajrAsset();
        return found != null ? found : "adhan.mp3";
    }

    /**
     * تسجيل الفجر جوّا الحزمة. بيتدور عليه بدل ما اسمه يكون مكتوب: النسخة اللي
     * بتترفع من الويب ممكن تنزل باسم «adhan-fajr (2).mp3»، والاسم اللي صح في
     * بناء يبقى غلط في اللي بعده.
     */
    private String fajrAsset() {
        for (String fixed : new String[] { "adhan-fajr.mp3", "adhan_fajr.mp3" }) {
            try {
                getAssets().openFd(fixed).close();
                return fixed;
            } catch (Exception ignored) { /* keep looking */ }
        }
        try {
            for (String f : getAssets().list("")) {
                if (f.startsWith("adhan") && f.contains("fajr")) return f;
            }
        } catch (Exception ignored) { /* no list, no Fajr recording */ }
        return null;
    }

    private void play(String name) {
        try {
            audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (audio != null) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                if (Build.VERSION.SDK_INT >= 26) {
                    focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(attrs)
                            .build();
                    audio.requestAudioFocus(focus);
                } else {
                    audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                }
            }

            AssetFileDescriptor afd;
            try {
                afd = getAssets().openFd(assetFor(name));
            } catch (Exception e) {
                // ملف ناقص في حزمة قديمة ما يمنعش الأذان نفسه.
                afd = getAssets().openFd("adhan.mp3");
            }
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { finish(); }
            });
            player.prepare();
            player.start();
            handler.postDelayed(guard, MAX_MS);

            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "أذان " + name)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "مواقيت الصلاة")
                    .build());
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_STOP | PlaybackState.ACTION_PAUSE)
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                    .build());
        } catch (Exception e) {
            finish();
        }
    }

    private void finish() {
        if (finishing) return;
        finishing = true;

        handler.removeCallbacks(guard);
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (volume != null) {
            try { getContentResolver().unregisterContentObserver(volume); } catch (Exception ignored) { }
            volume = null;
        }
        if (session != null) {
            try {
                session.setPlaybackState(new PlaybackState.Builder()
                        .setState(PlaybackState.STATE_STOPPED, 0, 0f)
                        .build());
                session.setActive(false);
                session.release();
            } catch (Exception ignored) { }
            session = null;
        }
        if (audio != null) {
            if (Build.VERSION.SDK_INT >= 26 && focus != null) audio.abandonAudioFocusRequest(focus);
            else audio.abandonAudioFocus(null);
            audio = null;
        }
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(guard);
        if (player != null) {
            try { player.release(); } catch (Exception ignored) { }
            player = null;
        }
        if (session != null) {
            try { session.release(); } catch (Exception ignored) { }
            session = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
