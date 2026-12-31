package com.wmx.suibo.mobile;

/** Pure formatting helpers for the player status strip. */
public final class PlayerStatusFormat {
    public static final int BATTERY_STATUS_CHARGING = 2;
    public static final int BATTERY_STATUS_FULL = 5;

    private PlayerStatusFormat() {
    }

    /** Returns 0..100, or -1 when the sticky battery extra is unavailable. */
    public static int phonePercent(int level, int scale) {
        if (level < 0 || scale <= 0) return -1;
        int percent = Math.round(level * 100f / scale);
        return Math.max(0, Math.min(100, percent));
    }

    public static boolean isCharging(int status) {
        return status == BATTERY_STATUS_CHARGING || status == BATTERY_STATUS_FULL;
    }
}
