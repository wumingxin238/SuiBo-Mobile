package com.wmx.suibo.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;

/**
 * Foreground media-playback service. It keeps the process alive and exposes
 * lock-screen / notification controls while the gallery or player is not in
 * the foreground. Playback itself belongs to PlaybackManager so the view can
 * be destroyed and recreated without interrupting audio.
 */
public class PlaybackService extends Service {
    public static final String ACTION_START = "com.wmx.suibo.mobile.action.START";
    public static final String ACTION_TOGGLE = "com.wmx.suibo.mobile.action.TOGGLE";
    public static final String ACTION_NEXT = "com.wmx.suibo.mobile.action.NEXT";
    public static final String ACTION_PREVIOUS = "com.wmx.suibo.mobile.action.PREVIOUS";
    public static final String ACTION_CYCLE_MODE = "com.wmx.suibo.mobile.action.CYCLE_MODE";
    public static final String ACTION_STOP = "com.wmx.suibo.mobile.action.STOP";

    private static final String CHANNEL_ID = "suibo_playback";
    private static final int NOTIFICATION_ID = 4201;

    private PlaybackManager manager;
    private MediaSession mediaSession;
    private NotificationManager notificationManager;
    private boolean foregroundStarted = false;

    private final PlaybackManager.Listener playbackListener = this::onPlaybackChanged;

    /** Starts the playback session in the foreground from a visible activity. */
    public static void start(Context context) {
        Intent intent = new Intent(context, PlaybackService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    /** Explicitly stops playback and removes the notification (Back / Stop). */
    public static void stop(Context context) {
        PlaybackManager.get(context).stopPlayback();
        context.stopService(new Intent(context, PlaybackService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        manager = PlaybackManager.get(this);
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        createNotificationChannel();
        mediaSession = new MediaSession(this, "SuiboPlayback");
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                manager.play();
            }

            @Override
            public void onPause() {
                manager.pause();
            }

            @Override
            public void onSkipToNext() {
                manager.nextManual();
            }

            @Override
            public void onSkipToPrevious() {
                manager.previousManual();
            }

            @Override
            public void onStop() {
                stopFromUser();
            }

            @Override
            public void onSeekTo(long position) {
                manager.seekTo((int) Math.max(0L, position));
            }

            @Override
            public void onCustomAction(String action, Bundle extras) {
                if (ACTION_CYCLE_MODE.equals(action)) manager.cycleMode();
            }
        });
        mediaSession.setActive(true);
        manager.addListener(playbackListener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (action != null) {
            switch (action) {
                case ACTION_TOGGLE:
                    manager.toggle();
                    break;
                case ACTION_NEXT:
                    manager.nextManual();
                    break;
                case ACTION_PREVIOUS:
                    manager.previousManual();
                    break;
                case ACTION_CYCLE_MODE:
                    manager.cycleMode();
                    break;
                case ACTION_STOP:
                    stopFromUser();
                    return START_NOT_STICKY;
                case ACTION_START:
                default:
                    break;
            }
        }
        if (manager.getCurrentItem() == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!foregroundStarted) {
            startForeground(NOTIFICATION_ID, buildNotification());
            foregroundStarted = true;
        }
        onPlaybackChanged();
        return START_NOT_STICKY;
    }

    private void stopFromUser() {
        if (manager != null) {
            manager.removeListener(playbackListener);
            manager.stopPlayback();
        }
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundStarted = false;
        }
        stopSelf();
    }

    private void onPlaybackChanged() {
        if (manager == null || manager.getCurrentItem() == null) return;
        updateMediaSession();
        Notification notification = buildNotification();
        if (!foregroundStarted) {
            startForeground(NOTIFICATION_ID, notification);
            foregroundStarted = true;
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification);
        }
    }

