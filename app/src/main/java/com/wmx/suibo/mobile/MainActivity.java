package com.wmx.suibo.mobile;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.Surface;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home screen: permission-aware gallery of videos with album filters and thumbnails. */
public class MainActivity extends Activity {
    private static final int REQUEST_MEDIA = 4101;
    private static final int REQUEST_NOTIFICATIONS = 4102;
    private static final String PREFS = "suibo_mobile";
    private static final String PREF_ASKED = "has_requested_media";
    private static final String PREF_NOTIF_ASKED = "has_requested_notifications";

    private GridView gridView;
    private TextView countLabel;
    private ImageButton refreshButton;
    private ImageButton settingsButton;
    private LinearLayout partialBanner;
    private TextView partialAction;
    private LinearLayout albumChips;
    private LinearLayout emptyPanel;
    private TextView emptyTitle;
    private TextView emptyText;
    private Button grantButton;
    private FrameLayout miniPlayer;
    private SuiboVideoView miniVideoView;
    private ImageView miniFeedback;
    private TextView miniTitle;
    private TextView miniStatus;
    private ImageButton miniExpandButton;
    private ImageButton miniPlayButton;
    private ImageButton miniNextButton;
    private ImageButton miniCloseButton;

    private ThumbnailLoader thumbnails;
    private VideoAdapter adapter;
    private SharedPreferences prefs;
    private final List<VideoItem> allVideos = new ArrayList<>();
    private final List<VideoItem> visibleVideos = new ArrayList<>();
    private String selectedAlbum = null;
    private boolean showingFavorites = false;
    private boolean showingRecent = false;
    private boolean emptyShowsPermission = true;
    private boolean emptyShowsFavorites = false;
    private boolean emptyShowsRecent = false;
    private boolean notificationRequestInFlight = false;
    private int loadGeneration = 0;
    private boolean activityResumed = false;
    private boolean miniSurfaceAttached = false;

    private PlaybackManager playback;
    private final PlaybackManager.Listener playbackListener = () -> {
        refreshMiniPlayer();
        refreshRecentIfVisible();
    };
    private final Runnable miniProgressTicker = new Runnable() {
        @Override
        public void run() {
            if (!activityResumed || playback == null || miniPlayer == null) return;
            if (miniPlayer.getVisibility() == View.VISIBLE) {
                updateMiniStatus();
                mainHandler.postDelayed(this, 500L);
            }
        }
    };
    private final Runnable miniFeedbackHide = () -> {
        if (miniFeedback != null) {
            miniFeedback.setVisibility(View.GONE);
            miniFeedback.setAlpha(0f);
        }
    };

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        gridView = findViewById(R.id.videoGrid);
        countLabel = findViewById(R.id.countLabel);
        refreshButton = findViewById(R.id.refreshButton);
        settingsButton = findViewById(R.id.settingsButton);
        partialBanner = findViewById(R.id.partialBanner);
        partialAction = findViewById(R.id.partialAction);
        albumChips = findViewById(R.id.albumChips);
        emptyPanel = findViewById(R.id.emptyPanel);
        emptyTitle = findViewById(R.id.emptyTitle);
        emptyText = findViewById(R.id.emptyText);
        grantButton = findViewById(R.id.grantButton);
        miniPlayer = findViewById(R.id.miniPlayer);
        miniVideoView = findViewById(R.id.miniVideoView);
        miniFeedback = findViewById(R.id.miniFeedback);
        miniTitle = findViewById(R.id.miniTitle);
        miniStatus = findViewById(R.id.miniStatus);
        miniExpandButton = findViewById(R.id.miniExpandButton);
        miniPlayButton = findViewById(R.id.miniPlayButton);
        miniNextButton = findViewById(R.id.miniNextButton);
        miniCloseButton = findViewById(R.id.miniCloseButton);

