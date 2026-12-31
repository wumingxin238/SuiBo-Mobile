package com.wmx.suibo.mobile;

/**
 * Playback modes follow the same order as the desktop player so the single mode
 * button feels familiar: repeat all -> repeat one -> shuffle -> play in order.
 */
public enum PlaybackMode {
    LOOP_ALL,
    LOOP_ONE,
    SHUFFLE,
    SEQUENTIAL;

    public PlaybackMode next() {
        PlaybackMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
