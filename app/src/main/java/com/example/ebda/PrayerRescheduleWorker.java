package com.example.ebda;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

/**
 * WorkManager-based safety net that runs every ~15 minutes.
 * If AlarmManager alarms were lost (due to OEM battery optimization, force-stop, etc.),
 * this worker re-schedules them. This is the key to surviving aggressive OEM app killers.
 *
 * WorkManager is more resilient than AlarmManager alone because Android's JobScheduler
 * (which backs WorkManager) is treated as a system-level component that OEMs are less
 * likely to kill.
 */
public class PrayerRescheduleWorker extends Worker {

    private static final String TAG = "PrayerRescheduleWorker";
    public static final String WORK_NAME = "PrayerRescheduleWork";

    public PrayerRescheduleWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "WorkManager safety net triggered — re-scheduling all alarms");
        try {
            PrayerAlarmScheduler.scheduleAllAlarms(getApplicationContext());
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "Error in reschedule worker", e);
            return Result.retry();
        }
    }

    /**
     * Enqueue the periodic work. Call this from:
     * - EditNamajActivity (after saving prayer times)
     * - BootCompletedReceiver (on device boot)
     * - PrayerForegroundService (on service create)
     */
    public static void enqueue(Context context) {
        PeriodicWorkRequest workRequest = new PeriodicWorkRequest.Builder(
                PrayerRescheduleWorker.class,
                15, TimeUnit.MINUTES   // Minimum periodic interval for WorkManager
        ).build();

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,  // Don't replace if already enqueued
                workRequest
        );

        Log.d(TAG, "Periodic reschedule work enqueued");
    }
}
