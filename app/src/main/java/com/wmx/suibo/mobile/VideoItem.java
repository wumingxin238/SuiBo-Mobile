package com.wmx.suibo.mobile;

import android.net.Uri;

/** One playable video discovered in the device gallery. */
public final class VideoItem {
    public final long id;
    public final Uri uri;
    public final String title;
    public final String album;
    public final long durationMs;
    public final long dateAddedMs;
    public final long sizeBytes;

    public VideoItem(long id, Uri uri, String title, String album,
                     long durationMs, long dateAddedMs, long sizeBytes) {
        this.id = id;
        this.uri = uri;
        this.title = title;
        this.album = album;
        this.durationMs = durationMs;
        this.dateAddedMs = dateAddedMs;
        this.sizeBytes = sizeBytes;
    }
}
