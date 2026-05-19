package com.example.ebda;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.PowerManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;

/**
 * BroadcastReceiver triggered by AlarmManager at exact prayer start/end times.
 * Handles setting the phone to silent mode at prayer start and back to normal at prayer end.
 * Also handles the 5-minute warning notification and midnight rescheduling.
 *
 * IMPORTANT: Before acting, this receiver verifies the prayer is still active in
 * SharedPreferences. This prevents stale alarms from affecting the phone if the user
 * deleted or deactivated a prayer after the alarm was scheduled.
 */
public class PrayerAlarmReceiver extends BroadcastReceiver {

    private static final String TAG = "PrayerAlarmReceiver";

    public static final String ACTION_SILENT = "com.example.ebda.ACTION_SILENT";
    public static final String ACTION_NORMAL = "com.example.ebda.ACTION_NORMAL";
    public static final String ACTION_WARNING = "com.example.ebda.ACTION_WARNING";
    public static final String ACTION_RESCHEDULE = "com.example.ebda.ACTION_RESCHEDULE";

    private static final String WARNING_CHANNEL_ID = "PrayerWarningChannel";
    private static final int WARNING_NOTIFICATION_BASE_ID = 87654321;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;

        String action = intent.getAction();
        String prayerName = intent.getStringExtra("prayer_name");

        Log.d(TAG, "Alarm received: action=" + action + ", prayer=" + prayerName);

        // Acquire a WakeLock to ensure the work completes even if device is going to sleep
        PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "ebda:PrayerAlarmWakeLock"
        );
        wakeLock.acquire(5000); // 5 seconds max

        try {
            switch (action) {
                case ACTION_SILENT:
                    // Verify prayer is still active before silencing
                    if (isPrayerStillActive(context, prayerName)) {
                        setSilentMode(context, prayerName);
                    } else {
                        Log.d(TAG, prayerName + ": alarm fired but prayer is no longer active, ignoring");
                    }
                    break;
                case ACTION_NORMAL:
                    // Always allow restoring normal mode (even if prayer was deleted)
                    // But use the smart restore that checks if any OTHER prayer needs silence
                    PrayerAlarmScheduler.restoreNormalModeIfNeeded(context);
                    break;
                case ACTION_WARNING:
                    // Verify prayer is still active before showing warning
                    if (isPrayerStillActive(context, prayerName)) {
                        showWarningNotification(context, prayerName);
                    } else {
                        Log.d(TAG, prayerName + ": warning alarm fired but prayer is no longer active, ignoring");
                    }
                    break;
                case ACTION_RESCHEDULE:
                    // Midnight reschedule — set up all alarms for the new day
                    Log.d(TAG, "Midnight reschedule triggered");
                    PrayerAlarmScheduler.scheduleAllAlarms(context);
                    break;
            }
        } finally {
            if (wakeLock.isHeld()) {
                wakeLock.release();
            }
        }
    }

    /**
     * Check if a prayer is still active and not deactivated in SharedPreferences.
     * This prevents stale alarms from acting after user deletes or deactivates a prayer.
     */
    private boolean isPrayerStillActive(Context context, String prayerName) {
        if (prayerName == null || prayerName.isEmpty()) return false;

        SharedPreferences prefs = context.getSharedPreferences("NamajPreferences", Context.MODE_PRIVATE);
        String startTime = prefs.getString("startTime_" + prayerName, "");
        String finishTime = prefs.getString("finishTime_" + prayerName, "");
        boolean isActive = prefs.getBoolean("active_" + prayerName, false);
        boolean isDeactivated = prefs.getBoolean("deactivate_" + prayerName, true);

        return !startTime.isEmpty() && !finishTime.isEmpty() && isActive && !isDeactivated;
    }

    private void setSilentMode(Context context, String prayerName) {
        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);

        // Check DND policy access
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!notificationManager.isNotificationPolicyAccessGranted()) {
                Log.w(TAG, "DND policy access not granted, cannot set silent mode");
                return;
            }
        }

        AudioManager audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        audioManager.setRingerMode(AudioManager.RINGER_MODE_SILENT);
        Log.d(TAG, prayerName + ": device set to SILENT mode");
    }

    private void showWarningNotification(Context context, String prayerName) {
        // Create notification channel if needed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    WARNING_CHANNEL_ID,
                    "Prayer Warning Channel",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Prayer time warning notifications");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 500, 250, 500});
            channel.setShowBadge(true);
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }

        // Calculate the actual remaining minutes dynamically.
        // Android Doze mode can delay alarms slightly, so "5 minutes" might fire at 3-4 min.
        // Reading the real start time gives the user accurate information.
        String minutesText = "a few";
        try {
            SharedPreferences prefs = context.getSharedPreferences("NamajPreferences", Context.MODE_PRIVATE);
            String startTimeStr = prefs.getString("startTime_" + prayerName, "");
            if (!startTimeStr.isEmpty()) {
                String[] parts = startTimeStr.split(":");
                if (parts.length == 2) {
                    int hour = Integer.parseInt(parts[0]);
                    int minute = Integer.parseInt(parts[1]);
                    java.util.Calendar startCal = java.util.Calendar.getInstance();
                    startCal.set(java.util.Calendar.HOUR_OF_DAY, hour);
                    startCal.set(java.util.Calendar.MINUTE, minute);
                    startCal.set(java.util.Calendar.SECOND, 0);
                    startCal.set(java.util.Calendar.MILLISECOND, 0);
                    long diffMs = startCal.getTimeInMillis() - System.currentTimeMillis();
                    long diffMinutes = diffMs / 60000;
                    if (diffMinutes > 0) {
                        minutesText = diffMinutes + " minute" + (diffMinutes == 1 ? "" : "s");
                    } else {
                        minutesText = "less than a minute";
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error calculating remaining minutes", e);
        }

        Intent notificationIntent = new Intent(context, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, WARNING_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(prayerName + " Prayer Time Warning")
                .setContentText("Your phone will go silent in " + minutesText + ". Tap to open the app.")
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setVibrate(new long[]{0, 500, 250, 500});

        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        notificationManager.notify(WARNING_NOTIFICATION_BASE_ID + prayerName.hashCode(), builder.build());

        Log.d(TAG, prayerName + ": warning notification shown (" + minutesText + " remaining)");
    }
}
