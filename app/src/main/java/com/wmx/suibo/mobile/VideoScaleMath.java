package com.wmx.suibo.mobile;

/** Aspect-ratio transform factors for a TextureView that would otherwise stretch to its bounds. */
public final class VideoScaleMath {
    private VideoScaleMath() {}

    public static float[] factors(int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                                  PlaybackPreferences.VideoScaleMode mode) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0
                || mode == null || mode == PlaybackPreferences.VideoScaleMode.STRETCH) {
            return new float[]{1f, 1f};
        }
        float viewAspect = (float) viewWidth / viewHeight;
        float videoAspect = (float) videoWidth / videoHeight;
        if (mode == PlaybackPreferences.VideoScaleMode.FIT) {
            if (viewAspect > videoAspect) return new float[]{videoAspect / viewAspect, 1f};
            if (viewAspect < videoAspect) return new float[]{1f, viewAspect / videoAspect};
            return new float[]{1f, 1f};
        }
        // CROP: fill both axes while preserving proportions, trimming the overflow.
        if (viewAspect > videoAspect) return new float[]{1f, viewAspect / videoAspect};
        if (viewAspect < videoAspect) return new float[]{videoAspect / viewAspect, 1f};
        return new float[]{1f, 1f};
    }
}
