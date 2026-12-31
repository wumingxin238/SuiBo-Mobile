package com.wmx.suibo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/** Persists the local recent-playback history keyed by MediaStore video id. */
public final class RecentPlaybackStore {
    private static final String KEY_RECENT = "recent_playback_entries";

    private RecentPlaybackStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PlaybackPreferences.PREFS, Context.MODE_PRIVATE);
    }

    public static RecentPlayback load(Context context) {
        return RecentPlayback.parse(prefs(context).getString(KEY_RECENT, ""));
    }

    /** Called only after a video has actually started, never on a failed prepare. */
    public static synchronized void record(Context context, long videoId) {
        if (videoId <= 0L) return;
        RecentPlayback next = load(context).record(videoId, System.currentTimeMillis());
        // commit() keeps a just-played item even if the process is swiped away.
        prefs(context).edit().putString(KEY_RECENT, next.serialize()).commit();
    }

    public static synchronized boolean remove(Context context, long videoId) {
        RecentPlayback current = load(context);
        RecentPlayback next = current.remove(videoId);
        if (next == current) return false;
        prefs(context).edit().putString(KEY_RECENT, next.serialize()).commit();
        return true;
    }

    public static List<VideoItem> select(List<VideoItem> available, RecentPlayback history) {
        return RecentPlayback.select(available, history);
    }
}
