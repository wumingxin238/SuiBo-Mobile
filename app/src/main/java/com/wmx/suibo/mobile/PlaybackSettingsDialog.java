package com.wmx.suibo.mobile;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.Window;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The gallery keeps a deliberately small sheet for exit behavior only. The player
 * opens the complete sheet with speed, queue mode, scaling and orientation.
 */
public final class PlaybackSettingsDialog {
    private PlaybackSettingsDialog() {}

    public static void show(final Activity activity, final PlaybackManager manager,
                            final Runnable onChanged) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_playback_settings);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnShowListener(ignored -> {
            Window window = dialog.getWindow();
            if (window == null) return;
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            float density = metrics.density;
            int width = Math.min((int) (metrics.widthPixels * 0.94f), (int) (620 * density));
            window.setLayout(width, (int) (metrics.heightPixels * 0.90f));
        });
        ((ImageButton) dialog.findViewById(R.id.settingsClose)).setOnClickListener(v -> dialog.dismiss());

        LinearLayout speedRow = dialog.findViewById(R.id.speedOptions);
        final float currentSpeed = manager.getPlaybackSpeed();
        for (final float speed : PlaybackPreferences.SPEEDS) {
            addOption(activity, speedRow,
                    PlaybackPreferences.formatSpeed(speed),
                    Math.abs(speed - currentSpeed) < 0.001f,
                    v -> {
                        boolean applied = manager.setPlaybackSpeed(speed);
                        if (!applied) {
                            Toast.makeText(activity, R.string.player_speed_unsupported,
                                    Toast.LENGTH_LONG).show();
                        }
                        if (onChanged != null) onChanged.run();
                        dialog.dismiss();
                    });
        }

        LinearLayout modeRow = dialog.findViewById(R.id.modeOptions);
        PlaybackMode[] modes = {PlaybackMode.LOOP_ALL, PlaybackMode.LOOP_ONE,
                PlaybackMode.SHUFFLE, PlaybackMode.SEQUENTIAL};
        int[] modeLabels = {R.string.settings_mode_loop_all_title,
                R.string.settings_mode_loop_one_title,
                R.string.settings_mode_shuffle_title,
                R.string.settings_mode_sequential_title};
        for (int i = 0; i < modes.length; i++) {
            final PlaybackMode chosen = modes[i];
            addOption(activity, modeRow, activity.getString(modeLabels[i]),
                    manager.getMode() == chosen, v -> {
                        manager.setMode(chosen);
                        if (onChanged != null) onChanged.run();
                        dialog.dismiss();
                    });
        }

        LinearLayout scaleRow = dialog.findViewById(R.id.scaleOptions);
        final PlaybackPreferences.VideoScaleMode currentScale =
                PlaybackPreferences.getScaleMode(activity);
        PlaybackPreferences.VideoScaleMode[] scales = PlaybackPreferences.VideoScaleMode.values();
        int[] scaleLabels = {R.string.scale_fit, R.string.scale_crop, R.string.scale_stretch};
        for (int i = 0; i < scales.length; i++) {
            final PlaybackPreferences.VideoScaleMode chosen = scales[i];
            addOption(activity, scaleRow, activity.getString(scaleLabels[i]),
                    currentScale == chosen, v -> {
                        PlaybackPreferences.setScaleMode(activity, chosen);
                        if (onChanged != null) onChanged.run();
                        dialog.dismiss();
                    });
        }

        LinearLayout orientationRow = dialog.findViewById(R.id.orientationOptions);
        final PlaybackPreferences.OrientationMode currentOrientation =
                PlaybackPreferences.getOrientation(activity);
        PlaybackPreferences.OrientationMode[] orientations =
                PlaybackPreferences.OrientationMode.values();
        int[] orientationLabels = {R.string.orientation_auto,
                R.string.orientation_landscape, R.string.orientation_portrait};
        for (int i = 0; i < orientations.length; i++) {
            final PlaybackPreferences.OrientationMode chosen = orientations[i];
            addOption(activity, orientationRow, activity.getString(orientationLabels[i]),
                    currentOrientation == chosen, v -> {
                        PlaybackPreferences.setOrientation(activity, chosen);
                        if (onChanged != null) onChanged.run();
                        dialog.dismiss();
                    });
        }

        dialog.show();
    }

    /** Gallery settings are intentionally slim: only the exit behavior is shown. */
    public static void showExitOnly(final Activity activity, final Runnable onChanged) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_exit_settings);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnShowListener(ignored -> {
            Window window = dialog.getWindow();
            if (window == null) return;
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
            float density = metrics.density;
            int width = Math.min((int) (metrics.widthPixels * 0.94f), (int) (620 * density));
            window.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        });
        ((ImageButton) dialog.findViewById(R.id.settingsClose))
                .setOnClickListener(v -> dialog.dismiss());
        bindExitOptions(activity, dialog.findViewById(R.id.exitOptions), onChanged,
                dialog::dismiss);
        dialog.show();
    }

    private static void bindExitOptions(final Activity activity, LinearLayout exitRow,
                                        final Runnable onChanged, final Runnable afterChoice) {
        final PlaybackPreferences.ExitBehavior currentExit =
                PlaybackPreferences.getExitBehavior(activity);
        PlaybackPreferences.ExitBehavior[] exits = PlaybackPreferences.ExitBehavior.values();
        int[] exitLabels = {R.string.exit_mini, R.string.exit_direct};
        for (int i = 0; i < exits.length; i++) {
            final PlaybackPreferences.ExitBehavior chosen = exits[i];
            addOption(activity, exitRow, activity.getString(exitLabels[i]),
                    currentExit == chosen, v -> {
                        PlaybackPreferences.setExitBehavior(activity, chosen);
                        if (onChanged != null) onChanged.run();
                        if (afterChoice != null) afterChoice.run();
                    });
        }
    }

    private static void addOption(Activity activity, LinearLayout row, String label,
                                  boolean selected, android.view.View.OnClickListener onClick) {
        float density = activity.getResources().getDisplayMetrics().density;
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextSize(13f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setIncludeFontPadding(false);
        chip.setSelected(selected);
        chip.setBackgroundResource(R.drawable.bg_chip_option);
        chip.setTextColor(activity.getColorStateList(R.color.option_text));
        int horizontalPadding = Math.round(4 * density);
        chip.setPadding(horizontalPadding, 0, horizontalPadding, 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, Math.round(42 * density), 1f);
        params.rightMargin = Math.round(3 * density);
        chip.setLayoutParams(params);
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(onClick);
        row.addView(chip);
    }
}
