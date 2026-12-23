package com.mohamed.salah;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Plays the adhan from inside a foreground service, which is what lets the
 * sound arrive with the app closed and the phone locked. It stops on its own
 * when the recording ends, on the notification's stop action, or when the app
 * is opened and anything is tapped.
 */
public class AdhanService extends Service {

    static final String ACTION_STOP = "com.mohamed.salah.STOP";
    private static final int NOTE_ID = 7;
    private static final long MAX_MS = 6 * 60 * 1000L;   // a stuck player must not ring all night

    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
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
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            finish();
            return START_NOT_STICKY;
        }

        String name = intent != null ? intent.getStringExtra("name") : null;
        if (name == null || name.isEmpty()) name = "الصلاة";

        startForeground(NOTE_ID, notification(name));
        play(name);
        return START_NOT_STICKY;
    }

    private Notification notification(String name) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openApp = PendingIntent.getActivity(this, 1, open, flags);

        Intent stopIntent = new Intent(this, AdhanService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, Scheduler.CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle("أذان " + name)
                .setContentText("اضغط لإيقافه")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(true)
                .setContentIntent(openApp)
                .addAction(new Notification.Action.Builder(null, "إيقاف الأذان", stopPi).build());
        return b.build();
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

            AssetFileDescriptor afd = getAssets().openFd("adhan.mp3");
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
        } catch (Exception e) {
            finish();
        }
    }

    private void finish() {
        handler.removeCallbacks(guard);
        if (player != null) {
            try { if (player.isPlaying()) player.stop(); } catch (Exception ignored) { }
            try { player.release(); } catch (Exception ignored) { }
            player = null;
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
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
