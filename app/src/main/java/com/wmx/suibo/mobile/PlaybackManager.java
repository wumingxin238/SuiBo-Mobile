package com.wmx.suibo.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Surface;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Process-wide playback session shared by the foreground service and the
 * activity. The MediaPlayer deliberately lives here rather than in a View:
 * losing the TextureView's surface when the activity goes to the background
 * must not stop audio playback.
 *
 * <p>All entry points and MediaPlayer callbacks run on the main looper.</p>
 */
public final class PlaybackManager {
    public interface Listener {
        void onPlaybackChanged();
    }

    private static final String PREFS = "suibo_mobile";
    private static final String PREF_MODE = "playback_mode";
    private static final int ERROR_SKIP_DELAY_MS = 1800;

    private static PlaybackManager instance;

    private final Context appContext;
    private final SharedPreferences preferences;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<VideoItem> queue = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();
    private final ShuffleBag shuffleBag = new ShuffleBag(new Random());
    private final ArrayDeque<Integer> shuffleHistory = new ArrayDeque<>();

    private MediaPlayer player;
    private Surface surface;
    private int index = -1;
    private PlaybackMode mode = PlaybackMode.LOOP_ALL;
    private boolean prepared = false;
    private boolean loading = false;
    private boolean playWhenReady = false;
    private boolean errorActive = false;
    private boolean errorExhausted = false;
    private boolean completedSequentially = false;
    private boolean favoritesQueue = false;
    private boolean recentQueue = false;
    private boolean recordedForCurrentLoad = false;
    private float playbackSpeed = 1f;
    private boolean speedUnsupported = false;
    private int consecutiveErrors = 0;
    private int durationMs = 0;
    private int videoWidth = 0;
    private int videoHeight = 0;

    private final Runnable errorSkipRunnable = () -> {
        if (queue.isEmpty() || !errorActive || errorExhausted) return;
        int target = mode == PlaybackMode.SHUFFLE
                ? shuffleBag.next(index, queue.size())
                : QueueModel.next(index, queue.size());
        errorActive = false;
        index = Math.floorMod(target, queue.size());
        loadCurrent(true);
    };

    private PlaybackManager(Context context) {
        appContext = context.getApplicationContext();
        preferences = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = preferences.getString(PREF_MODE, PlaybackMode.LOOP_ALL.name());
        try {
            mode = PlaybackMode.valueOf(saved);
        } catch (IllegalArgumentException ignored) {
            mode = PlaybackMode.LOOP_ALL;
        }
        playbackSpeed = PlaybackPreferences.getSpeed(appContext);
    }

