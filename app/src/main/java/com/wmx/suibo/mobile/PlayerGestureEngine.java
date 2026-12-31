package com.wmx.suibo.mobile;

/**
 * Pure gesture classification and adjustment math, independent of Android views.
 * Horizontal = seek; upward/downward on the left half = brightness; on the right = volume.
 */
public final class PlayerGestureEngine {
    public enum Gesture { NONE, SCRUB, BRIGHTNESS, VOLUME }

    private Gesture gesture = Gesture.NONE;
    private boolean leftHalf = true;

    public void begin(float rawX, float width) {
        gesture = Gesture.NONE;
        leftHalf = width <= 0f || rawX < width / 2f;
    }

    /** Locks the gesture only after a clear dominant direction, never flipping mid-drag. */
    public Gesture update(float dx, float dy, int touchSlop) {
        if (gesture != Gesture.NONE) return gesture;
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        if (ax > touchSlop && ax > ay * 1.15f) {
            gesture = Gesture.SCRUB;
        } else if (ay > touchSlop && ay > ax * 1.15f) {
            gesture = leftHalf ? Gesture.BRIGHTNESS : Gesture.VOLUME;
        } else if (ax > touchSlop * 1.8f && ay > touchSlop * 1.8f && ax != ay) {
            gesture = ax > ay ? Gesture.SCRUB
                    : (leftHalf ? Gesture.BRIGHTNESS : Gesture.VOLUME);
        }
        return gesture;
    }

    public Gesture getGesture() {
        return gesture;
    }

    public void reset() {
        gesture = Gesture.NONE;
    }

    /**
     * A vertical travel of 75% of the screen height spans the complete 0–100 range.
     * Moving up (negative dy) raises the level; moving down lowers it.
     */
    public static int adjustedPercent(int startPercent, float dy, float height) {
        int start = Math.max(0, Math.min(100, startPercent));
        if (height <= 0f) return start;
        double delta = (-dy / (height * 0.75d)) * 100d;
        long value = Math.round(start + delta);
        return (int) Math.max(0L, Math.min(100L, value));
    }
}
