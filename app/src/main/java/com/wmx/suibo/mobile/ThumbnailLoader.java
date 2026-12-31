package com.wmx.suibo.mobile;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Background thumbnail decoder with a memory cache and recycled-view protection. */
public final class ThumbnailLoader {
    private final ContentResolver resolver;
    private final LruCache<String, Bitmap> cache;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final int targetWidth;
    private final int targetHeight;

    public ThumbnailLoader(Context context) {
        Context appContext = context.getApplicationContext();
        resolver = appContext.getContentResolver();
        float density = appContext.getResources().getDisplayMetrics().density;
        targetWidth = Math.max(240, Math.round(150f * density));
        targetHeight = Math.round(targetWidth * 9f / 16f);
        int maxKilobytes = (int) (Runtime.getRuntime().maxMemory() / 1024L / 8L);
        maxKilobytes = Math.max(8 * 1024, Math.min(32 * 1024, maxKilobytes));
        cache = new LruCache<String, Bitmap>(maxKilobytes) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return Math.max(1, value.getByteCount() / 1024);
            }
        };
    }

    public void load(VideoItem item, ImageView imageView) {
        final String key = item.uri.toString();
        imageView.setTag(R.id.tag_thumbnail_uri, key);
        Bitmap cached = cache.get(key);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }
        imageView.setImageDrawable(null);
        executor.execute(() -> {
            Bitmap bitmap = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    bitmap = resolver.loadThumbnail(
                            item.uri, new Size(targetWidth, targetHeight), null);
                } else {
                    bitmap = MediaStore.Video.Thumbnails.getThumbnail(
                            resolver,
                            item.id,
                            MediaStore.Video.Thumbnails.MINI_KIND,
                            null);
                }
            } catch (Exception ignored) {
                // A damaged/unsupported video simply keeps the branded placeholder.
            }
            final Bitmap result = bitmap;
            if (result != null) cache.put(key, result);
            mainHandler.post(() -> {
                if (result == null || result.isRecycled()) return;
                if (key.equals(imageView.getTag(R.id.tag_thumbnail_uri))) {
                    imageView.setImageBitmap(result);
                }
            });
        });
    }

    public void shutdown() {
        executor.shutdownNow();
        mainHandler.removeCallbacksAndMessages(null);
    }
}
