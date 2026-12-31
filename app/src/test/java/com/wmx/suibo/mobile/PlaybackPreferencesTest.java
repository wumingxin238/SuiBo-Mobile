package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlaybackPreferencesTest {
    @Test
    public void sixSpeedChoicesAreSupported() {
        assertEquals(6, PlaybackPreferences.SPEEDS.length);
        assertEquals(0.5f, PlaybackPreferences.normalizeSpeed(0.5f), 0f);
        assertEquals(2f, PlaybackPreferences.normalizeSpeed(2f), 0f);
    }

    @Test
    public void unknownOrCorruptSpeedsFallBackToNormalSpeed() {
        assertEquals(1f, PlaybackPreferences.normalizeSpeed(0f), 0f);
        assertEquals(1f, PlaybackPreferences.normalizeSpeed(3f), 0f);
        assertEquals(1f, PlaybackPreferences.normalizeSpeed(Float.NaN), 0f);
        assertEquals(0.75f, PlaybackPreferences.normalizeSpeed(0.7501f), 0f);
    }

    @Test
    public void speedLabelsAreCompactAndReadable() {
        assertEquals("0.5×", PlaybackPreferences.formatSpeed(0.5f));
        assertEquals("0.75×", PlaybackPreferences.formatSpeed(0.75f));
        assertEquals("1×", PlaybackPreferences.formatSpeed(1f));
        assertEquals("1.25×", PlaybackPreferences.formatSpeed(1.25f));
        assertEquals("1.5×", PlaybackPreferences.formatSpeed(1.5f));
        assertEquals("2×", PlaybackPreferences.formatSpeed(2f));
    }
}
