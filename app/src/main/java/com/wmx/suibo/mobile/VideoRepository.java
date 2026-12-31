package com.wmx.suibo.mobile;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads the device video gallery through the public MediaStore API. */
public final class VideoRepository {
    public static final String UNKNOWN_ALBUM = "未分类";
    private static final String SORT_ORDER =
            MediaStore.Video.Media.DATE_ADDED + " DESC, " + MediaStore.Video.Media._ID + " DESC";

    private VideoRepository() {}

    /**
     * Returns all videos visible to this app in a stable newest-first order.
     * The caller should run this off the main thread. A SecurityException is propagated
     * so the screen can distinguish "permission lost" from "gallery is empty".
     */
    public static List<VideoItem> query(Context context) {
        ContentResolver resolver = context.getContentResolver();
        Uri collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.SIZE
        };
        List<VideoItem> videos = new ArrayList<>();
        Cursor cursor = resolver.query(collection, projection, null, null, SORT_ORDER);
        if (cursor == null) return videos;
        try {
            int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int durationColumn = cursor.getColumnIndex(MediaStore.Video.Media.DURATION);
            int bucketColumn = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
            int dateColumn = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
            int sizeColumn = cursor.getColumnIndex(MediaStore.Video.Media.SIZE);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idColumn);
                if (id <= 0L) continue;
                String displayName = nameColumn >= 0 ? cursor.getString(nameColumn) : null;
                String title = cleanTitle(displayName);
                String album = bucketColumn >= 0 ? cursor.getString(bucketColumn) : null;
                if (album == null || album.trim().isEmpty()) {
                    album = UNKNOWN_ALBUM;
                } else {
                    album = album.trim();
                }
                long duration = durationColumn >= 0 ? cursor.getLong(durationColumn) : 0L;
                long dateAdded = dateColumn >= 0 ? cursor.getLong(dateColumn) : 0L;
                long size = sizeColumn >= 0 ? cursor.getLong(sizeColumn) : 0L;
                Uri uri = ContentUris.withAppendedId(collection, id);
                videos.add(new VideoItem(
                        id,
                        uri,
                        title,
                        album,
                        Math.max(0L, duration),
                        Math.max(0L, dateAdded) * 1000L,
                        Math.max(0L, size)));
            }
        } finally {
            cursor.close();
        }
        return videos;
    }

    /** Re-queries the same newest-first view used by the gallery, scoped to one album. */
    public static List<VideoItem> queryByAlbum(Context context, String album) {
        List<VideoItem> all = query(context);
        if (album == null) return all;
        List<VideoItem> result = new ArrayList<>();
        for (VideoItem item : all) {
            if (album.equals(item.album)) result.add(item);
        }
        return result;
    }

    /** Album chips keep the newest-first order in which folders are encountered. */
    public static LinkedHashMap<String, Integer> albumCounts(List<VideoItem> videos) {
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        for (VideoItem video : videos) {
            Integer previous = counts.get(video.album);
            counts.put(video.album, previous == null ? 1 : previous + 1);
        }
        return counts;
    }

    static String cleanTitle(String displayName) {
        if (displayName == null) return "未命名视频";
        String trimmed = displayName.trim();
        if (trimmed.isEmpty()) return "未命名视频";
        int dot = trimmed.lastIndexOf('.');
        if (dot > 0) trimmed = trimmed.substring(0, dot);
        trimmed = trimmed.trim();
        return trimmed.isEmpty() ? "未命名视频" : trimmed;
    }

    // ---- Gallery permission helpers (Android 7 through Android 14) ----

    public static boolean hasMediaPermission(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)) return true;
            return Build.VERSION.SDK_INT >= 34
                    && isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
        }
        return isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    public static boolean hasFullMediaPermission(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            return isGranted(context, Manifest.permission.READ_MEDIA_VIDEO);
        }
        return isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    public static String[] mediaPermissions() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[] {
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            };
        }
        if (Build.VERSION.SDK_INT == 33) {
            return new String[] {Manifest.permission.READ_MEDIA_VIDEO};
        }
        return new String[] {Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    /** Permission that must be granted in system settings for full gallery access. */
    public static String fullAccessPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_VIDEO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private static boolean isGranted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }
}
