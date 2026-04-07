package com.example.ebda;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;

/**
 * Foreground service that keeps a persistent notification to show the user
 * that prayer-time silent mode is active. The actual silent/normal mode switching
 * is now handled by PrayerAlarmReceiver via AlarmManager (not polling).
 *
 * This service's main responsibilities:
 * 1. Show persistent notification
 * 2. Schedule all alarms on creation
 * 3. Enqueue WorkManager safety net
 * 4. Reschedule alarms if user swipes the app away (onTaskRemoved)
 */
public class PrayerForegroundService extends Service {

    private static final String TAG = "PrayerForegroundService";
    private static final int NOTIFICATION_ID = 12345678;
    private static final String CHANNEL_ID = "PrayerChannel";
    private static final CharSequence CHANNEL_NAME = "PrayerChannel";

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "Service created");

        // Create notification channel
        createNotificationChannel();

        // Required: call startForeground immediately (Android 12+)
        Notification notification = createNotification("Prayer time silent mode activated!");
        startForeground(NOTIFICATION_ID, notification);

        // Schedule all prayer alarms
        PrayerAlarmScheduler.scheduleAllAlarms(this);

        // Enqueue WorkManager safety net
        PrayerRescheduleWorker.enqueue(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "onStartCommand called");
        // Re-schedule alarms each time the service is started
        PrayerAlarmScheduler.scheduleAllAlarms(this);
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.d(TAG, "Service destroyed");
        // Note: We do NOT cancel alarms here. The AlarmReceiver and WorkManager
        // will continue to work even if the service is destroyed.
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
        Log.d(TAG, "Task removed (user swiped app away) — rescheduling alarms");

        // Re-schedule all alarms to make sure they survive
        PrayerAlarmScheduler.scheduleAllAlarms(this);

        // Re-enqueue WorkManager safety net
        PrayerRescheduleWorker.enqueue(this);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Prayer time notifications");
            channel.setShowBadge(false);
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.createNotificationChannel(channel);
        }
    }

    private Notification createNotification(String message) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Prayer Times")
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true);

        return builder.build();
    }
}
