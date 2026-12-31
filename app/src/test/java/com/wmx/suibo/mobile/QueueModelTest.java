package com.wmx.suibo.mobile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class QueueModelTest {
    @Test
    public void nextWrapsAtTheEndForContinuousPlayback() {
        assertEquals(1, QueueModel.next(0, 4));
        assertEquals(0, QueueModel.next(3, 4));
    }

    @Test
    public void previousWrapsAtTheStart() {
        assertEquals(3, QueueModel.previous(0, 4));
        assertEquals(0, QueueModel.previous(1, 4));
    }

    @Test
    public void singleItemQueuesLoopBackToThemselves() {
        assertEquals(0, QueueModel.next(0, 1));
        assertEquals(0, QueueModel.previous(0, 1));
    }

    @Test
    public void emptyQueuesHaveNoTarget() {
        assertEquals(-1, QueueModel.next(0, 0));
        assertEquals(-1, QueueModel.previous(0, 0));
    }
}
