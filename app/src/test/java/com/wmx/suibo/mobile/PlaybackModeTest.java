package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlaybackModeTest {
    @Test
    public void singleModeButtonCyclesInDesktopOrderAndWraps() {
        assertEquals(PlaybackMode.LOOP_ONE, PlaybackMode.LOOP_ALL.next());
        assertEquals(PlaybackMode.SHUFFLE, PlaybackMode.LOOP_ONE.next());
        assertEquals(PlaybackMode.SEQUENTIAL, PlaybackMode.SHUFFLE.next());
        assertEquals(PlaybackMode.LOOP_ALL, PlaybackMode.SEQUENTIAL.next());
    }
}
