package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlayerStatusFormatTest {
    @Test
    public void phonePercentCoversEmptyFullAndMiddleValues() {
        assertEquals(0, PlayerStatusFormat.phonePercent(0, 100));
        assertEquals(50, PlayerStatusFormat.phonePercent(50, 100));
        assertEquals(100, PlayerStatusFormat.phonePercent(100, 100));
        assertEquals(42, PlayerStatusFormat.phonePercent(21, 50));
        assertEquals(33, PlayerStatusFormat.phonePercent(1, 3));
    }

    @Test
    public void phonePercentHandlesUnknownAndClampedValues() {
        assertEquals(100, PlayerStatusFormat.phonePercent(101, 100));
        assertEquals(-1, PlayerStatusFormat.phonePercent(-5, 100));
        assertEquals(-1, PlayerStatusFormat.phonePercent(50, 0));
        assertEquals(-1, PlayerStatusFormat.phonePercent(50, -1));
        assertEquals(-1, PlayerStatusFormat.phonePercent(-1, 100));
    }

    @Test
    public void chargingDetectsChargingAndFull() {
        assertTrue(PlayerStatusFormat.isCharging(
                PlayerStatusFormat.BATTERY_STATUS_CHARGING));
        assertTrue(PlayerStatusFormat.isCharging(
                PlayerStatusFormat.BATTERY_STATUS_FULL));
        assertFalse(PlayerStatusFormat.isCharging(3));
        assertFalse(PlayerStatusFormat.isCharging(4));
        assertFalse(PlayerStatusFormat.isCharging(-1));
    }
}
