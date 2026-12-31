package com.wmx.suibo.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Foreground video controls for the shared PlaybackManager session.
 *
 * <p>The media player is owned by PlaybackService/PlaybackManager, not by this
 * Activity. Leaving the screen detaches only the TextureView surface; sound
 * and playback position continue in the background.</p>
 */
public class PlayerActivity extends Activity {
    public static final String EXTRA_ALBUM = "album";
    public static final String EXTRA_START_ID = "start_video_id";
    public static final String EXTRA_FAVORITES_ONLY = "favorites_only";
    public static final String EXTRA_RECENT_ONLY = "recent_only";

    private static final String PREFS = "suibo_mobile";
    private static final String PREF_GESTURE_HINT = "gesture_hint_shown";
    private static final String STATE_FAVORITE_CONTEXT = "favorite_queue_context";
    private static final int HIDE_CONTROLS_DELAY_MS = 3200;

    private FrameLayout playerRoot;
    private SuiboVideoView videoView;
    private FrameLayout controlsRoot;
    private ImageButton backButton;
    private ImageButton favoriteButton;
    private ImageButton moreButton;
    private TextView playerTitle;
    private TextView playerAlbum;
    private LinearLayout playerTopContainer;
    private TextView phoneBatteryText;
    private TextView playerClock;
    private LinearLayout playlistButton;
    private TextView queueCounter;
    private ImageButton prevButton;
    private ImageButton playButton;
    private ImageButton nextButton;
    private ImageButton modeButton;
    private SeekBar seekBar;
    private TextView currentTime;
    private TextView totalTime;
    private ImageView centerPlay;
    private LinearLayout scrubOverlay;
    private TextView scrubDirection;
    private TextView scrubTime;
    private ProgressBar scrubProgress;
    private ImageView actionHud;
    private TextView gestureValueHud;
    private ProgressBar loadingSpinner;
    private TextView errorText;
    private TextView gestureHint;

    private PlaybackManager playback;
    private PlayerStatusMonitor statusMonitor;
    private boolean favoriteQueueContext = false;
    private boolean recentQueueContext = false;
    private boolean scrubbing = false;
    private boolean seekTracking = false;
    private boolean wasPlayingBeforeScrub = false;
    private long scrubStartPositionMs = 0L;
    private long lastScrubTargetMs = 0L;
    private float downX = 0f;
    private float downY = 0f;
    private int touchSlop = 0;
    private AlertDialog queueDialog;
    private GestureDetector gestureDetector;
    private final PlayerGestureEngine gestureEngine = new PlayerGestureEngine();
    private PlayerGestureEngine.Gesture activeGesture = PlayerGestureEngine.Gesture.NONE;
    private boolean verticalGestureAdjusting = false;
    private int verticalStartPercent = 0;

