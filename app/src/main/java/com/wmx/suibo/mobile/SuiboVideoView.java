package com.wmx.suibo.mobile;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

/**
 * Texture-backed render target for the shared PlaybackManager.
 *
 * <p>A TextureView is composited inside the activity window, avoiding
 * SurfaceView black frames on some emulators and vendor ROMs. The texture is
 * scaled around its centre to preserve the video aspect ratio. This view never
 * owns a MediaPlayer and never pauses playback: when it is destroyed the audio
 * session keeps running in the foreground service.</p>
 */
public class SuiboVideoView extends FrameLayout implements TextureView.SurfaceTextureListener {
    public interface SurfaceListener {
        void onSurfaceAvailable(Surface surface);

        void onSurfaceDestroyed(Surface surface);
    }

    private final TextureView textureView;
    private Surface outputSurface;
    private SurfaceListener surfaceListener;
    private int videoWidth = 0;
    private int videoHeight = 0;
    private PlaybackPreferences.VideoScaleMode scaleMode = PlaybackPreferences.VideoScaleMode.FIT;

    public SuiboVideoView(Context context) {
        this(context, null);
    }

    public SuiboVideoView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBackgroundColor(0xFF000000);
        textureView = new TextureView(context);
        textureView.setLayoutParams(new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
        textureView.setSurfaceTextureListener(this);
        addView(textureView);
    }

    public void setSurfaceListener(SurfaceListener listener) {
        surfaceListener = listener;
        if (listener != null && outputSurface != null && outputSurface.isValid()) {
            listener.onSurfaceAvailable(outputSurface);
        }
    }

    /** Called by the activity when PlaybackManager reports new video dimensions. */
    public void setVideoSize(int width, int height) {
        videoWidth = Math.max(0, width);
        videoHeight = Math.max(0, height);
        applyAspectTransform();
    }

    public Surface getOutputSurface() {
        return outputSurface;
    }

    public void setScaleMode(PlaybackPreferences.VideoScaleMode mode) {
        scaleMode = mode == null ? PlaybackPreferences.VideoScaleMode.FIT : mode;
        applyAspectTransform();
    }

    private void applyAspectTransform() {
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            textureView.setTransform(new Matrix());
            return;
        }
        float[] factors = VideoScaleMath.factors(
                viewWidth, viewHeight, videoWidth, videoHeight, scaleMode);
        Matrix matrix = new Matrix();
        matrix.setScale(factors[0], factors[1], viewWidth / 2f, viewHeight / 2f);
        textureView.setTransform(matrix);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        applyAspectTransform();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        releaseSurface();
        outputSurface = new Surface(surface);
        if (surfaceListener != null) surfaceListener.onSurfaceAvailable(outputSurface);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        applyAspectTransform();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        Surface lost = outputSurface;
        outputSurface = null;
        if (lost != null) {
            if (surfaceListener != null) surfaceListener.onSurfaceDestroyed(lost);
            lost.release();
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // Some ROMs detach without a final surface callback. Detaching the sink is
        // harmless for playback and ensures the service keeps only audio.
        if (outputSurface != null && surfaceListener != null) {
            surfaceListener.onSurfaceDestroyed(outputSurface);
        }
    }

    private void releaseSurface() {
        if (outputSurface != null) {
            if (surfaceListener != null) surfaceListener.onSurfaceDestroyed(outputSurface);
            outputSurface.release();
            outputSurface = null;
        }
    }
}
