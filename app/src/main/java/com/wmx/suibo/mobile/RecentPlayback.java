package com.wmx.suibo.mobile;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local playback history: one entry per video, newest first.
 *
 * <p>This is deliberately a history only. It stores when a video was last
 * started, never a playback position or a resume setting.</p>
 */
public final class RecentPlayback {
    /** Keeps the history bounded while leaving plenty of room for browsing. */
    public static final int MAX_ENTRIES = 100;
    private static final String FIELD_SEPARATOR = "|";
    private static final String ROW_SEPARATOR = "\n";

    public static final class Entry {
        public final long videoId;
        public final long playedAtMs;

        public Entry(long videoId, long playedAtMs) {
            this.videoId = videoId;
            this.playedAtMs = playedAtMs;
        }
    }

    private final List<Entry> entries;

    private RecentPlayback(List<Entry> entries) {
        this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public static RecentPlayback empty() {
        return new RecentPlayback(Collections.emptyList());
    }

    public List<Entry> entries() {
        return entries;
    }

    public int size() {
        return entries.size();
    }

    public long lastPlayedAt(long videoId) {
        for (Entry entry : entries) {
            if (entry.videoId == videoId) return entry.playedAtMs;
        }
        return 0L;
    }

    /**
     * Moves the video to the front and refreshes its timestamp. Recording the
     * same video twice never creates a duplicate.
     */
    public RecentPlayback record(long videoId, long playedAtMs) {
        if (videoId <= 0L || playedAtMs < 0L) return this;
        List<Entry> next = new ArrayList<>();
        next.add(new Entry(videoId, playedAtMs));
        for (Entry entry : entries) {
            if (entry.videoId != videoId && next.size() < MAX_ENTRIES) next.add(entry);
        }
        return new RecentPlayback(next);
    }

    public RecentPlayback remove(long videoId) {
        List<Entry> next = new ArrayList<>();
        boolean changed = false;
        for (Entry entry : entries) {
            if (entry.videoId == videoId) {
                changed = true;
            } else {
                next.add(entry);
            }
        }
        return changed ? new RecentPlayback(next) : this;
    }

    public RecentPlayback clear() {
        return entries.isEmpty() ? this : empty();
    }

    public String serialize() {
        StringBuilder out = new StringBuilder();
        for (Entry entry : entries) {
            if (out.length() > 0) out.append(ROW_SEPARATOR);
            out.append(entry.videoId).append(FIELD_SEPARATOR).append(entry.playedAtMs);
        }
        return out.toString();
    }

    /** Invalid rows are ignored, so a damaged preference never breaks the gallery. */
    public static RecentPlayback parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) return empty();
        Map<Long, Entry> unique = new HashMap<>();
        List<Long> order = new ArrayList<>();
        for (String row : raw.split(ROW_SEPARATOR)) {
            String line = row.trim();
            int separator = line.indexOf(FIELD_SEPARATOR);
            if (separator <= 0 || separator != line.lastIndexOf(FIELD_SEPARATOR)) continue;
            try {
                long videoId = Long.parseLong(line.substring(0, separator));
                long playedAtMs = Long.parseLong(line.substring(separator + 1));
                if (videoId <= 0L || playedAtMs < 0L) continue;
                Entry previous = unique.get(videoId);
                if (previous == null) {
                    unique.put(videoId, new Entry(videoId, playedAtMs));
                    order.add(videoId);
                } else if (playedAtMs > previous.playedAtMs) {
                    unique.put(videoId, new Entry(videoId, playedAtMs));
                }
            } catch (NumberFormatException ignored) {
                // Skip only this row; keep the rest of the local history.
            }
        }
        List<Entry> entries = new ArrayList<>();
        for (Long videoId : order) entries.add(unique.get(videoId));
        Collections.sort(entries, (left, right) ->
                Long.compare(right.playedAtMs, left.playedAtMs));
        if (entries.size() > MAX_ENTRIES) {
            entries = new ArrayList<>(entries.subList(0, MAX_ENTRIES));
        }
        return entries.isEmpty() ? empty() : new RecentPlayback(entries);
    }

    /** Returns available gallery items in history order, ignoring deleted files. */
    public static List<VideoItem> select(List<VideoItem> available, RecentPlayback history) {
        Map<Long, VideoItem> byId = new HashMap<>();
        for (VideoItem item : available) byId.put(item.id, item);
        List<VideoItem> result = new ArrayList<>();
        if (history == null) return result;
        for (Entry entry : history.entries) {
            VideoItem item = byId.get(entry.videoId);
            if (item != null) result.add(item);
        }
        return result;
    }

    /** Human-friendly local time used on the recent cards. */
    public static String formatPlayedAt(long playedAtMs, long nowMs) {
        if (playedAtMs <= 0L) return "";
        long elapsed = Math.max(0L, nowMs - playedAtMs);
        if (elapsed < 60_000L) return "刚刚";
        if (elapsed < 3_600_000L) return (elapsed / 60_000L) + " 分钟前";
        if (elapsed < 86_400_000L) return (elapsed / 3_600_000L) + " 小时前";
        if (elapsed < 172_800_000L) return "昨天";
        if (elapsed < 604_800_000L) return (elapsed / 86_400_000L) + " 天前";
        Date date = new Date(playedAtMs);
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTime(date);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) {
            return new SimpleDateFormat("MM月dd日", Locale.CHINA).format(date);
        }
        return new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA).format(date);
    }
}
