package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TimeUtilsTest {
    @Test
    public void formatsShortAndLongDurations() {
        assertEquals("00:00", TimeUtils.formatDuration(0));
        assertEquals("00:09", TimeUtils.formatDuration(9999));
        assertEquals("01:05", TimeUtils.formatDuration(65000));
        assertEquals("59:59", TimeUtils.formatDuration(3599000));
        assertEquals("1:00:00", TimeUtils.formatDuration(3600000));
        assertEquals("1:01:01", TimeUtils.formatDuration(3661000));
    }

    @Test
    public void negativePositionsNeverRenderAsNegativeClockTime() {
        assertEquals("00:00", TimeUtils.formatDuration(-250));
    }

    @Test
    public void formatsSignedScrubDeltas() {
        assertEquals("+00:12", TimeUtils.formatDelta(12500));
        assertEquals("-01:05", TimeUtils.formatDelta(-65000));
        assertEquals("±00:00", TimeUtils.formatDelta(0));
    }
}