        thumbnails = new ThumbnailLoader(this);
        adapter = new VideoAdapter(this, thumbnails, this::openPlayer,
                this::toggleFavorite, this::removeFromRecent);
        gridView.setAdapter(adapter);
        playback = PlaybackManager.get(this);
        playback.addListener(playbackListener);

        refreshButton.setOnClickListener(v -> onRefreshRequested());
        settingsButton.setOnClickListener(v -> PlaybackSettingsDialog.showExitOnly(
                this, this::onPlaybackSettingsChanged));
        partialAction.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 34
                    && VideoRepository.hasMediaPermission(this)
                    && !VideoRepository.hasFullMediaPermission(this)) {
                requestMediaPermissions();
            } else {
                onRefreshRequested();
            }
        });
        grantButton.setOnClickListener(v -> handleGrantButton());
        bindMiniPlayer();

        // Keep the first screen explanatory: the system gallery prompt opens only
        // after the person taps the permission button.
        restoreSavedSelection();
        updatePermissionUi();
        refreshMiniPlayer();
    }

    private void bindMiniPlayer() {
        View.OnClickListener toggle = v -> toggleMiniPlayback();
        miniVideoView.setOnClickListener(toggle);
        miniPlayer.setOnClickListener(toggle);
        miniPlayButton.setOnClickListener(toggle);
        miniNextButton.setOnClickListener(v -> {
            if (playback != null && playback.getQueue().size() > 1) {
                playback.nextManual();
            }
        });
        miniExpandButton.setOnClickListener(v -> expandMiniPlayer());
        miniCloseButton.setOnClickListener(v -> closeMiniAndStop());
    }

    private void restoreSavedSelection() {
        PlaybackPreferences.LibraryFilter filter = PlaybackPreferences.getLibraryFilter(this);
        if (filter == PlaybackPreferences.LibraryFilter.FAVORITES) {
            showingFavorites = true;
            showingRecent = false;
            selectedAlbum = null;
        } else if (filter == PlaybackPreferences.LibraryFilter.RECENT) {
            showingFavorites = false;
            showingRecent = true;
            selectedAlbum = null;
        } else if (filter == PlaybackPreferences.LibraryFilter.ALBUM) {
            String savedAlbum = PlaybackPreferences.getLibraryAlbum(this);
            if (savedAlbum != null && !savedAlbum.isEmpty()) {
                showingFavorites = false;
                showingRecent = false;
                selectedAlbum = savedAlbum;
            } else {
                showingFavorites = false;
                showingRecent = false;
                selectedAlbum = null;
            }
        } else {
            showingFavorites = false;
            showingRecent = false;
            selectedAlbum = null;
        }
    }

    private void persistSelection() {
        if (showingFavorites) {
            PlaybackPreferences.saveLibrarySelection(this,
                    PlaybackPreferences.LibraryFilter.FAVORITES, null);
        } else if (showingRecent) {
            PlaybackPreferences.saveLibrarySelection(this,
                    PlaybackPreferences.LibraryFilter.RECENT, null);
        } else if (selectedAlbum != null) {
            PlaybackPreferences.saveLibrarySelection(this,
                    PlaybackPreferences.LibraryFilter.ALBUM, selectedAlbum);
        } else {
            PlaybackPreferences.saveLibrarySelection(this,
                    PlaybackPreferences.LibraryFilter.ALL, null);
        }
    }

    private void onPlaybackSettingsChanged() {
        refreshMiniPlayer();
    }

    /**
     * A starting video moves to the top of the history. Keep an open Recent
     * view in sync with that change; the active playback queue stays untouched.
     */
    private void refreshRecentIfVisible() {
        if (!activityResumed || !showingRecent || allVideos.isEmpty()
                || adapter == null || mainHandler == null) return;
        List<VideoItem> latest = RecentPlaybackStore.select(allVideos,
                RecentPlaybackStore.load(this));
        if (sameVideoIds(latest, visibleVideos)) return;
        renderAlbumChips(VideoRepository.albumCounts(allVideos));
        applyAlbumFilter();
    }

    private boolean sameVideoIds(List<VideoItem> first, List<VideoItem> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            if (first.get(i).id != second.get(i).id) return false;
        }
        return true;
    }

    /** Reflects the shared playback session in the compact player docked under the gallery. */
    private void refreshMiniPlayer() {
        if (playback == null || miniPlayer == null) return;
        VideoItem item = playback.getCurrentItem();
        boolean visible = item != null && playback.hasActiveSession()
                && !isFinishing() && !isDestroyed();
        if (!visible) {
            hideMiniPlayer();
            return;
        }
        boolean appearing = miniPlayer.getVisibility() != View.VISIBLE;
        if (appearing) {
            miniPlayer.animate().cancel();
            miniPlayer.setVisibility(View.VISIBLE);
            miniPlayer.setAlpha(0f);
            miniPlayer.animate().alpha(1f).setDuration(180L).start();
        }
        miniTitle.setText(item.title);
        int size = playback.getQueue().size();
        int index = Math.max(0, playback.getIndex()) + 1;
        miniNextButton.setEnabled(size > 1);
        miniNextButton.setAlpha(size > 1 ? 1f : 0.35f);
        miniVideoView.setScaleMode(PlaybackPreferences.VideoScaleMode.FIT);
        updateMiniStatus();
        if (activityResumed) {
            attachMiniSurfaceIfNeeded();
            miniVideoView.setVideoSize(playback.getVideoWidth(), playback.getVideoHeight());
        } else {
            detachMiniSurface();
        }
        mainHandler.removeCallbacks(miniProgressTicker);
        if (activityResumed) mainHandler.postDelayed(miniProgressTicker, 500L);
    }

    private void updateMiniStatus() {
        if (playback == null || miniPlayer == null || miniPlayer.getVisibility() != View.VISIBLE) return;
        VideoItem item = playback.getCurrentItem();
        if (item == null) return;
        boolean playing = playback.isPlaying();
        int size = playback.getQueue().size();
        int index = Math.max(0, playback.getIndex()) + 1;
        int icon = playing ? R.drawable.ic_pause : R.drawable.ic_play;
        miniPlayButton.setImageResource(icon);
        String playDesc = getString(playing ? R.string.player_pause : R.string.player_play);
        miniPlayButton.setContentDescription(playDesc);
        String status;
        if (playback.hasError()) {
            status = getString(R.string.mini_status_error);
            miniVideoView.setContentDescription(status);
        } else if (playback.isLoading()) {
            status = getString(R.string.mini_status_loading, index, size);
            miniVideoView.setContentDescription(getString(R.string.mini_playing));
        } else {
            status = getString(playing ? R.string.mini_status_playing : R.string.mini_status_paused,
                    index, size);
            int duration = playback.getDuration();
            if (duration > 0) {
                int position = Math.max(0, Math.min(duration, playback.getCurrentPosition()));
                status += "\n" + TimeUtils.formatDuration(position) + " / "
                        + TimeUtils.formatDuration(duration);
            }
            miniVideoView.setContentDescription(getString(
                    playing ? R.string.mini_playing : R.string.mini_paused));
        }
        miniStatus.setText(status);
        miniTitle.setText(item.title);
    }

    private void hideMiniPlayer() {
        if (miniPlayer == null) return;
        mainHandler.removeCallbacks(miniProgressTicker);
        miniPlayer.animate().cancel();
        miniPlayer.setAlpha(1f);
        miniPlayer.setVisibility(View.GONE);
        detachMiniSurface();
        if (miniFeedback != null) {
            mainHandler.removeCallbacks(miniFeedbackHide);
            miniFeedback.animate().cancel();
            miniFeedback.setVisibility(View.GONE);
            miniFeedback.setAlpha(0f);
        }
    }

    private void attachMiniSurfaceIfNeeded() {
        if (miniSurfaceAttached || !activityResumed || playback == null
                || miniPlayer.getVisibility() != View.VISIBLE) return;
        miniSurfaceAttached = true;
        miniVideoView.setSurfaceListener(new SuiboVideoView.SurfaceListener() {
            @Override
            public void onSurfaceAvailable(Surface surface) {
                if (playback == null) return;
                playback.attachSurface(surface);
                miniVideoView.setVideoSize(playback.getVideoWidth(), playback.getVideoHeight());
            }

            @Override
            public void onSurfaceDestroyed(Surface surface) {
                if (playback != null) playback.detachSurface(surface);
            }
        });
    }

    private void detachMiniSurface() {
        if (!miniSurfaceAttached) return;
        Surface surface = miniVideoView.getOutputSurface();
        miniVideoView.setSurfaceListener(null);
        miniSurfaceAttached = false;
        if (surface != null && playback != null) playback.detachSurface(surface);
    }

    private void toggleMiniPlayback() {
        if (playback == null || playback.getCurrentItem() == null
                || !playback.hasActiveSession()) return;
        boolean wasPlaying = playback.isPlaying();
        playback.toggle();
        flashMiniFeedback(wasPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        refreshMiniPlayer();
    }

    private void flashMiniFeedback(int iconRes) {
        // Keep this confirmation independent of the system animator scale: some devices
        // disable window animations, and the pause/play mark must still be visible.
        mainHandler.removeCallbacks(miniFeedbackHide);
        miniFeedback.animate().cancel();
        miniFeedback.setImageResource(iconRes);
        miniFeedback.setVisibility(View.VISIBLE);
        miniFeedback.setAlpha(1f);
        miniFeedback.setScaleX(1f);
        miniFeedback.setScaleY(1f);
        mainHandler.postDelayed(miniFeedbackHide, 680L);
    }

    private void expandMiniPlayer() {
        if (playback == null || playback.getCurrentItem() == null) return;
        mainHandler.removeCallbacks(miniProgressTicker);
        startActivity(new Intent(this, PlayerActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private void closeMiniAndStop() {
        if (playback == null) return;
        PlaybackService.stop(this);
        hideMiniPlayer();
        Toast.makeText(this, R.string.hud_mini_stopped, Toast.LENGTH_SHORT).show();
    }

    private void configureSystemBars() {
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(getColor(R.color.ink));
        window.setNavigationBarColor(getColor(R.color.ink));
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        restoreSavedSelection();
        updatePermissionUi();
        if (VideoRepository.hasMediaPermission(this)) {
            loadVideos();
            maybeAskNotificationPermission();
        }
        refreshMiniPlayer();
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        if (VideoRepository.hasMediaPermission(this)) persistSelection();
        mainHandler.removeCallbacks(miniProgressTicker);
        mainHandler.removeCallbacks(miniFeedbackHide);
        detachMiniSurface();
        if (miniFeedback != null) {
            miniFeedback.animate().cancel();
            miniFeedback.setVisibility(View.GONE);
            miniFeedback.setAlpha(0f);
        }
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_MEDIA) {
            updatePermissionUi();
            if (VideoRepository.hasMediaPermission(this)) {
                restoreSavedSelection();
                loadVideos();
                maybeAskNotificationPermission();
            } else {
                Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQUEST_NOTIFICATIONS) {
            notificationRequestInFlight = false;
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!granted) {
                Toast.makeText(this, R.string.notification_permission_denied,
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || notificationRequestInFlight) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        if (!VideoRepository.hasMediaPermission(this)) return;
        if (prefs.getBoolean(PREF_NOTIF_ASKED, false)) return;
        notificationRequestInFlight = true;
        prefs.edit().putBoolean(PREF_NOTIF_ASKED, true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                REQUEST_NOTIFICATIONS);
    }

    private void requestMediaPermissions() {
        requestPermissions(VideoRepository.mediaPermissions(), REQUEST_MEDIA);
    }

    private void updatePermissionUi() {
        boolean anyAccess = VideoRepository.hasMediaPermission(this);
        boolean fullAccess = VideoRepository.hasFullMediaPermission(this);
        boolean partial = anyAccess && !fullAccess && Build.VERSION.SDK_INT >= 34;
        partialBanner.setVisibility(partial ? View.VISIBLE : View.GONE);
        if (!anyAccess) {
            showingFavorites = false;
            showingRecent = false;
            selectedAlbum = null;
            allVideos.clear();
            visibleVideos.clear();
            adapter.submit(visibleVideos);
            albumChips.removeAllViews();
            showPermissionEmpty();
        }
    }

    private void handleGrantButton() {
        if (!emptyShowsPermission) {
            if (emptyShowsFavorites || emptyShowsRecent) {
                showingFavorites = false;
                showingRecent = false;
                selectedAlbum = null;
                persistSelection();
                renderAlbumChips(VideoRepository.albumCounts(allVideos));
                applyAlbumFilter();
                return;
            }
            if (VideoRepository.hasMediaPermission(this)) {
                loadVideos();
            } else {
                updatePermissionUi();
            }
            return;
        }
        if (VideoRepository.hasMediaPermission(this)) {
            loadVideos();
            return;
        }
        boolean asked = prefs.getBoolean(PREF_ASKED, false);
        boolean canAskAgain = shouldShowRequestPermissionRationale(
                VideoRepository.fullAccessPermission());
        if (asked && !canAskAgain) {
            openAppSettings();
        } else {
            prefs.edit().putBoolean(PREF_ASKED, true).apply();
            requestMediaPermissions();
        }
    }

    private void onRefreshRequested() {
        if (!VideoRepository.hasMediaPermission(this)) {
            handleGrantButton();
            return;
        }
        loadVideos();
    }

    private void openAppSettings() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            startActivity(intent);
        } catch (Exception exception) {
            Toast.makeText(this, R.string.open_settings, Toast.LENGTH_SHORT).show();
        }
    }

    private void showPermissionEmpty() {
        emptyShowsPermission = true;
        emptyShowsFavorites = false;
        emptyShowsRecent = false;
        countLabel.setText(R.string.library_subtitle);
        emptyTitle.setText(R.string.empty_title);
        emptyText.setText(R.string.empty_text);
        boolean asked = prefs.getBoolean(PREF_ASKED, false);
        boolean canAskAgain = shouldShowRequestPermissionRationale(
                VideoRepository.fullAccessPermission());
        if (asked && !canAskAgain) {
            grantButton.setText(R.string.open_settings);
        } else if (asked) {
            grantButton.setText(R.string.grant_again);
        } else {
            grantButton.setText(R.string.grant_access);
        }
        emptyPanel.setVisibility(View.VISIBLE);
        gridView.setVisibility(View.INVISIBLE);
        findViewById(R.id.libraryLoading).setVisibility(View.GONE);
    }

    private void showNoVideos(int titleRes, int textRes) {
        emptyShowsPermission = false;
        emptyShowsFavorites = false;
        emptyShowsRecent = false;
        emptyTitle.setText(titleRes);
        emptyText.setText(textRes);
        grantButton.setText(R.string.rescan);
        emptyPanel.setVisibility(View.VISIBLE);
        gridView.setVisibility(View.INVISIBLE);
    }

    private void showFavoritesEmpty() {
        emptyShowsPermission = false;
        emptyShowsFavorites = true;
        emptyShowsRecent = false;
        emptyTitle.setText(R.string.favorites_empty_title);
        emptyText.setText(R.string.favorites_empty_text);
        grantButton.setText(R.string.favorites_browse_all);
        emptyPanel.setVisibility(View.VISIBLE);
        gridView.setVisibility(View.INVISIBLE);
    }

    private void showRecentEmpty() {
        emptyShowsPermission = false;
        emptyShowsFavorites = false;
        emptyShowsRecent = true;
        emptyTitle.setText(R.string.recent_empty_title);
        emptyText.setText(R.string.recent_empty_text);
        grantButton.setText(R.string.recent_browse_all);
        emptyPanel.setVisibility(View.VISIBLE);
        gridView.setVisibility(View.INVISIBLE);
    }

    private void loadVideos() {
        if (!VideoRepository.hasMediaPermission(this)) {
            updatePermissionUi();
            return;
        }
        final int generation = ++loadGeneration;
        final View loading = findViewById(R.id.libraryLoading);
        loading.setVisibility(View.VISIBLE);
        if (allVideos.isEmpty()) {
            emptyPanel.setVisibility(View.GONE);
        }
        final Context appContext = getApplicationContext();
        io.execute(() -> {
            try {
                final List<VideoItem> loaded = VideoRepository.query(appContext);
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    applyLoadedVideos(loaded);
                });
            } catch (SecurityException exception) {
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    loading.setVisibility(View.GONE);
                    updatePermissionUi();
                });
            } catch (Exception exception) {
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || generation != loadGeneration) return;
                    loading.setVisibility(View.GONE);
                    if (allVideos.isEmpty()) {
                        showNoVideos(R.string.library_empty_title, R.string.loading_failed);
                    } else {
                        Toast.makeText(MainActivity.this, R.string.loading_failed,
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void applyLoadedVideos(List<VideoItem> loaded) {
        findViewById(R.id.libraryLoading).setVisibility(View.GONE);
        allVideos.clear();
        allVideos.addAll(loaded);
        LinkedHashMap<String, Integer> counts = VideoRepository.albumCounts(allVideos);
        if (selectedAlbum != null && !counts.containsKey(selectedAlbum)) {
            selectedAlbum = null;
            persistSelection();
        }
        renderAlbumChips(counts);
        applyAlbumFilter();
    }

    private void renderAlbumChips(LinkedHashMap<String, Integer> counts) {
        albumChips.removeAllViews();
        addAlbumChip(null, false, getString(R.string.album_all), allVideos.size());
        Set<String> favoriteIds = FavoriteStore.load(this);
        addAlbumChip(null, true, getString(R.string.album_favorites),
                FavoriteStore.count(allVideos, favoriteIds));
        int recentCount = RecentPlaybackStore.select(allVideos,
                RecentPlaybackStore.load(this)).size();
        addRecentChip(recentCount);
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            addAlbumChip(entry.getKey(), false, entry.getKey(), entry.getValue());
        }
    }

    private void addAlbumChip(String album, boolean favoriteFilter, String label, int count) {
        boolean selected = favoriteFilter ? showingFavorites
                : !showingFavorites && !showingRecent && (album == null
                ? selectedAlbum == null : album.equals(selectedAlbum));
        Runnable select = () -> {
            if (favoriteFilter) {
                if (showingFavorites) return;
                showingFavorites = true;
                showingRecent = false;
                selectedAlbum = null;
            } else {
                if (!showingFavorites && !showingRecent
                        && (album == null ? selectedAlbum == null : album.equals(selectedAlbum))) {
                    return;
                }
                showingFavorites = false;
                showingRecent = false;
                selectedAlbum = album;
            }
            persistSelection();
            renderAlbumChips(VideoRepository.albumCounts(allVideos));
            applyAlbumFilter();
        };
        addFilterChip(label, count, selected, select);
    }

    private void addRecentChip(int count) {
        addFilterChip(getString(R.string.album_recent), count, showingRecent, () -> {
            if (showingRecent) return;
            showingFavorites = false;
            showingRecent = true;
            selectedAlbum = null;
            persistSelection();
            renderAlbumChips(VideoRepository.albumCounts(allVideos));
            applyAlbumFilter();
        });
    }

    private void addFilterChip(String label, int count, boolean selected, Runnable onClick) {
        TextView chip = new TextView(this);
        chip.setText(label + "  " + count);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setSingleLine(true);
        chip.setIncludeFontPadding(false);
        chip.setGravity(Gravity.CENTER);
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        chip.setTextColor(Color.parseColor(selected ? "#1C101B" : "#E9E5F2"));
        int horizontalPadding = dp(16);
        chip.setPadding(horizontalPadding, 0, horizontalPadding, 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
        params.rightMargin = dp(8);
        chip.setLayoutParams(params);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> onClick.run());
        albumChips.addView(chip);
    }

    private void applyAlbumFilter() {
        visibleVideos.clear();
        if (showingFavorites) {
            visibleVideos.addAll(FavoriteStore.filter(allVideos, FavoriteStore.load(this)));
        } else if (showingRecent) {
            visibleVideos.addAll(RecentPlaybackStore.select(allVideos,
                    RecentPlaybackStore.load(this)));
        } else {
            for (VideoItem item : allVideos) {
                if (selectedAlbum == null || selectedAlbum.equals(item.album)) {
                    visibleVideos.add(item);
                }
            }
        }
        adapter.setRecentMode(showingRecent);
        adapter.submit(visibleVideos);
        if (allVideos.isEmpty()) {
            countLabel.setText("没有找到可播放的视频");
            showNoVideos(R.string.library_empty_title, R.string.library_empty_text);
        } else if (visibleVideos.isEmpty()) {
            if (showingFavorites) {
                countLabel.setText(R.string.favorites_empty_count);
                showFavoritesEmpty();
            } else if (showingRecent) {
                countLabel.setText(R.string.recent_empty_count);
                showRecentEmpty();
            } else {
                selectedAlbum = null;
                persistSelection();
                visibleVideos.addAll(allVideos);
                adapter.submit(visibleVideos);
                countLabel.setText(getString(R.string.library_count, visibleVideos.size()));
                emptyPanel.setVisibility(View.GONE);
                gridView.setVisibility(View.VISIBLE);
            }
        } else {
            int countText = showingFavorites ? R.string.library_favorites_count
                    : showingRecent ? R.string.library_recent_count : R.string.library_count;
            countLabel.setText(getString(countText,
                    visibleVideos.size()));
            emptyPanel.setVisibility(View.GONE);
            gridView.setVisibility(View.VISIBLE);
        }
    }

    private void toggleFavorite(VideoItem item) {
        if (item == null) return;
        boolean favorite = FavoriteStore.toggle(this, item.id);
        Toast.makeText(this, favorite ? R.string.favorite_added : R.string.favorite_removed,
                Toast.LENGTH_SHORT).show();
        renderAlbumChips(VideoRepository.albumCounts(allVideos));
        applyAlbumFilter();
    }

    private void removeFromRecent(VideoItem item) {
        if (item == null || !RecentPlaybackStore.remove(this, item.id)) return;
        Toast.makeText(this, R.string.recent_removed, Toast.LENGTH_SHORT).show();
        renderAlbumChips(VideoRepository.albumCounts(allVideos));
        applyAlbumFilter();
    }

    private void openPlayer(VideoItem item) {
        Intent intent = new Intent(this, PlayerActivity.class);
        if (showingRecent) {
            intent.putExtra(PlayerActivity.EXTRA_RECENT_ONLY, true);
        } else if (showingFavorites) {
            intent.putExtra(PlayerActivity.EXTRA_FAVORITES_ONLY, true);
        } else if (selectedAlbum != null) {
            intent.putExtra(PlayerActivity.EXTRA_ALBUM, selectedAlbum);
        }
        intent.putExtra(PlayerActivity.EXTRA_START_ID, item.id);
        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        loadGeneration++;
        io.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
        if (playback != null) {
            playback.removeListener(playbackListener);
            detachMiniSurface();
        }
        if (thumbnails != null) thumbnails.shutdown();
        super.onDestroy();
    }
}
