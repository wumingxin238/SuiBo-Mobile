package com.wmx.suibo.mobile;

import java.util.Locale;

/** Small, dependency-free time formatters shared by the player and its tests. */
public final class TimeUtils {
    private TimeUtils() {}

    /** Formats a position or duration as mm:ss, or h:mm:ss once it reaches one hour. */
    public static String formatDuration(long millis) {
        long totalSeconds = Math.max(0L, millis) / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    /** Signed amount used by the scrub preview, for example "+00:12" or "-01:05". */
    public static String formatDelta(long deltaMillis) {
        if (deltaMillis == 0L) return "±00:00";
        return (deltaMillis > 0L ? "+" : "-") + formatDuration(Math.abs(deltaMillis));
    }
}