    public static synchronized PlaybackManager get(Context context) {
        if (instance == null) {
            instance = new PlaybackManager(context.getApplicationContext());
        }
        return instance;
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void notifyChanged() {
        for (Listener listener : new ArrayList<>(listeners)) {
            listener.onPlaybackChanged();
        }
    }

    public List<VideoItem> getQueue() {
        return queue;
    }

    public int getIndex() {
        return index;
    }

    public VideoItem getCurrentItem() {
        if (index < 0 || index >= queue.size()) return null;
        return queue.get(index);
    }

    public PlaybackMode getMode() {
        return mode;
    }

    public int getDuration() {
        return durationMs;
    }

    public int getVideoWidth() {
        return videoWidth;
    }

    public int getVideoHeight() {
        return videoHeight;
    }

    public float getPlaybackSpeed() {
        return playbackSpeed;
    }

    /** True after the device rejected a requested speed and playback fell back to 1×. */
    public boolean hasSpeedFallback() {
        return speedUnsupported;
    }

    public int getConsecutiveErrors() {
        return consecutiveErrors;
    }

    /** True while the current queue is loaded, playing, paused or waiting to retry. */
    public boolean hasActiveSession() {
        return getCurrentItem() != null && (prepared || loading || errorActive);
    }

    public boolean isPrepared() {
        return prepared;
    }

    public boolean isLoading() {
        return loading;
    }

    public boolean isPlaying() {
        if (!prepared || player == null) return false;
        try {
            return player.isPlaying();
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    public boolean hasError() {
        return errorActive;
    }

    public boolean isErrorExhausted() {
        return errorExhausted;
    }

    /** True after a sequential queue reaches its final item and waits for the user. */
    public boolean hasCompletedSequentially() {
        return completedSequentially;
    }

    public int getCurrentPosition() {
        if (!prepared || player == null) return 0;
        if (completedSequentially && durationMs > 0) {
            return Math.max(0, (int) Math.min(Integer.MAX_VALUE, durationMs));
        }
        try {
            return Math.max(0, player.getCurrentPosition());
        } catch (IllegalStateException ignored) {
            return 0;
        }
    }

    /** Loads a folder/favorites snapshot and starts at the selected item. */
    public void openQueue(List<VideoItem> videos, int startIndex, boolean autoPlay) {
        openQueue(videos, startIndex, autoPlay, false);
    }

    /**
     * @param favoritesOnly remembers that this snapshot is the Favorites view,
     *                      even when a different Activity re-attaches to it.
     */
    public void openQueue(List<VideoItem> videos, int startIndex, boolean autoPlay,
                          boolean favoritesOnly) {
        openQueue(videos, startIndex, autoPlay, favoritesOnly, false);
    }

    /**
     * @param recentOnly remembers that this snapshot is the Recent view, and
     *                   keeps that label when a player re-attaches to the session.
     */
    public void openQueue(List<VideoItem> videos, int startIndex, boolean autoPlay,
                          boolean favoritesOnly, boolean recentOnly) {
        mainHandler.removeCallbacks(errorSkipRunnable);
        releasePlayer();
        queue.clear();
        queue.addAll(videos);
        favoritesQueue = favoritesOnly && !queue.isEmpty();
        recentQueue = recentOnly && !queue.isEmpty();
        consecutiveErrors = 0;
        errorActive = false;
        errorExhausted = false;
        shuffleHistory.clear();
        if (queue.isEmpty()) {
            index = -1;
            loading = false;
            playWhenReady = false;
            durationMs = 0;
            notifyChanged();
            return;
        }
        index = Math.floorMod(startIndex, queue.size());
        shuffleBag.reset(queue.size(), index);
        loadCurrent(autoPlay);
    }

    /** Explicitly jumps to a queue entry (queue dialog / error recovery). */
    public void playAt(int position, boolean userSelection) {
        if (queue.isEmpty()) return;
        if (userSelection) resetErrorCount();
        errorActive = false;
        errorExhausted = false;
        shuffleHistory.clear();
        index = Math.floorMod(position, queue.size());
        shuffleBag.reset(queue.size(), index);
        loadCurrent(true);
    }

    private void loadCurrent(boolean autoPlay) {
        mainHandler.removeCallbacks(errorSkipRunnable);
        releasePlayer();
        VideoItem item = getCurrentItem();
        errorActive = false;
        errorExhausted = false;
        videoWidth = 0;
        videoHeight = 0;
        if (item == null) {
            loading = false;
            playWhenReady = false;
            durationMs = 0;
            notifyChanged();
            return;
        }
        loading = true;
        playWhenReady = autoPlay;
        recordedForCurrentLoad = false;
        durationMs = Math.max(0L, item.durationMs) > Integer.MAX_VALUE
                ? Integer.MAX_VALUE : (int) Math.max(0L, item.durationMs);
        notifyChanged();

        final MediaPlayer next = new MediaPlayer();
        player = next;
        try {
            next.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build());
            next.setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK);
            next.setDataSource(appContext, item.uri, null);
            if (surface != null && surface.isValid()) next.setSurface(surface);
            next.setOnVideoSizeChangedListener((mp, width, height) -> {
                if (mp != player) return;
                videoWidth = width;
                videoHeight = height;
                notifyChanged();
            });
            next.setOnPreparedListener(this::onPrepared);
            next.setOnCompletionListener(this::onCompletion);
            next.setOnErrorListener((mp, what, extra) -> {
                if (mp != player) return true;
                handlePlayerError();
                return true;
            });
            next.prepareAsync();
        } catch (Exception ignored) {
            if (next == player) handlePlayerError();
        }
    }

    private void onPrepared(MediaPlayer mp) {
        if (mp != player) return;
        prepared = true;
        loading = false;
        errorActive = false;
        errorExhausted = false;
        consecutiveErrors = 0;
        int actualDuration = 0;
        try {
            actualDuration = mp.getDuration();
        } catch (IllegalStateException ignored) {
        }
        if (actualDuration > 0) durationMs = actualDuration;
        videoWidth = mp.getVideoWidth();
        videoHeight = mp.getVideoHeight();
        if (playWhenReady) {
            if (!applySpeed(mp)) {
                speedUnsupported = true;
                playbackSpeed = 1f;
                PlaybackPreferences.setSpeed(appContext, 1f);
            }
            try {
                mp.start();
                recordPlaybackStart();
            } catch (IllegalStateException error) {
                handlePlayerError();
                return;
            }
        }
        notifyChanged();
    }

    /** True while the active queue is a snapshot of the Favorites view. */
    public boolean isFavoritesQueue() {
        return favoritesQueue;
    }

    /** True while the active queue is a snapshot of the Recent view. */
    public boolean isRecentQueue() {
        return recentQueue;
    }

    private void recordPlaybackStart() {
        if (recordedForCurrentLoad) return;
        VideoItem item = getCurrentItem();
        if (item == null) return;
        recordedForCurrentLoad = true;
        RecentPlaybackStore.record(appContext, item.id);
    }

    private void onCompletion(MediaPlayer mp) {
        if (mp != player || queue.isEmpty()) return;
        if (mode == PlaybackMode.LOOP_ONE) {
            loadCurrent(true);
            return;
        }
        if (mode == PlaybackMode.SEQUENTIAL && index == queue.size() - 1) {
            playWhenReady = false;
            completedSequentially = true;
            notifyChanged();
            return;
        }
        advanceAutomatically();
    }

    private void advanceAutomatically() {
        int target;
        if (mode == PlaybackMode.SHUFFLE) {
            shuffleHistory.push(index);
            target = shuffleBag.next(index, queue.size());
        } else {
            target = QueueModel.next(index, queue.size());
        }
        index = Math.floorMod(target, queue.size());
        loadCurrent(true);
    }

    /** Pause/resume; also retries a stopped or failed current track. */
    public void toggle() {
        if (queue.isEmpty()) return;
        if (isPlaying()) {
            pause();
        } else if (prepared) {
            play();
        } else if (loading) {
            playWhenReady = true;
            notifyChanged();
        } else {
            resetErrorCount();
            loadCurrent(true);
        }
    }

    public void play() {
        if (queue.isEmpty()) return;
        if (!prepared) {
            if (!loading) {
                resetErrorCount();
                loadCurrent(true);
            } else if (!playWhenReady) {
                playWhenReady = true;
                notifyChanged();
            }
            return;
        }
        playWhenReady = true;
        try {
            if (player != null && !player.isPlaying()) {
                if (completedSequentially) {
                    player.seekTo(0);
                    completedSequentially = false;
                }
                if (!applySpeed(player)) {
                    speedUnsupported = true;
                    playbackSpeed = 1f;
                    PlaybackPreferences.setSpeed(appContext, 1f);
                }
                player.start();
                recordPlaybackStart();
            }
        } catch (IllegalStateException error) {
            handlePlayerError();
            return;
        }
        notifyChanged();
    }

    public void pause() {
        playWhenReady = false;
        if (prepared && player != null) {
            try {
                if (player.isPlaying()) player.pause();
            } catch (IllegalStateException ignored) {
            }
        }
        notifyChanged();
    }

    /** Manual next ignores single-repeat: the user always moves to another item. */
    public void nextManual() {
        if (queue.isEmpty()) return;
        resetErrorCount();
        int target;
        if (mode == PlaybackMode.SHUFFLE) {
            shuffleHistory.push(index);
            target = shuffleBag.next(index, queue.size());
        } else {
            target = QueueModel.next(index, queue.size());
        }
        moveTo(target, false);
    }

    public void previousManual() {
        if (queue.isEmpty()) return;
        resetErrorCount();
        int target;
        if (mode == PlaybackMode.SHUFFLE && !shuffleHistory.isEmpty()) {
            target = shuffleHistory.pop();
        } else if (mode == PlaybackMode.SHUFFLE) {
            target = shuffleBag.next(index, queue.size());
        } else {
            target = QueueModel.previous(index, queue.size());
        }
        moveTo(target, false);
    }

    private void moveTo(int target, boolean resetNavigation) {
        errorActive = false;
        errorExhausted = false;
        index = Math.floorMod(target, queue.size());
        if (resetNavigation) {
            shuffleHistory.clear();
            shuffleBag.reset(queue.size(), index);
        }
        loadCurrent(true);
    }

    public void seekTo(int position) {
        if (!prepared || player == null) return;
        try {
            player.seekTo(Math.max(0, position));
            completedSequentially = false;
            notifyChanged();
        } catch (IllegalStateException ignored) {
        }
    }

    public void setMode(PlaybackMode nextMode) {
        if (nextMode == null || nextMode == mode) return;
        mode = nextMode;
        preferences.edit().putString(PREF_MODE, mode.name()).apply();
        shuffleHistory.clear();
        if (mode == PlaybackMode.SHUFFLE && !queue.isEmpty()) {
            shuffleBag.reset(queue.size(), index);
        }
        notifyChanged();
    }

    public void cycleMode() {
        setMode(mode.next());
    }

    /**
     * Changes speed for the live session and remembers it for the next item/launch.
     * Parameters are applied at start (or while already playing), never while paused:
     * some MediaPlayer implementations unexpectedly resume on setPlaybackParams().
     */
    public boolean setPlaybackSpeed(float requested) {
        float nextSpeed = PlaybackPreferences.normalizeSpeed(requested);
        speedUnsupported = false;
        if (prepared && player != null && isPlaying()) {
            float previous = playbackSpeed;
            playbackSpeed = nextSpeed;
            if (!applySpeed(player)) {
                playbackSpeed = previous;
                if (!applySpeed(player)) {
                    playbackSpeed = 1f;
                    applySpeed(player);
                    PlaybackPreferences.setSpeed(appContext, 1f);
                }
                speedUnsupported = true;
                notifyChanged();
                return false;
            }
        } else {
            playbackSpeed = nextSpeed;
        }
        PlaybackPreferences.setSpeed(appContext, playbackSpeed);
        notifyChanged();
        return true;
    }

    private boolean applySpeed(MediaPlayer target) {
        if (target == null) return false;
        try {
            PlaybackParams params = target.getPlaybackParams();
            if (params == null) params = new PlaybackParams();
            params.setSpeed(playbackSpeed).setPitch(1f);
            target.setPlaybackParams(params);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void resetErrorCount() {
        consecutiveErrors = 0;
        errorActive = false;
        errorExhausted = false;
        mainHandler.removeCallbacks(errorSkipRunnable);
    }

    private void handlePlayerError() {
        mainHandler.removeCallbacks(errorSkipRunnable);
        releasePlayer();
        loading = false;
        errorActive = true;
        playWhenReady = false;
        consecutiveErrors++;
        errorExhausted = queue.size() <= 1 || consecutiveErrors >= queue.size();
        if (!errorExhausted && queue.size() > 1) {
            mainHandler.postDelayed(errorSkipRunnable, ERROR_SKIP_DELAY_MS);
        }
        notifyChanged();
    }

    private void releasePlayer() {
        prepared = false;
        completedSequentially = false;
        if (player != null) {
            MediaPlayer old = player;
            player = null;
            old.setOnPreparedListener(null);
            old.setOnCompletionListener(null);
            old.setOnErrorListener(null);
            old.setOnVideoSizeChangedListener(null);
            try {
                old.setSurface(null);
            } catch (Exception ignored) {
            }
            try {
                old.stop();
            } catch (Exception ignored) {
            }
            try {
                old.release();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Attaches the visible TextureView surface. This may replace the surface
     * of an already playing MediaPlayer during a mini <-> fullscreen handoff.
     */
    public void attachSurface(Surface next) {
        if (next == null || !next.isValid() || next == surface) return;
        surface = next;
        if (player != null) {
            try {
                player.setSurface(next);
            } catch (IllegalStateException ignored) {
            }
        }
    }

    /**
     * Forgets a view's old sink without detaching the native MediaPlayer.
     *
     * <p>Calling setSurface(null) while a video decoder is alive makes some
     * Android 14 MediaPlayer implementations shut the decoder down. A later
     * setSurface() then arrives with no video decoder and playback freezes on
     * a black frame. Keep the native sink until the next valid view attaches
     * (or until releasePlayer()/stopPlayback() owns teardown).</p>
     */
    public void detachSurface(Surface lost) {
        if (lost != null && surface != lost) return;
        surface = null;
    }

    /** User pressed Back or notification Stop; gallery can open a fresh queue. */
    public void stopPlayback() {
        mainHandler.removeCallbacks(errorSkipRunnable);
        releasePlayer();
        loading = false;
        playWhenReady = false;
        errorActive = false;
        errorExhausted = false;
        consecutiveErrors = 0;
        queue.clear();
        index = -1;
        favoritesQueue = false;
        recentQueue = false;
        shuffleHistory.clear();
        notifyChanged();
    }
}
