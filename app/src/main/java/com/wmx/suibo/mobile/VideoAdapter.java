package com.wmx.suibo.mobile;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Two-column gallery adapter. All thumbnails load asynchronously. */
public final class VideoAdapter extends BaseAdapter {
    public interface OnVideoClickListener {
        void onVideoClick(VideoItem item);
    }

    public interface OnFavoriteClickListener {
        void onFavoriteClick(VideoItem item);
    }

    public interface OnRecentRemoveClickListener {
        void onRecentRemoveClick(VideoItem item);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final ThumbnailLoader thumbnails;
    private final OnVideoClickListener onVideoClick;
    private final OnFavoriteClickListener onFavoriteClick;
    private final OnRecentRemoveClickListener onRecentRemoveClick;
    private final List<VideoItem> items = new ArrayList<>();
    private boolean recentMode = false;
    private RecentPlayback recentHistory = RecentPlayback.empty();
    private final SimpleDateFormat monthDayFormat =
            new SimpleDateFormat("MM月dd日", Locale.CHINA);
    private final SimpleDateFormat fullDateFormat =
            new SimpleDateFormat("yyyy年MM月dd日", Locale.CHINA);

    public VideoAdapter(Context context, ThumbnailLoader thumbnails,
                        OnVideoClickListener onVideoClick,
                        OnFavoriteClickListener onFavoriteClick,
                        OnRecentRemoveClickListener onRecentRemoveClick) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.thumbnails = thumbnails;
        this.onVideoClick = onVideoClick;
        this.onFavoriteClick = onFavoriteClick;
        this.onRecentRemoveClick = onRecentRemoveClick;
    }

    /** Recent cards show when they were last played and expose a per-row remove button. */
    public void setRecentMode(boolean enabled) {
        recentMode = enabled;
        recentHistory = enabled ? RecentPlaybackStore.load(context) : RecentPlayback.empty();
    }

    public void submit(List<VideoItem> nextItems) {
        items.clear();
        items.addAll(nextItems);
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public VideoItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return items.get(position).id;
    }

    @Override
    public boolean hasStableIds() {
        return true;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_video, parent, false);
            holder = new ViewHolder();
            holder.thumb = convertView.findViewById(R.id.thumbImage);
            holder.duration = convertView.findViewById(R.id.thumbDuration);
            holder.title = convertView.findViewById(R.id.videoTitle);
            holder.meta = convertView.findViewById(R.id.videoMeta);
            holder.favorite = convertView.findViewById(R.id.favoriteButton);
            holder.recentRemove = convertView.findViewById(R.id.recentRemoveButton);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }
        VideoItem item = getItem(position);
        holder.title.setText(item.title);
        holder.duration.setText(item.durationMs > 0L
                ? TimeUtils.formatDuration(item.durationMs)
                : context.getString(R.string.video_duration_unknown));
        if (recentMode) {
            holder.meta.setText(item.album + " · " + RecentPlayback.formatPlayedAt(
                    recentHistory.lastPlayedAt(item.id), System.currentTimeMillis()));
        } else {
            holder.meta.setText(item.album + " · " + formatDate(item.dateAddedMs));
        }
        holder.recentRemove.setVisibility(recentMode ? View.VISIBLE : View.GONE);
        if (recentMode) {
            holder.recentRemove.setContentDescription(context.getString(
                    R.string.recent_remove_item, item.title));
            holder.recentRemove.setOnClickListener(v -> {
                if (onRecentRemoveClick != null) onRecentRemoveClick.onRecentRemoveClick(item);
            });
        } else {
            holder.recentRemove.setOnClickListener(null);
        }
        thumbnails.load(item, holder.thumb);
        boolean favorite = FavoriteStore.isFavorite(context, item.id);
        holder.favorite.setSelected(favorite);
        holder.favorite.setImageResource(favorite
                ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
        holder.favorite.setColorFilter(context.getColor(favorite
                ? R.color.coral : R.color.text_primary));
        holder.favorite.setContentDescription(context.getString(favorite
                ? R.string.favorite_remove : R.string.favorite_add));
        holder.favorite.setOnClickListener(v -> onFavoriteClick.onFavoriteClick(item));
        // A clickable favorite control can keep GridView from reporting item taps.
        // Handle the card itself so the rest of the tile always opens the video.
        convertView.setOnClickListener(v -> onVideoClick.onVideoClick(item));
        return convertView;
    }

    private String formatDate(long millis) {
        if (millis <= 0L) return "相册视频";
        Date date = new Date(millis);
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTime(date);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)) {
            return monthDayFormat.format(date);
        }
        return fullDateFormatter().format(date);
    }

    private SimpleDateFormat fullDateFormatter() {
        return fullDateFormat;
    }

    private static final class ViewHolder {
        ImageView thumb;
        TextView duration;
        TextView title;
        TextView meta;
        ImageButton favorite;
        ImageButton recentRemove;
    }
}
