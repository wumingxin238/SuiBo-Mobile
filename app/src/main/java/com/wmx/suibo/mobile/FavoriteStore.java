package com.wmx.suibo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Persistent local favorites keyed by the MediaStore video id. */
public final class FavoriteStore {
    private static final String PREFS = "suibo_mobile";
    private static final String KEY_FAVORITE_IDS = "favorite_video_ids";

    private FavoriteStore() {}

    public static Set<String> load(Context context) {
        SharedPreferences preferences =
                context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> stored = preferences.getStringSet(KEY_FAVORITE_IDS, null);
        if (stored == null || stored.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(new HashSet<>(stored));
    }

    public static boolean isFavorite(Context context, long id) {
        return load(context).contains(Long.toString(id));
    }

    /** Toggles one id atomically and returns whether it is now a favorite. */
    public static synchronized boolean toggle(Context context, long id) {
        if (id <= 0L) return false;
        SharedPreferences preferences =
                context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> next = new HashSet<>(
                preferences.getStringSet(KEY_FAVORITE_IDS, Collections.emptySet()));
        String key = Long.toString(id);
        boolean favorite;
        if (next.contains(key)) {
            next.remove(key);
            favorite = false;
        } else {
            next.add(key);
            favorite = true;
        }
        // commit() so a star tap followed by leaving the screen is not lost.
        preferences.edit().putStringSet(KEY_FAVORITE_IDS, next).commit();
        return favorite;
    }

    public static List<VideoItem> filter(List<VideoItem> videos, Set<String> ids) {
        List<VideoItem> result = new ArrayList<>();
        for (VideoItem item : videos) {
            if (ids.contains(Long.toString(item.id))) result.add(item);
        }
        return result;
    }

    public static int count(List<VideoItem> videos, Set<String> ids) {
        int count = 0;
        for (VideoItem item : videos) {
            if (ids.contains(Long.toString(item.id))) count++;
        }
        return count;
    }
}
