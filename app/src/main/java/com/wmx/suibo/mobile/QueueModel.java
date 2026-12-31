package com.wmx.suibo.mobile;

/** Queue navigation for the always-looping, folder-scoped phone playlist. */
public final class QueueModel {
    private QueueModel() {}

    public static int next(int index, int size) {
        if (size <= 0) return -1;
        return Math.floorMod(index + 1, size);
    }

    public static int previous(int index, int size) {
        if (size <= 0) return -1;
        return Math.floorMod(index - 1, size);
    }
}
