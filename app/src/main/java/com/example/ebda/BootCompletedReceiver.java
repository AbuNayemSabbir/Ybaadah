package com.example.ebda;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.core.content.ContextCompat;

/**
 * Receiver that fires after device boot to restart the prayer alarm system.
 * Schedules all prayer alarms and starts the foreground service.
 */
public class BootCompletedReceiver extends BroadcastReceiver {

    private static final String TAG = "BootCompletedReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && intent.getAction() != null &&
                intent.getAction().equals(Intent.ACTION_BOOT_COMPLETED)) {
            Log.d(TAG, "Boot completed — scheduling prayer alarms and starting service");

            // Schedule all prayer alarms immediately
            PrayerAlarmScheduler.scheduleAllAlarms(context);

            // Enqueue WorkManager safety net
            PrayerRescheduleWorker.enqueue(context);

            // Start the foreground service for persistent notification
            Intent serviceIntent = new Intent(context, PrayerForegroundService.class);
            ContextCompat.startForegroundService(context, serviceIntent);
        }
    }
}
