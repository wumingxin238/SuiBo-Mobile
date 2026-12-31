package com.wmx.suibo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Persistent, user-visible playback preferences shared by both activities. */
public final class PlaybackPreferences {
    public static final String PREFS = "suibo_mobile";
    public static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    private static final String KEY_SPEED = "playback_speed";
    private static final String KEY_SCALE = "video_scale_mode";
    private static final String KEY_ORIENTATION = "player_orientation";
    private static final String KEY_EXIT = "exit_video_behavior";
    private static final String KEY_FILTER = "library_filter";
    private static final String KEY_ALBUM = "library_album";

    public enum VideoScaleMode { FIT, CROP, STRETCH }
    public enum OrientationMode { AUTO, LANDSCAPE, PORTRAIT }
    public enum ExitBehavior { MINI, STOP }
    public enum LibraryFilter { ALL, FAVORITES, RECENT, ALBUM }

    private PlaybackPreferences() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static float normalizeSpeed(float speed) {
        for (float supported : SPEEDS) {
            if (Math.abs(supported - speed) < 0.001f) return supported;
        }
        return 1f;
    }

    public static float getSpeed(Context context) {
        return normalizeSpeed(prefs(context).getFloat(KEY_SPEED, 1f));
    }

    public static void setSpeed(Context context, float speed) {
        prefs(context).edit().putFloat(KEY_SPEED, normalizeSpeed(speed)).apply();
    }

    public static String formatSpeed(float speed) {
        float normalized = normalizeSpeed(speed);
        if (Math.abs(normalized - Math.rint(normalized)) < 0.001f) {
            return ((int) Math.rint(normalized)) + "×";
        }
        String text = String.format(Locale.US, "%.2f", normalized);
        while (text.endsWith("0")) text = text.substring(0, text.length() - 1);
        if (text.endsWith(".")) text = text.substring(0, text.length() - 1);
        return text + "×";
    }

    public static VideoScaleMode getScaleMode(Context context) {
        return enumValue(VideoScaleMode.class,
                prefs(context).getString(KEY_SCALE, VideoScaleMode.FIT.name()),
                VideoScaleMode.FIT);
    }

    public static void setScaleMode(Context context, VideoScaleMode mode) {
        prefs(context).edit().putString(KEY_SCALE, (mode == null ? VideoScaleMode.FIT : mode).name()).apply();
    }

    public static OrientationMode getOrientation(Context context) {
        return enumValue(OrientationMode.class,
                prefs(context).getString(KEY_ORIENTATION, OrientationMode.LANDSCAPE.name()),
                OrientationMode.LANDSCAPE);
    }

    public static void setOrientation(Context context, OrientationMode mode) {
        prefs(context).edit().putString(KEY_ORIENTATION,
                (mode == null ? OrientationMode.LANDSCAPE : mode).name()).apply();
    }

    public static ExitBehavior getExitBehavior(Context context) {
        return enumValue(ExitBehavior.class,
                prefs(context).getString(KEY_EXIT, ExitBehavior.MINI.name()),
                ExitBehavior.MINI);
    }

    public static void setExitBehavior(Context context, ExitBehavior behavior) {
        prefs(context).edit().putString(KEY_EXIT,
                (behavior == null ? ExitBehavior.MINI : behavior).name()).apply();
    }

    public static LibraryFilter getLibraryFilter(Context context) {
        return enumValue(LibraryFilter.class,
                prefs(context).getString(KEY_FILTER, LibraryFilter.ALL.name()),
                LibraryFilter.ALL);
    }

    /** The album value is meaningful only when the filter is ALBUM. */
    public static String getLibraryAlbum(Context context) {
        return prefs(context).getString(KEY_ALBUM, null);
    }

    public static void saveLibrarySelection(Context context, LibraryFilter filter, String album) {
        LibraryFilter checked = filter == null ? LibraryFilter.ALL : filter;
        String storedAlbum = checked == LibraryFilter.ALBUM ? album : null;
        if (checked == LibraryFilter.ALBUM && (storedAlbum == null || storedAlbum.isEmpty())) {
            checked = LibraryFilter.ALL;
        }
        prefs(context).edit().putString(KEY_FILTER, checked.name())
                .putString(KEY_ALBUM, storedAlbum).apply();
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, String raw, T fallback) {
        if (raw != null) {
            try {
                return Enum.valueOf(type, raw);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return fallback;
    }
}