    private void updateMediaSession() {
        if (mediaSession == null) return;
        VideoItem item = manager.getCurrentItem();
        if (item == null) {
            mediaSession.setMetadata(null);
            mediaSession.setPlaybackState(new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f).build());
            return;
        }
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, item.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, item.album)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, getString(R.string.app_name));
        if (manager.getDuration() > 0) {
            metadata.putLong(MediaMetadata.METADATA_KEY_DURATION, manager.getDuration());
        }
        mediaSession.setMetadata(metadata.build());

        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_SEEK_TO;
        int state;
        float speed = 0f;
        if (manager.hasError()) {
            state = PlaybackState.STATE_ERROR;
        } else if (manager.isLoading()) {
            state = PlaybackState.STATE_BUFFERING;
        } else if (manager.isPlaying()) {
            state = PlaybackState.STATE_PLAYING;
            speed = manager.getPlaybackSpeed();
        } else {
            state = PlaybackState.STATE_PAUSED;
        }
        PlaybackState.Builder builder = new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, manager.getCurrentPosition(), speed);
        // Android 13+ builds the system media controls from the session
        // PlaybackState, so expose the mode action there as well as in the
        // legacy notification action list.
        builder.addCustomAction(new PlaybackState.CustomAction.Builder(
                ACTION_CYCLE_MODE,
                getString(R.string.notification_mode, modeLabel(manager.getMode())),
                modeIcon(manager.getMode())).build());
        if (state == PlaybackState.STATE_ERROR) {
            builder.setErrorMessage(getString(R.string.player_error_single));
        }
        mediaSession.setPlaybackState(builder.build());
    }

    private Notification buildNotification() {
        VideoItem item = manager.getCurrentItem();
        String title = item != null ? item.title : getString(R.string.app_name);
        String album = item != null ? item.album : "";
        boolean playing = manager.isPlaying();
        String status = getString(playing ? R.string.player_pause : R.string.player_play);
        String mode = modeLabel(manager.getMode());
        String text = getString(R.string.notification_status,
                getString(playing ? R.string.notification_playing : R.string.notification_paused),
                mode);
        if (manager.getPlaybackSpeed() != 1f) {
            text += " · " + PlaybackPreferences.formatSpeed(manager.getPlaybackSpeed());
        }

        Intent openIntent = new Intent(this, PlayerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Action previous = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_skip_previous),
                getString(R.string.player_previous),
                actionPending(ACTION_PREVIOUS, 1)).build();
        Notification.Action toggle = new Notification.Action.Builder(
                Icon.createWithResource(this, playing ? R.drawable.ic_pause : R.drawable.ic_play),
                status, actionPending(ACTION_TOGGLE, 2)).build();
        Notification.Action next = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_skip_next),
                getString(R.string.player_next),
                actionPending(ACTION_NEXT, 3)).build();
        Notification.Action modeAction = new Notification.Action.Builder(
                Icon.createWithResource(this, modeIcon(manager.getMode())),
                getString(R.string.notification_mode, mode),
                actionPending(ACTION_CYCLE_MODE, 5)).build();
        Notification.Action stop = new Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_notification_stop),
                getString(R.string.notification_stop),
                actionPending(ACTION_STOP, 4)).build();

        Notification.MediaStyle style = new Notification.MediaStyle()
                .setMediaSession(mediaSession.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(album)
                .setContentIntent(openPending)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setColor(getColor(R.color.coral))
                .addAction(previous)
                .addAction(toggle)
                .addAction(next)
                .addAction(modeAction)
                .addAction(stop)
                .setStyle(style);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    private PendingIntent actionPending(String action, int requestCode) {
        Intent intent = new Intent(this, PlaybackService.class).setAction(action);
        return PendingIntent.getService(this, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private String modeLabel(PlaybackMode mode) {
        switch (mode) {
            case LOOP_ONE:
                return getString(R.string.mode_loop_one);
            case SHUFFLE:
                return getString(R.string.mode_shuffle);
            case SEQUENTIAL:
                return getString(R.string.mode_sequential);
            case LOOP_ALL:
            default:
                return getString(R.string.mode_loop_all);
        }
    }

    private int modeIcon(PlaybackMode mode) {
        switch (mode) {
            case LOOP_ONE:
                return R.drawable.ic_mode_loop_one;
            case SHUFFLE:
                return R.drawable.ic_mode_shuffle;
            case SEQUENTIAL:
                return R.drawable.ic_mode_sequential;
            case LOOP_ALL:
            default:
                return R.drawable.ic_mode_loop_all;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.notification_channel_description));
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notificationManager.createNotificationChannel(channel);
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Intentionally keep playing when the activity is removed from Recents.
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        if (manager != null) manager.removeListener(playbackListener);
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundStarted = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
