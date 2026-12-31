package com.wmx.suibo.mobile;

/**
 * Pure position math for horizontal scrubbing. Kept free of Android classes so the
 * gesture mapping is deterministic and covered by plain JVM unit tests.
 */
public final class ScrubEngine {
    public static final int PROGRESS_MAX = 1000;

    private ScrubEngine() {}

    public static long clamp(long value, long min, long max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Maps a horizontal finger delta to a playback target.
     * Dragging right advances, dragging left rewinds, and crossing either end clamps
     * to the first/last frame instead of wrapping to the other side.
     */
    public static long targetFromDrag(long startMs, int deltaX, int width, long durationMs) {
        if (durationMs <= 0L) return 0L;
        long start = clamp(startMs, 0L, durationMs);
        if (width <= 0) return start;
        double fraction = (double) deltaX / (double) width;
        long target = start + Math.round(fraction * (double) durationMs);
        return clamp(target, 0L, durationMs);
    }

    public static long deltaFromDrag(int deltaX, int width, long durationMs) {
        if (width <= 0 || durationMs <= 0L) return 0L;
        return Math.round(((double) deltaX / (double) width) * (double) durationMs);
    }

    public static int progressOf(long positionMs, long durationMs) {
        if (durationMs <= 0L) return 0;
        double fraction = (double) clamp(positionMs, 0L, durationMs) / (double) durationMs;
        return (int) clamp(Math.round(fraction * PROGRESS_MAX), 0L, PROGRESS_MAX);
    }

    public static long positionOfProgress(int progress, long durationMs) {
        if (durationMs <= 0L) return 0L;
        int bounded = Math.max(0, Math.min(PROGRESS_MAX, progress));
        return Math.round(((double) bounded / (double) PROGRESS_MAX) * (double) durationMs);
    }
}
