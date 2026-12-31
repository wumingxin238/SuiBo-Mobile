package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlayerGestureEngineTest {
    private static final int SLOP = 8;

    @Test
    public void horizontalMovementLocksScrubbing() {
        PlayerGestureEngine engine = new PlayerGestureEngine();
        engine.begin(800f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.SCRUB, engine.update(40f, 3f, SLOP));
        assertEquals(PlayerGestureEngine.Gesture.SCRUB, engine.update(40f, -200f, SLOP));
    }

    @Test
    public void verticalMovementUsesTheSideWhereItStarted() {
        PlayerGestureEngine left = new PlayerGestureEngine();
        left.begin(200f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.BRIGHTNESS, left.update(3f, -40f, SLOP));

        PlayerGestureEngine right = new PlayerGestureEngine();
        right.begin(1400f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.VOLUME, right.update(3f, 40f, SLOP));
    }

    @Test
    public void tinyOrEquallyBalancedMovementDoesNotStartAGesture() {
        PlayerGestureEngine engine = new PlayerGestureEngine();
        engine.begin(800f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.NONE, engine.update(4f, 4f, SLOP));
        assertEquals(PlayerGestureEngine.Gesture.NONE, engine.update(10f, -10f, SLOP));
    }

    @Test
    public void resetAllowsTheNextGestureToChooseAgain() {
        PlayerGestureEngine engine = new PlayerGestureEngine();
        engine.begin(200f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.BRIGHTNESS, engine.update(0f, -30f, SLOP));
        engine.reset();
        assertEquals(PlayerGestureEngine.Gesture.NONE, engine.getGesture());
        engine.begin(1400f, 1600f);
        assertEquals(PlayerGestureEngine.Gesture.SCRUB, engine.update(-50f, 0f, SLOP));
    }

    @Test
    public void verticalTravelIsClampedToZeroAndOneHundredPercent() {
        assertEquals(50, PlayerGestureEngine.adjustedPercent(50, 0f, 1000f));
        assertEquals(100, PlayerGestureEngine.adjustedPercent(50, -375f, 1000f));
        assertEquals(0, PlayerGestureEngine.adjustedPercent(50, 375f, 1000f));
        assertEquals(33, PlayerGestureEngine.adjustedPercent(150, 500f, 1000f));
        assertEquals(50, PlayerGestureEngine.adjustedPercent(50, 500f, 0f));
    }
}
