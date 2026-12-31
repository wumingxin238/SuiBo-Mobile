package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ScrubEngineTest {
    @Test
    public void draggingRightAdvancesProportionallyToScreenWidth() {
        // Ten percent of the screen maps to ten percent of a two minute video.
        assertEquals(72000L, ScrubEngine.targetFromDrag(60000L, 100, 1000, 120000L));
    }

    @Test
    public void draggingLeftRewinds() {
        assertEquals(48000L, ScrubEngine.targetFromDrag(60000L, -100, 1000, 120000L));
    }

    @Test
    public void draggingPastEitherEdgeClampsToTheVideoBounds() {
        assertEquals(0L, ScrubEngine.targetFromDrag(5000L, -800, 1000, 120000L));
        assertEquals(120000L, ScrubEngine.targetFromDrag(110000L, 800, 1000, 120000L));
    }

    @Test
    public void degenerateDimensionsAndUnknownDurationAreSafe() {
        assertEquals(4200L, ScrubEngine.targetFromDrag(4200L, 300, 0, 10000L));
        assertEquals(0L, ScrubEngine.targetFromDrag(4200L, 300, 1000, 0L));
        assertEquals(0L, ScrubEngine.deltaFromDrag(300, 0, 10000L));
        assertEquals(0L, ScrubEngine.deltaFromDrag(300, 1000, -1L));
    }

    @Test
    public void deltaUsesTheSameMappingAsTheTarget() {
        assertEquals(12000L, ScrubEngine.deltaFromDrag(100, 1000, 120000L));
        assertEquals(-12000L, ScrubEngine.deltaFromDrag(-100, 1000, 120000L));
    }

    @Test
    public void progressAndPositionRoundTripWithinOneFrame() {
        int progress = ScrubEngine.progressOf(45000L, 120000L);
        assertEquals(375, progress);
        assertEquals(45000L, ScrubEngine.positionOfProgress(progress, 120000L));
    }

    @Test
    public void progressIsClampedEvenWhenMediaReportsAnOutOfRangePosition() {
        assertEquals(0, ScrubEngine.progressOf(-1L, 120000L));
        assertEquals(1000, ScrubEngine.progressOf(150000L, 120000L));
        assertEquals(0, ScrubEngine.progressOf(1000L, 0L));
        assertEquals(0L, ScrubEngine.positionOfProgress(1000, 0L));
        assertEquals(120000L, ScrubEngine.positionOfProgress(2000, 120000L));
    }
}
