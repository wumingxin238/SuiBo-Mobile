package com.wmx.suibo.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;

import java.util.Date;

/**
 * Observes phone battery and the current time for the full-screen player.
 * Registration is limited to onResume..onPause.
 */
public class PlayerStatusMonitor {
    public interface Callback {
        void onStatusChanged();
    }

    private final Context context;
    private final Callback callback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean started = false;
    private boolean batteryReceiverRegistered = false;
    private int phonePercent = -1;
    private boolean phoneCharging = false;
    private String clockText = "";

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!started) return;
            readBattery(intent);
            notifyChanged();
        }
    };

    private final Runnable timeTicker = new Runnable() {
        @Override
        public void run() {
            refreshClock();
            notifyChanged();
            scheduleTimeTick();
        }
    };

    public PlayerStatusMonitor(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
    }

    public void start() {
        if (started) return;
        started = true;
        IntentFilter batteryFilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        readBattery(context.registerReceiver(null, batteryFilter));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(batteryReceiver, batteryFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(batteryReceiver, batteryFilter);
        }
        batteryReceiverRegistered = true;
        refreshClock();
        scheduleTimeTick();
        notifyChanged();
    }

    public void stop() {
        if (!started) return;
        started = false;
        handler.removeCallbacksAndMessages(null);
        if (batteryReceiverRegistered) {
            try {
                context.unregisterReceiver(batteryReceiver);
            } catch (IllegalArgumentException ignored) {
                // Already unregistered by the system.
            }
            batteryReceiverRegistered = false;
        }
    }

    public String phoneText() {
        if (phonePercent < 0) return context.getString(R.string.status_phone_unknown);
        return context.getString(
                phoneCharging ? R.string.status_phone_charging : R.string.status_phone_percent,
                phonePercent);
    }

    public String clockText() {
        return clockText;
    }

    private void readBattery(Intent intent) {
        int percent = -1;
        boolean charging = false;
        if (intent != null) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            percent = PlayerStatusFormat.phonePercent(level, scale);
            charging = PlayerStatusFormat.isCharging(
                    intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1));
        }
        phonePercent = percent;
        phoneCharging = charging;
    }

    private void refreshClock() {
        clockText = DateFormat.getTimeFormat(context).format(new Date());
    }

    private void scheduleTimeTick() {
        handler.removeCallbacks(timeTicker);
        long delay = 60_000L - (System.currentTimeMillis() % 60_000L) + 50L;
        handler.postDelayed(timeTicker, delay);
    }

    private void notifyChanged() {
        if (started && callback != null) callback.onStatusChanged();
    }
}