    private boolean activityResumed = false;
    private boolean stopping = false;
    private boolean lastPrepared = false;
    private boolean lastPlaying = false;
    private boolean lastCompletedSequentially = false;
    private long lastObservedItemId = Long.MIN_VALUE;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final PlaybackManager.Listener playbackListener = this::onPlaybackChanged;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (playback != null && playback.isPrepared() && !scrubbing && !seekTracking) {
                int duration = playback.getDuration();
                int position = playback.getCurrentPosition();
                if (duration > 0) position = Math.min(position, duration);
                currentTime.setText(TimeUtils.formatDuration(position));
                seekBar.setProgress(ScrubEngine.progressOf(position, duration));
            }
            if (!isFinishing() && !isDestroyed()) handler.postDelayed(this, 250L);
        }
    };

    private final Runnable hideControlsRunnable = () -> {
        if (playback != null && playback.isPlaying()
                && !scrubbing && !seekTracking) {
            hideControlsAnimated();
        }
    };

    private final Runnable hideHudRunnable = () -> actionHud.animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction(() -> {
                if (actionHud.getAlpha() < 0.05f) actionHud.setVisibility(View.GONE);
            })
            .start();

    private final Runnable hideValueHudRunnable = () -> gestureValueHud.animate()
            .alpha(0f)
            .setDuration(220L)
            .withEndAction(() -> {
                if (gestureValueHud.getAlpha() < 0.05f) gestureValueHud.setVisibility(View.GONE);
            })
            .start();

    private final Runnable hideGestureHintRunnable = () -> gestureHint.animate()
            .alpha(0f)
            .setDuration(450L)
            .withEndAction(() -> {
                gestureHint.setVisibility(View.GONE);
                gestureHint.setAlpha(1f);
            })
            .start();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);
        enterImmersiveMode();
        getWindow().getDecorView().postDelayed(this::enterImmersiveMode, 350L);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        bindViews();
        applyTopBarInsets();
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        gestureDetector = new GestureDetector(this, new PlayerGestureListener());
        gestureDetector.setIsLongpressEnabled(false);
        playerRoot.setOnTouchListener(this::onPlayerTouch);

        playback = PlaybackManager.get(this);
        applyOrientationPreference();
        videoView.setScaleMode(PlaybackPreferences.getScaleMode(this));
        videoView.setSurfaceListener(new SuiboVideoView.SurfaceListener() {
            @Override
            public void onSurfaceAvailable(Surface surface) {
                if (playback == null) return;
                playback.attachSurface(surface);
                videoView.setVideoSize(playback.getVideoWidth(), playback.getVideoHeight());
            }

            @Override
            public void onSurfaceDestroyed(Surface surface) {
                if (playback != null) playback.detachSurface(surface);
            }
        });
        bindListeners();

        if (!openOrAttachSession(savedInstanceState)) return;
        playback.addListener(playbackListener);
        PlaybackService.start(this);
        refreshPlaybackUi();
        handler.postDelayed(progressTicker, 250L);
        showGestureHintIfNeeded();
    }

    private void bindViews() {
        playerRoot = findViewById(R.id.playerRoot);
        videoView = findViewById(R.id.videoView);
        controlsRoot = findViewById(R.id.controlsRoot);
        backButton = findViewById(R.id.backButton);
        favoriteButton = findViewById(R.id.favoriteButton);
        moreButton = findViewById(R.id.moreButton);
        playerTitle = findViewById(R.id.playerTitle);
        playerAlbum = findViewById(R.id.playerAlbum);
        playerTopContainer = findViewById(R.id.playerTopContainer);
        phoneBatteryText = findViewById(R.id.phoneBatteryText);
        playerClock = findViewById(R.id.playerClock);
        playlistButton = findViewById(R.id.playlistButton);
        queueCounter = findViewById(R.id.queueCounter);
        prevButton = findViewById(R.id.prevButton);
        playButton = findViewById(R.id.playButton);
        nextButton = findViewById(R.id.nextButton);
        modeButton = findViewById(R.id.modeButton);
        seekBar = findViewById(R.id.seekBar);
        currentTime = findViewById(R.id.currentTime);
        totalTime = findViewById(R.id.totalTime);
        centerPlay = findViewById(R.id.centerPlay);
        scrubOverlay = findViewById(R.id.scrubOverlay);
        scrubDirection = findViewById(R.id.scrubDirection);
        scrubTime = findViewById(R.id.scrubTime);
        scrubProgress = findViewById(R.id.scrubProgress);
        actionHud = findViewById(R.id.actionHud);
        gestureValueHud = findViewById(R.id.gestureValueHud);
        loadingSpinner = findViewById(R.id.loadingSpinner);
        errorText = findViewById(R.id.errorText);
        gestureHint = findViewById(R.id.gestureHint);
    }

    @SuppressWarnings("deprecation")
    private void applyTopBarInsets() {
        playerTopContainer.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            int top;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets insets = windowInsets.getInsets(
                        WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
                top = insets.top;
            } else {
                top = windowInsets.getSystemWindowInsetTop();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    DisplayCutout cutout = windowInsets.getDisplayCutout();
                    if (cutout != null) top = Math.max(top, cutout.getSafeInsetTop());
                }
            }
            if (view.getPaddingTop() != top) {
                view.setPadding(view.getPaddingLeft(), top, view.getPaddingRight(),
                        view.getPaddingBottom());
            }
            return windowInsets;
        });
        playerTopContainer.requestApplyInsets();
    }

    private void refreshStatusStrip() {
        if (statusMonitor == null) return;
        phoneBatteryText.setText(statusMonitor.phoneText());
        playerClock.setText(statusMonitor.clockText());
    }

    /**
     * A notification tap attaches to the live session. A video click from the
     * gallery carries EXTRA_START_ID and deliberately opens a fresh queue.
     */
    private boolean openOrAttachSession(Bundle savedInstanceState) {
        boolean hasStartId = getIntent().hasExtra(EXTRA_START_ID);
        boolean attachExisting = playback.hasActiveSession()
                && (savedInstanceState != null || !hasStartId);
        if (attachExisting) {
            favoriteQueueContext = playback.isFavoritesQueue();
            recentQueueContext = playback.isRecentQueue();
            return true;
        }

        favoriteQueueContext = getIntent().getBooleanExtra(EXTRA_FAVORITES_ONLY, false);
        recentQueueContext = getIntent().getBooleanExtra(EXTRA_RECENT_ONLY, false);
        List<VideoItem> loaded;
        try {
            if (recentQueueContext) {
                loaded = RecentPlaybackStore.select(
                        VideoRepository.query(this), RecentPlaybackStore.load(this));
            } else if (favoriteQueueContext) {
                loaded = FavoriteStore.filter(
                        VideoRepository.query(this), FavoriteStore.load(this));
            } else {
                loaded = VideoRepository.queryByAlbum(this, getIntent().getStringExtra(EXTRA_ALBUM));
            }
        } catch (Exception exception) {
            Toast.makeText(this, R.string.loading_failed, Toast.LENGTH_SHORT).show();
            finish();
            return false;
        }
        if (loaded.isEmpty()) {
            int message = recentQueueContext ? R.string.recent_empty_count
                    : favoriteQueueContext ? R.string.favorites_empty_count
                    : R.string.player_missing;
            Toast.makeText(this, message,
                    Toast.LENGTH_SHORT).show();
            finish();
            return false;
        }

        long startId = getIntent().getLongExtra(EXTRA_START_ID, -1L);
        int startIndex = 0;
        for (int i = 0; i < loaded.size(); i++) {
            if (loaded.get(i).id == startId) {
                startIndex = i;
                break;
            }
        }
        playback.openQueue(new ArrayList<>(loaded), startIndex, true,
                favoriteQueueContext, recentQueueContext);
        if (!playback.hasActiveSession()) {
            Toast.makeText(this, R.string.player_missing, Toast.LENGTH_SHORT).show();
            finish();
            return false;
        }
        return true;
    }

    private void bindListeners() {
        backButton.setOnClickListener(v -> requestExitFromFullscreen());
        playlistButton.setOnClickListener(v -> openQueueDialog());
        favoriteButton.setOnClickListener(v -> toggleFavorite());
        moreButton.setOnClickListener(v -> showMoreMenu());
        modeButton.setOnClickListener(v -> cycleMode());

        playButton.setOnClickListener(v -> {
            if (!playback.isPrepared()) {
                playback.toggle();
            } else {
                setUserPlayback(!playback.isPlaying(), false);
            }
        });
        prevButton.setOnClickListener(v -> {
            if (playback.getQueue().size() <= 1) return;
            playback.previousManual();
        });
        nextButton.setOnClickListener(v -> {
            if (playback.getQueue().size() <= 1) return;
            playback.nextManual();
        });

        seekBar.setMax(ScrubEngine.PROGRESS_MAX);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && playback.isPrepared() && playback.getDuration() > 0) {
                    currentTime.setText(TimeUtils.formatDuration(
                            ScrubEngine.positionOfProgress(progress, playback.getDuration())));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seekTracking = true;
                handler.removeCallbacks(hideControlsRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                seekTracking = false;
                if (playback.isPrepared() && playback.getDuration() > 0) {
                    long position = ScrubEngine.positionOfProgress(
                            bar.getProgress(), playback.getDuration());
                    playback.seekTo((int) Math.min(Integer.MAX_VALUE, position));
                }
                if (playback.isPlaying()) scheduleHideControls();
            }
        });
    }

    private void onPlaybackChanged() {
        if (stopping || isFinishing() || isDestroyed()) return;
        if (playback.getCurrentItem() == null) {
            // The notification's Stop action ended the session while this screen was attached.
            stopping = true;
            handler.removeCallbacksAndMessages(null);
            finish();
            return;
        }
        refreshPlaybackUi();
    }

    /** Renders a complete snapshot of the shared session in the visible controls. */
    private void refreshPlaybackUi() {
        if (playback == null || playerRoot == null) return;
        VideoItem item = playback.getCurrentItem();
        if (item == null) return;

        int index = playback.getIndex();
        int size = playback.getQueue().size();
        boolean newItem = lastObservedItemId != item.id;
        if (newItem) {
            lastObservedItemId = item.id;
            handler.removeCallbacks(hideControlsRunnable);
            handler.removeCallbacks(hideHudRunnable);
            actionHud.animate().cancel();
            actionHud.setVisibility(View.GONE);
            scrubbing = false;
            seekTracking = false;
            scrubOverlay.setVisibility(View.GONE);
            if (queueDialog != null) queueDialog.dismiss();
        }

        boolean prepared = playback.isPrepared();
        boolean loading = playback.isLoading();
        boolean error = playback.hasError();
        boolean playing = playback.isPlaying();
        int duration = playback.getDuration();

        queueCounter.setText((index + 1) + " / " + size);
        playerTitle.setText(item.title);
        String context = playback.isRecentQueue()
                ? getString(R.string.recent_player_subtitle)
                : playback.isFavoritesQueue()
                ? getString(R.string.favorites_player_subtitle) : item.album;
        playerAlbum.setText(context + " · " + getString(modeLabelRes(playback.getMode())));
        prevButton.setAlpha(size > 1 ? 1f : 0.45f);
        nextButton.setAlpha(size > 1 ? 1f : 0.45f);
        prevButton.setEnabled(size > 1);
        nextButton.setEnabled(size > 1);
        updateFavoriteButton(item);
        updateModeButton(playback.getMode());

        if (newItem) {
            currentTime.setText("00:00");
            seekBar.setProgress(0);
        }
        totalTime.setText(duration > 0
                ? TimeUtils.formatDuration(duration) : "--:--");
        seekBar.setEnabled(prepared && duration > 0 && !loading && !error);
        if (prepared && !loading && !error && !scrubbing && !seekTracking) {
            int position = playback.getCurrentPosition();
            if (duration > 0) position = Math.min(position, duration);
            currentTime.setText(TimeUtils.formatDuration(position));
            seekBar.setProgress(ScrubEngine.progressOf(position, duration));
        }

        loadingSpinner.setVisibility(loading && !error ? View.VISIBLE : View.GONE);
        if (error) {
            errorText.setVisibility(View.VISIBLE);
            errorText.setText(playback.isErrorExhausted()
                    ? (size == 1 ? R.string.player_error_single : R.string.player_error_all)
                    : R.string.player_error_skip);
            showControls(false);
        } else {
            errorText.setVisibility(View.GONE);
        }

        videoView.setVideoSize(playback.getVideoWidth(), playback.getVideoHeight());
        updatePlaybackUi();

        if (prepared && !lastPrepared) showControls(true);

        boolean completed = playback.hasCompletedSequentially();
        if (completed && !lastCompletedSequentially && lastPlaying && !playing
                && activityResumed) {
            // Controls normally auto-hide during playback. Bring them back so the
            // finished queue is clearly visible and can be replayed with one tap.
            showControls(false);
            Toast.makeText(this, R.string.sequential_finished, Toast.LENGTH_LONG).show();
        }
        lastPrepared = prepared;
        lastPlaying = playing;
        lastCompletedSequentially = completed;
    }

    private void updateFavoriteButton(VideoItem item) {
        boolean favorite = FavoriteStore.isFavorite(this, item.id);
        favoriteButton.setSelected(favorite);
        favoriteButton.setImageResource(favorite
                ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        favoriteButton.setColorFilter(getColor(favorite
                ? R.color.coral : R.color.text_primary));
        favoriteButton.setContentDescription(getString(favorite
                ? R.string.favorite_remove : R.string.favorite_add));
    }

    private void updateModeButton(PlaybackMode mode) {
        modeButton.setImageResource(modeIconRes(mode));
        modeButton.setColorFilter(getColor(mode == PlaybackMode.SEQUENTIAL
                ? R.color.text_primary : R.color.warm_accent));
        modeButton.setContentDescription(getString(
                R.string.mode_toggle_description, getString(modeLabelRes(mode))));
    }

    private void updatePlaybackUi() {
        boolean prepared = playback.isPrepared();
        boolean playing = playback.isPlaying();
        playButton.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playButton.setContentDescription(getString(
                playing ? R.string.player_pause : R.string.player_play));
        centerPlay.setVisibility(prepared && !playing && !scrubbing
                ? View.VISIBLE : View.GONE);
        playerRoot.setKeepScreenOn(playing && activityResumed);
    }

    private void setUserPlayback(boolean play, boolean showHud) {
        if (!playback.isPrepared()) return;
        handler.removeCallbacks(hideControlsRunnable);
        if (play) {
            playback.play();
        } else {
            playback.pause();
        }
        updatePlaybackUi();
        if (play) {
            if (controlsRoot.getVisibility() == View.VISIBLE) scheduleHideControls();
        } else {
            showControls(false);
        }
        if (showHud) flashActionHud(play ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void toggleFavorite() {
        VideoItem item = playback.getCurrentItem();
        if (item == null) return;
        boolean favorite = FavoriteStore.toggle(this, item.id);
        updateFavoriteButton(item);
        Toast.makeText(this, favorite ? R.string.favorite_added : R.string.favorite_removed,
                Toast.LENGTH_SHORT).show();
        showControls(true);
    }

    private void cycleMode() {
        playback.cycleMode();
        PlaybackMode mode = playback.getMode();
        flashActionHud(modeIconRes(mode));
        Toast.makeText(this, modeHudRes(mode), Toast.LENGTH_SHORT).show();
        showControls(true);
    }

    private void showMoreMenu() {
        if (playback == null) return;
        handler.removeCallbacks(hideControlsRunnable);
        VideoItem item = playback.getCurrentItem();
        boolean favorite = item != null && FavoriteStore.isFavorite(this, item.id);
        String[] actions = {
                getString(R.string.player_more_speed) + " · "
                        + PlaybackPreferences.formatSpeed(playback.getPlaybackSpeed()),
                getString(R.string.player_more_scale) + " · "
                        + getString(scaleLabelRes(PlaybackPreferences.getScaleMode(this))),
                getString(R.string.player_more_orientation) + " · "
                        + getString(orientationLabelRes(PlaybackPreferences.getOrientation(this))),
                getString(favorite ? R.string.player_more_unfavorite : R.string.player_more_favorite),
                getString(R.string.player_more_settings),
                getString(R.string.player_to_mini)
        };
        AlertDialog menu = new AlertDialog.Builder(this)
                .setTitle(R.string.player_more)
                .setItems(actions, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            showSpeedPicker();
                            break;
                        case 1:
                            showScalePicker();
                            break;
                        case 2:
                            showOrientationPicker();
                            break;
                        case 3:
                            toggleFavorite();
                            break;
                        case 4:
                            showPlaybackSettings();
                            break;
                        case 5:
                            enterMiniPlayer();
                            break;
                        default:
                            break;
                    }
                })
                .setNegativeButton(R.string.player_queue_close, null)
                .create();
        menu.setOnDismissListener(dialog -> {
            if (playback != null && playback.isPlaying()) showControls(true);
        });
        menu.show();
    }

    private void showSpeedPicker() {
        float[] speeds = PlaybackPreferences.SPEEDS;
        String[] labels = new String[speeds.length];
        int checked = 0;
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = PlaybackPreferences.formatSpeed(speeds[i]);
            if (Math.abs(speeds[i] - playback.getPlaybackSpeed()) < 0.001f) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.player_more_speed_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    boolean applied = playback.setPlaybackSpeed(speeds[which]);
                    if (!applied) {
                        Toast.makeText(this, R.string.player_speed_unsupported,
                                Toast.LENGTH_LONG).show();
                    } else {
                        flashGestureValue(getString(R.string.hud_rate,
                                PlaybackPreferences.formatSpeed(speeds[which])));
                    }
                    showControls(playback.isPlaying());
                })
                .setNegativeButton(R.string.player_queue_close, null)
                .show();
    }

    private void showScalePicker() {
        PlaybackPreferences.VideoScaleMode[] modes = PlaybackPreferences.VideoScaleMode.values();
        String[] labels = new String[modes.length];
        int checked = 0;
        PlaybackPreferences.VideoScaleMode current = PlaybackPreferences.getScaleMode(this);
        for (int i = 0; i < modes.length; i++) {
            labels[i] = getString(scaleLabelRes(modes[i]));
            if (modes[i] == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.player_more_scale)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    applyScaleMode(modes[which]);
                    flashGestureValue(getString(R.string.player_scale_hud, labels[which]));
                    showControls(playback.isPlaying());
                })
                .setNegativeButton(R.string.player_queue_close, null)
                .show();
    }

    private void showOrientationPicker() {
        PlaybackPreferences.OrientationMode[] modes = PlaybackPreferences.OrientationMode.values();
        String[] labels = new String[modes.length];
        int checked = 0;
        PlaybackPreferences.OrientationMode current = PlaybackPreferences.getOrientation(this);
        for (int i = 0; i < modes.length; i++) {
            labels[i] = getString(orientationLabelRes(modes[i]));
            if (modes[i] == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.player_more_orientation)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    PlaybackPreferences.setOrientation(this, modes[which]);
                    applyOrientationPreference();
                    flashGestureValue(getString(R.string.hud_orientation,
                            getString(orientationHudRes(modes[which]))));
                    showControls(playback.isPlaying());
                })
                .setNegativeButton(R.string.player_queue_close, null)
                .show();
    }

    private void showPlaybackSettings() {
        handler.removeCallbacks(hideControlsRunnable);
        PlaybackSettingsDialog.show(this, playback, () -> {
            if (isFinishing() || isDestroyed()) return;
            videoView.setScaleMode(PlaybackPreferences.getScaleMode(this));
            applyOrientationPreference();
            refreshPlaybackUi();
            showControls(playback.isPlaying());
        });
    }

    private void applyScaleMode(PlaybackPreferences.VideoScaleMode mode) {
        PlaybackPreferences.setScaleMode(this, mode);
        videoView.setScaleMode(mode);
    }

    private void applyOrientationPreference() {
        PlaybackPreferences.OrientationMode mode = PlaybackPreferences.getOrientation(this);
        int requested;
        switch (mode) {
            case PORTRAIT:
                requested = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
                break;
            case AUTO:
                requested = ActivityInfo.SCREEN_ORIENTATION_SENSOR;
                break;
            case LANDSCAPE:
            default:
                requested = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
                break;
        }
        if (getRequestedOrientation() != requested) setRequestedOrientation(requested);
    }

    private int scaleLabelRes(PlaybackPreferences.VideoScaleMode mode) {
        switch (mode) {
            case CROP:
                return R.string.scale_crop;
            case STRETCH:
                return R.string.scale_stretch;
            case FIT:
            default:
                return R.string.scale_fit;
        }
    }

    private int orientationLabelRes(PlaybackPreferences.OrientationMode mode) {
        switch (mode) {
            case AUTO:
                return R.string.orientation_auto;
            case PORTRAIT:
                return R.string.orientation_portrait;
            case LANDSCAPE:
            default:
                return R.string.orientation_landscape;
        }
    }

    private int orientationHudRes(PlaybackPreferences.OrientationMode mode) {
        switch (mode) {
            case AUTO:
                return R.string.hud_orientation_auto;
            case PORTRAIT:
                return R.string.hud_orientation_portrait;
            case LANDSCAPE:
            default:
                return R.string.hud_orientation_landscape;
        }
    }

    private int modeLabelRes(PlaybackMode mode) {
        switch (mode) {
            case LOOP_ONE:
                return R.string.mode_loop_one;
            case SHUFFLE:
                return R.string.mode_shuffle;
            case SEQUENTIAL:
                return R.string.mode_sequential;
            case LOOP_ALL:
            default:
                return R.string.mode_loop_all;
        }
    }

    private int modeHudRes(PlaybackMode mode) {
        switch (mode) {
            case LOOP_ONE:
                return R.string.mode_hud_loop_one;
            case SHUFFLE:
                return R.string.mode_hud_shuffle;
            case SEQUENTIAL:
                return R.string.mode_hud_sequential;
            case LOOP_ALL:
            default:
                return R.string.mode_hud_loop_all;
        }
    }

    private int modeIconRes(PlaybackMode mode) {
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

    private void seekToMs(long targetMs) {
        if (!playback.isPrepared() || playback.getDuration() <= 0) return;
        int duration = playback.getDuration();
        long bounded = ScrubEngine.clamp(targetMs, 0L, duration);
        playback.seekTo((int) bounded);
        currentTime.setText(TimeUtils.formatDuration(bounded));
        seekBar.setProgress(ScrubEngine.progressOf(bounded, duration));
    }

    private void showControls(boolean autoHide) {
        handler.removeCallbacks(hideControlsRunnable);
        controlsRoot.animate().cancel();
        controlsRoot.setVisibility(View.VISIBLE);
        controlsRoot.animate().alpha(1f).setDuration(160L).start();
        if (autoHide && playback.isPlaying() && !scrubbing && !seekTracking) {
            scheduleHideControls();
        }
    }

    private void scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
        if (!playback.isPlaying() || scrubbing || seekTracking) return;
        handler.postDelayed(hideControlsRunnable, HIDE_CONTROLS_DELAY_MS);
    }

    private void hideControlsAnimated() {
        handler.removeCallbacks(hideControlsRunnable);
        controlsRoot.animate().cancel();
        controlsRoot.animate()
                .alpha(0f)
                .setDuration(190L)
                .withEndAction(() -> {
                    if (controlsRoot.getAlpha() < 0.05f) {
                        controlsRoot.setVisibility(View.INVISIBLE);
                    }
                })
                .start();
    }

    private void flashActionHud(int iconRes) {
        handler.removeCallbacks(hideHudRunnable);
        actionHud.animate().cancel();
        actionHud.setImageResource(iconRes);
        actionHud.setVisibility(View.VISIBLE);
        actionHud.setAlpha(0f);
        actionHud.animate().alpha(1f).setDuration(100L).start();
        handler.postDelayed(hideHudRunnable, 540L);
    }

    private void showGestureValue(CharSequence text) {
        handler.removeCallbacks(hideValueHudRunnable);
        gestureValueHud.animate().cancel();
        gestureValueHud.setText(text);
        gestureValueHud.setVisibility(View.VISIBLE);
        gestureValueHud.setAlpha(1f);
    }

    private void flashGestureValue(CharSequence text) {
        showGestureValue(text);
        handler.removeCallbacks(hideValueHudRunnable);
        handler.postDelayed(hideValueHudRunnable, 900L);
    }

    private void scheduleHideGestureValue(long delayMs) {
        handler.removeCallbacks(hideValueHudRunnable);
        handler.postDelayed(hideValueHudRunnable, delayMs);
    }

    // ------------------- Touch: tap, double tap, scrub, brightness and volume -------------------

    private boolean onPlayerTouch(View view, MotionEvent event) {
        // Always let the detector see the stream first. On a double tap its callback fires
        // even though our own drag bookkeeping returns true for every event on the root.
        gestureDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                scrubbing = false;
                activeGesture = PlayerGestureEngine.Gesture.NONE;
                gestureEngine.begin(event.getRawX(), playerRoot.getWidth());
                verticalGestureAdjusting = false;
                scrubStartPositionMs = playback.isPrepared()
                        ? Math.max(0, playback.getCurrentPosition()) : 0L;
                wasPlayingBeforeScrub = playback.isPlaying();
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (activeGesture == PlayerGestureEngine.Gesture.NONE) {
                    activeGesture = gestureEngine.update(dx, dy, touchSlop);
                    if (activeGesture == PlayerGestureEngine.Gesture.SCRUB
                            && (!playback.isPrepared() || playback.getDuration() <= 0)) {
                        activeGesture = PlayerGestureEngine.Gesture.NONE;
                        return true;
                    }
                    if (activeGesture == PlayerGestureEngine.Gesture.SCRUB) {
                        beginScrub(dx);
                    } else if (activeGesture == PlayerGestureEngine.Gesture.BRIGHTNESS
                            || activeGesture == PlayerGestureEngine.Gesture.VOLUME) {
                        handler.removeCallbacks(hideHudRunnable);
                        actionHud.animate().cancel();
                        actionHud.setVisibility(View.GONE);
                        handler.removeCallbacks(hideControlsRunnable);
                        controlsRoot.setVisibility(View.INVISIBLE);
                    }
                }
                if (activeGesture == PlayerGestureEngine.Gesture.SCRUB && scrubbing) {
                    updateScrubPreview(dx);
                } else if (activeGesture == PlayerGestureEngine.Gesture.BRIGHTNESS
                        || activeGesture == PlayerGestureEngine.Gesture.VOLUME) {
                    applyVerticalGesture(activeGesture, dy);
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (scrubbing) finishScrub(true);
                scrubbing = false;
                if (activeGesture == PlayerGestureEngine.Gesture.BRIGHTNESS
                        || activeGesture == PlayerGestureEngine.Gesture.VOLUME) {
                    scheduleHideGestureValue(520L);
                    showControls(playback.isPlaying());
                }
                resetGestureState();
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (scrubbing) finishScrub(false);
                scrubbing = false;
                if (activeGesture == PlayerGestureEngine.Gesture.BRIGHTNESS
                        || activeGesture == PlayerGestureEngine.Gesture.VOLUME) {
                    scheduleHideGestureValue(350L);
                    showControls(playback.isPlaying());
                }
                resetGestureState();
                return true;

            default:
                return true;
        }
    }

    private void resetGestureState() {
        activeGesture = PlayerGestureEngine.Gesture.NONE;
        gestureEngine.reset();
        verticalGestureAdjusting = false;
    }

    private void applyVerticalGesture(PlayerGestureEngine.Gesture gesture, float dy) {
        if (!verticalGestureAdjusting) {
            verticalGestureAdjusting = true;
            if (gesture == PlayerGestureEngine.Gesture.BRIGHTNESS) {
                verticalStartPercent = currentWindowBrightnessPercent();
            } else {
                verticalStartPercent = currentMediaVolumePercent();
            }
        }
        int percent = PlayerGestureEngine.adjustedPercent(
                verticalStartPercent, dy, playerRoot.getHeight());
        if (gesture == PlayerGestureEngine.Gesture.BRIGHTNESS) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            attrs.screenBrightness = Math.max(0.01f, percent / 100f);
            getWindow().setAttributes(attrs);
            showGestureValue(getString(R.string.hud_brightness, percent));
        } else {
            AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (audio == null) return;
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = max <= 0 ? 0 : Math.round(percent * max / 100f);
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            } catch (SecurityException ignored) {
                return;
            }
            int actual = max <= 0 ? 0 : Math.round(target * 100f / max);
            showGestureValue(getString(R.string.hud_volume, actual));
        }
    }

    private int currentWindowBrightnessPercent() {
        float brightness = getWindow().getAttributes().screenBrightness;
        if (brightness >= 0f) {
            return Math.max(0, Math.min(100, Math.round(brightness * 100f)));
        }
        int raw = Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS, 128);
        return Math.max(0, Math.min(100, Math.round(raw * 100f / 255f)));
    }

    private int currentMediaVolumePercent() {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audio == null) return 50;
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (max <= 0) return 0;
        return Math.max(0, Math.min(100,
                Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max)));
    }

    private void beginScrub(float dx) {
        scrubbing = true;
        scrubStartPositionMs = Math.max(0, playback.getCurrentPosition());
        wasPlayingBeforeScrub = playback.isPlaying();
        if (wasPlayingBeforeScrub) playback.pause();
        handler.removeCallbacks(hideControlsRunnable);
        handler.removeCallbacks(hideHudRunnable);
        handler.removeCallbacks(hideValueHudRunnable);
        gestureValueHud.animate().cancel();
        gestureValueHud.setVisibility(View.GONE);
        actionHud.setVisibility(View.GONE);
        scrubOverlay.setVisibility(View.VISIBLE);
        scrubOverlay.setAlpha(1f);
        showControls(false);
        updateScrubPreview(dx);
    }

    private void updateScrubPreview(float dx) {
        int width = playerRoot.getWidth();
        int duration = playback.getDuration();
        if (width <= 0 || duration <= 0) return;
        long target = ScrubEngine.targetFromDrag(
                scrubStartPositionMs, Math.round(dx), width, duration);
        lastScrubTargetMs = target;
        long delta = target - scrubStartPositionMs;
        scrubTime.setText(TimeUtils.formatDuration(target)
                + " / " + TimeUtils.formatDuration(duration));
        scrubProgress.setProgress(ScrubEngine.progressOf(target, duration));
        if (delta > 0L) {
            scrubDirection.setText(getString(R.string.scrub_fast_forward)
                    + "  " + TimeUtils.formatDelta(delta));
        } else if (delta < 0L) {
            scrubDirection.setText(getString(R.string.scrub_rewind)
                    + "  " + TimeUtils.formatDelta(delta));
        } else {
            scrubDirection.setText(R.string.scrub_hold);
        }
    }

    private void finishScrub(boolean commit) {
        scrubOverlay.setVisibility(View.GONE);
        boolean resume = wasPlayingBeforeScrub && playback.isPrepared();
        wasPlayingBeforeScrub = false;
        scrubbing = false;
        if (commit && playback.isPrepared()) {
            seekToMs(lastScrubTargetMs);
        }
        if (resume) playback.play();
        updatePlaybackUi();
        if (playback.isPrepared()) {
            showControls(resume);
        } else {
            showControls(false);
        }
    }

    private final class PlayerGestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent event) {
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent event) {
            if (!playback.isPrepared() || scrubbing) return false;
            boolean controlsShowing = controlsRoot.getVisibility() == View.VISIBLE
                    && controlsRoot.getAlpha() > 0.5f;
            if (!controlsShowing) {
                showControls(true);
            } else if (!playback.isPlaying()) {
                setUserPlayback(true, false);
            } else {
                hideControlsAnimated();
            }
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent event) {
            if (!playback.isPrepared()) return false;
            setUserPlayback(!playback.isPlaying(), true);
            return true;
        }
    }

    // ------------------------------ Queue, lifecycle, system bars ------------------------------

    private void openQueueDialog() {
        List<VideoItem> queue = playback.getQueue();
        if (queue.isEmpty()) return;
        handler.removeCallbacks(hideControlsRunnable);
        String[] labels = new String[queue.size()];
        for (int i = 0; i < queue.size(); i++) {
            VideoItem item = queue.get(i);
            String prefix = i == playback.getIndex()
                    ? getString(R.string.player_now_playing_marker) + " " : "";
            String time = item.durationMs > 0L
                    ? "  ·  " + TimeUtils.formatDuration(item.durationMs) : "";
            labels[i] = prefix + (i + 1) + ". " + item.title + time;
        }
        queueDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.player_queue_title)
                .setSingleChoiceItems(labels, playback.getIndex(), (dialog, which) -> {
                    dialog.dismiss();
                    if (which != playback.getIndex() || !playback.isPrepared()) {
                        playback.playAt(which, true);
                    }
                })
                .setNegativeButton(R.string.player_queue_close, null)
                .create();
        queueDialog.setOnShowListener(dialog -> {
            if (queueDialog != null) {
                queueDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(
                        getColor(R.color.coral));
            }
        });
        queueDialog.setOnDismissListener(dialog -> {
            queueDialog = null;
            if (playback.isPlaying()) scheduleHideControls();
        });
        queueDialog.show();
    }

    private void requestExitFromFullscreen() {
        if (stopping) return;
        if (playback != null && playback.hasActiveSession()
                && PlaybackPreferences.getExitBehavior(this)
                == PlaybackPreferences.ExitBehavior.MINI) {
            enterMiniPlayer();
        } else {
            stopAndFinish();
        }
    }

    private void enterMiniPlayer() {
        if (stopping) return;
        stopping = true;
        handler.removeCallbacksAndMessages(null);
        if (controlsRoot != null) controlsRoot.animate().cancel();
        Toast.makeText(getApplicationContext(), R.string.hud_mini_enter,
                Toast.LENGTH_SHORT).show();
        finish();
        overridePendingTransition(0, 0);
    }

    private void stopAndFinish() {
        if (stopping) return;
        stopping = true;
        handler.removeCallbacksAndMessages(null);
        PlaybackService.stop(this);
        finish();
    }

    private void showGestureHintIfNeeded() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (!prefs.getBoolean(PREF_GESTURE_HINT, false)) {
            gestureHint.setVisibility(View.VISIBLE);
            gestureHint.setAlpha(1f);
            handler.postDelayed(hideGestureHintRunnable, 4400L);
            prefs.edit().putBoolean(PREF_GESTURE_HINT, true).apply();
        }
    }

    private void enterImmersiveMode() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.statusBars()
                        | WindowInsets.Type.navigationBars());
            }
        } else {
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_FAVORITE_CONTEXT, favoriteQueueContext);
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        applyOrientationPreference();
        videoView.setScaleMode(PlaybackPreferences.getScaleMode(this));
        enterImmersiveMode();
        if (statusMonitor == null) {
            statusMonitor = new PlayerStatusMonitor(this, this::refreshStatusStrip);
        }
        statusMonitor.start();
        refreshStatusStrip();
        if (playback != null) {
            refreshPlaybackUi();
            // Returning through the notification resumes an already-prepared
            // session (so lastPrepared is already true). If it was paused in the
            // background, bring the controls back instead of showing only the
            // decorative centre play glyph. While playing, let them auto-hide.
            if (playback.isPrepared()) showControls(playback.isPlaying());
        }
        handler.removeCallbacks(progressTicker);
        handler.postDelayed(progressTicker, 250L);
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        if (statusMonitor != null) statusMonitor.stop();
        handler.removeCallbacks(progressTicker);
        handler.removeCallbacks(hideControlsRunnable);
        handler.removeCallbacks(hideValueHudRunnable);
        gestureValueHud.animate().cancel();
        gestureValueHud.setVisibility(View.GONE);
        activeGesture = PlayerGestureEngine.Gesture.NONE;
        gestureEngine.reset();
        verticalGestureAdjusting = false;
        // Leaving the app never pauses playback. If a scrub was in progress,
        // cancel the preview and restore sound if it was playing beforehand.
        if (scrubbing) finishScrub(false);
        handler.removeCallbacks(hideControlsRunnable);
        if (playerRoot != null) playerRoot.setKeepScreenOn(false);
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enterImmersiveMode();
            getWindow().getDecorView().postDelayed(this::enterImmersiveMode, 250L);
        }
    }

    @Override
    public void onBackPressed() {
        requestExitFromFullscreen();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        enterImmersiveMode();
    }

    @Override
    protected void onDestroy() {
        stopping = true;
        if (statusMonitor != null) statusMonitor.stop();
        handler.removeCallbacksAndMessages(null);
        if (playback != null) playback.removeListener(playbackListener);
        if (queueDialog != null) {
            queueDialog.dismiss();
            queueDialog = null;
        }
        // No playback stop here: the foreground service owns the session and
        // must keep playing even if Android destroys this Activity in background.
        super.onDestroy();
    }
}
