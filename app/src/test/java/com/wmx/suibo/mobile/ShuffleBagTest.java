package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

public class ShuffleBagTest {
    @Test
    public void eachRoundVisitsEveryOtherTrackOnceBeforeRepeating() {
        ShuffleBag bag = new ShuffleBag(new Random(42L));
        bag.reset(5, 0);
        Set<Integer> seen = new HashSet<>();
        int current = 0;
        for (int i = 0; i < 4; i++) {
            int next = bag.next(current, 5);
            assertNotEquals(current, next);
            assertTrue("track " + next + " appeared twice", seen.add(next));
            current = next;
        }
        assertEquals(4, seen.size());
        // The round is exhausted; the next draw starts another round and still
        // refuses to repeat the track that is currently playing.
        int nextRound = bag.next(current, 5);
        assertNotEquals(current, nextRound);
        assertTrue(nextRound >= 0 && nextRound < 5);
    }

    @Test
    public void twoVideosAlternate() {
        ShuffleBag bag = new ShuffleBag(new Random(7L));
        bag.reset(2, 0);
        assertEquals(1, bag.next(0, 2));
        assertEquals(0, bag.next(1, 2));
        assertEquals(1, bag.next(0, 2));
    }

    @Test
    public void singleVideoStaysOnItself() {
        ShuffleBag bag = new ShuffleBag(new Random(1L));
        bag.reset(1, 0);
        assertEquals(0, bag.next(0, 1));
        assertEquals(0, bag.next(0, 1));
    }

    @Test
    public void emptyQueueHasNoTarget() {
        ShuffleBag bag = new ShuffleBag(new Random(1L));
        assertEquals(-1, bag.next(0, 0));
    }
}
