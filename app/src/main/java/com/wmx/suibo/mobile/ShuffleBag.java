package com.wmx.suibo.mobile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * A shuffle bag never repeats a track until every other queued track has had a
 * turn. It also makes short queues behave sensibly (a two-video queue simply
 * alternates, a one-video queue stays on that video).
 */
public final class ShuffleBag {
    private final Random random;
    private final List<Integer> remaining = new ArrayList<>();
    private int size = 0;
    private int last = -1;

    public ShuffleBag(Random random) {
        this.random = random;
    }

    /** Starts a new round whose first next() will not return current. */
    public void reset(int queueSize, int current) {
        size = Math.max(0, queueSize);
        last = current;
        remaining.clear();
        for (int i = 0; i < size; i++) {
            if (i != current) remaining.add(i);
        }
        Collections.shuffle(remaining, random);
    }

    public int next(int current, int queueSize) {
        if (queueSize <= 0) return -1;
        if (queueSize == 1) {
            last = 0;
            return 0;
        }
        if (size != queueSize || last != current || remaining.isEmpty()) {
            reset(queueSize, current);
        }
        if (remaining.isEmpty()) {
            // Only a one-item queue can get here; guard in case of misuse.
            return Math.floorMod(current, queueSize);
        }
        last = remaining.remove(0);
        return last;
    }
}
