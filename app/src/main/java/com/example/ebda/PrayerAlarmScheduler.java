package com.example.ebda;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

import java.util.Calendar;

/**
 * Utility class that schedules exact alarms for prayer start/end times
 * using AlarmManager.setExactAndAllowWhileIdle(). This replaces the old
 * Handler-based polling approach for much better reliability and battery life.
 */
public class PrayerAlarmScheduler {

    private static final String TAG = "PrayerAlarmScheduler";
    public static final String[] PRAYER_NAMES = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha", "Jummah"};

    // Request code ranges — each prayer gets a block of codes to avoid collisions
    // prayer index * 10 + offset:
    //   +0 = silent alarm, +1 = normal alarm, +2 = warning alarm
    private static final int CODE_SILENT_OFFSET = 0;
    private static final int CODE_NORMAL_OFFSET = 1;
    private static final int CODE_WARNING_OFFSET = 2;

    // Midnight rescheduler alarm code
    private static final int CODE_MIDNIGHT_RESCHEDULE = 100;

    /**
     * Schedule alarms for all active prayers. Call this after saving prayer times,
     * on boot, and from the WorkManager safety net.
     */
    public static void scheduleAllAlarms(Context context) {
        Log.d(TAG, "Scheduling all prayer alarms...");

        SharedPreferences prefs = context.getSharedPreferences("NamajPreferences", Context.MODE_PRIVATE);

        for (int i = 0; i < PRAYER_NAMES.length; i++) {
            String prayer = PRAYER_NAMES[i];
            schedulePrayerAlarms(context, prefs, prayer, i);
        }

        // Schedule midnight rescheduler to set up next day's alarms
        scheduleMidnightReschedule(context);

        // CRITICAL: After scheduling, check if phone should be unmuted.
        // The WorkManager runs this every ~15 min. If a normal (unmute) alarm was
        // cancelled by a previous WorkManager run while the device was in Doze
        // (before it could fire), the phone would be stuck silent forever.
        // This call acts as a safety net — if no prayer is currently active
        // but the phone is silent, it unmutes immediately.
        restoreNormalModeIfNeeded(context);
    }

    /**
     * Cancel all alarms for a specific prayer and immediately restore normal mode
     * if the phone is currently silenced and no other prayer needs it silent.
     * Call this when a prayer is deleted or deactivated.
     */
    public static void cancelAndRestoreForPrayer(Context context, String prayerName) {
        int index = getPrayerIndex(prayerName);
        if (index >= 0) {
            cancelPrayerAlarms(context, index);
        }
        // After cancelling, restore normal mode if no other prayer is currently active
        restoreNormalModeIfNeeded(context);
    }

    /**
     * Schedule silent + normal + warning alarms for a single prayer.
     */
    private static void schedulePrayerAlarms(Context context, SharedPreferences prefs, String prayer, int index) {
        String startTime = prefs.getString("startTime_" + prayer, "");
        String finishTime = prefs.getString("finishTime_" + prayer, "");
        boolean isActive = prefs.getBoolean("active_" + prayer, true);
        boolean isDeactivated = prefs.getBoolean("deactivate_" + prayer, false);

        // Cancel existing alarms for this prayer first
        cancelPrayerAlarms(context, index);

        // Skip if prayer is not active, deactivated, or has no times
        if (startTime.isEmpty() || finishTime.isEmpty() || !isActive || isDeactivated) {
            Log.d(TAG, prayer + ": skipped (inactive or no times)");
            return;
        }

        // Skip Jummah if not Friday
        if (prayer.equals("Jummah")) {
            Calendar now = Calendar.getInstance();
            if (now.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY) {
                Log.d(TAG, "Jummah: skipped (not Friday)");
                return;
            }
        }

        // On Friday, skip Dhuhr if Jummah is configured and active.
        // Jummah IS the Friday Dhuhr — scheduling both causes unmute to fail
        // because restoreNormalModeIfNeeded sees Dhuhr still in window after Jummah ends.
        if (prayer.equals("Dhuhr")) {
            Calendar now = Calendar.getInstance();
            if (now.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY && isJummahActiveToday(prefs)) {
                Log.d(TAG, "Dhuhr: skipped on Friday (Jummah is the Friday prayer)");
                return;
            }
        }

        // Parse times and schedule
        Calendar startCal = parseTimeToCalendar(startTime);
        Calendar finishCal = parseTimeToCalendar(finishTime);

        if (startCal == null || finishCal == null) {
            Log.e(TAG, prayer + ": failed to parse times (start=" + startTime + ", finish=" + finishTime + ")");
            return;
        }

        Calendar now = Calendar.getInstance();

        // Check if we are currently INSIDE a prayer window (between start and finish)
        if (now.after(startCal) && now.before(finishCal)) {
            // We are inside the prayer window — phone should already be silent
            // Schedule only the finish alarm to restore normal mode
            scheduleAlarm(context, finishCal, PrayerAlarmReceiver.ACTION_NORMAL, prayer, index * 10 + CODE_NORMAL_OFFSET);
            Log.d(TAG, prayer + ": currently in prayer window, scheduled normal alarm at " + finishTime);
            return;
        }

        // If start time is in the future, schedule silent alarm and warning
        if (now.before(startCal)) {
            scheduleAlarm(context, startCal, PrayerAlarmReceiver.ACTION_SILENT, prayer, index * 10 + CODE_SILENT_OFFSET);
            scheduleAlarm(context, finishCal, PrayerAlarmReceiver.ACTION_NORMAL, prayer, index * 10 + CODE_NORMAL_OFFSET);

            // Schedule warning 5 minutes before start (if enabled)
            SharedPreferences appPrefs = context.getSharedPreferences("AppPreferences", Context.MODE_PRIVATE);
            boolean warningsEnabled = appPrefs.getBoolean("warningNotificationsEnabled", true);
            if (warningsEnabled) {
                Calendar warningCal = (Calendar) startCal.clone();
                warningCal.add(Calendar.MINUTE, -5);
                if (warningCal.after(now)) {
                    scheduleAlarm(context, warningCal, PrayerAlarmReceiver.ACTION_WARNING, prayer, index * 10 + CODE_WARNING_OFFSET);
                }
            }

            Log.d(TAG, prayer + ": scheduled silent at " + startTime + ", normal at " + finishTime);
        } else {
            // Both start and finish are in the past — skip (will be rescheduled at midnight)
            Log.d(TAG, prayer + ": already passed today, will reschedule at midnight");
        }
    }

    /**
     * Check if ANY prayer currently needs the phone to be silent.
     * If none do, restore normal ringer mode immediately.
     * This is critical when a prayer is deleted/deactivated while phone is silent.
     */
    public static void restoreNormalModeIfNeeded(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("NamajPreferences", Context.MODE_PRIVATE);
        Calendar now = Calendar.getInstance();

        // Check if any active prayer is currently in its silent window
        for (String prayer : PRAYER_NAMES) {
            String startTime = prefs.getString("startTime_" + prayer, "");
            String finishTime = prefs.getString("finishTime_" + prayer, "");
            boolean isActive = prefs.getBoolean("active_" + prayer, true);
            boolean isDeactivated = prefs.getBoolean("deactivate_" + prayer, false);

            if (startTime.isEmpty() || finishTime.isEmpty() || !isActive || isDeactivated) {
                continue;
            }

            // Skip Jummah if not Friday
            if (prayer.equals("Jummah") && now.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY) {
                continue;
            }

            // On Friday, skip Dhuhr if Jummah is active — same logic as scheduling.
            // Without this, restoreNormalModeIfNeeded keeps phone silent after Jummah ends
            // because it still sees Dhuhr window as active.
            if (prayer.equals("Dhuhr") && now.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY && isJummahActiveToday(prefs)) {
                continue;
            }

            Calendar startCal = parseTimeToCalendar(startTime);
            Calendar finishCal = parseTimeToCalendar(finishTime);

            if (startCal != null && finishCal != null) {
                if (now.after(startCal) && now.before(finishCal)) {
                    // At least one prayer is currently active — phone should stay silent
                    Log.d(TAG, "Phone should stay silent: " + prayer + " is currently active");
                    return;
                }
            }
        }

        // No prayer is currently in its silent window — restore normal mode
        AudioManager audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null && audioManager.getRingerMode() == AudioManager.RINGER_MODE_SILENT) {
            // Verify DND policy access before changing ringer mode
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                    return; // Can't change mode without permission
                }
            }
            audioManager.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            Log.d(TAG, "No active prayer — restored normal ringer mode");
        }
    }

    /**
     * Returns true if Jummah is configured, active, and not deactivated.
     * Used to decide whether to skip Dhuhr on Fridays.
     */
    private static boolean isJummahActiveToday(SharedPreferences prefs) {
        String jummahStart = prefs.getString("startTime_Jummah", "");
        String jummahFinish = prefs.getString("finishTime_Jummah", "");
        boolean jummahActive = prefs.getBoolean("active_Jummah", false);
        // FIXED: was defaulting to true (meaning "deactivated") which broke the Friday Dhuhr skip.
        // Must match the same default used in schedulePrayerAlarms (false = not deactivated = active).
        boolean jummahDeactivated = prefs.getBoolean("deactivate_Jummah", false);
        return !jummahStart.isEmpty() && !jummahFinish.isEmpty() && jummahActive && !jummahDeactivated;
    }

    /**
     * Get the index of a prayer name in the PRAYER_NAMES array.
     */
    private static int getPrayerIndex(String prayerName) {
        for (int i = 0; i < PRAYER_NAMES.length; i++) {
            if (PRAYER_NAMES[i].equals(prayerName)) return i;
        }
        return -1;
    }

    /**
     * Parse "HH:mm" time string into a Calendar for today.
     */
    private static Calendar parseTimeToCalendar(String time) {
        try {
            String[] parts = time.split(":");
            if (parts.length != 2) return null;

            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);

            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);

            return cal;
        } catch (NumberFormatException e) {
            Log.e(TAG, "Failed to parse time: " + time, e);
            return null;
        }
    }

    /**
     * Schedule a single exact alarm.
     */
    private static void scheduleAlarm(Context context, Calendar triggerTime, String action, String prayerName, int requestCode) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, PrayerAlarmReceiver.class);
        intent.setAction(action);
        intent.putExtra("prayer_name", prayerName);

        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        // Use setExactAndAllowWhileIdle for Doze mode compatibility
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerTime.getTimeInMillis(),
                    pendingIntent
            );
        } else {
            alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    triggerTime.getTimeInMillis(),
                    pendingIntent
            );
        }
    }

    /**
     * Cancel all alarms for a specific prayer.
     * IMPORTANT: Must use the SAME action strings that were used during scheduling,
     * otherwise PendingIntent won't match and cancel will silently fail.
     */
    private static void cancelPrayerAlarms(Context context, int index) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        // Each alarm was scheduled with a specific action — must cancel with the same action
        String[] actions = {
                PrayerAlarmReceiver.ACTION_SILENT,
                PrayerAlarmReceiver.ACTION_NORMAL,
                PrayerAlarmReceiver.ACTION_WARNING
        };
        int[] offsets = {CODE_SILENT_OFFSET, CODE_NORMAL_OFFSET, CODE_WARNING_OFFSET};

        for (int i = 0; i < actions.length; i++) {
            Intent intent = new Intent(context, PrayerAlarmReceiver.class);
            intent.setAction(actions[i]);
            // Use FLAG_NO_CREATE: only returns existing PendingIntent, doesn't create a new one
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context, index * 10 + offsets[i], intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
            );
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent);
                pendingIntent.cancel();
                Log.d(TAG, "Cancelled alarm: index=" + index + ", action=" + actions[i]);
            }
        }
    }

    /**
     * Cancel ALL prayer alarms (all prayers).
     */
    public static void cancelAllAlarms(Context context) {
        for (int i = 0; i < PRAYER_NAMES.length; i++) {
            cancelPrayerAlarms(context, i);
        }
        // Also cancel midnight rescheduler
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager != null) {
            Intent intent = new Intent(context, PrayerAlarmReceiver.class);
            intent.setAction(PrayerAlarmReceiver.ACTION_RESCHEDULE);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context, CODE_MIDNIGHT_RESCHEDULE, intent,
                    PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
            );
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent);
                pendingIntent.cancel();
            }
        }
        Log.d(TAG, "All alarms cancelled");
    }

    /**
     * Schedule a midnight alarm that triggers rescheduling of all prayers for the next day.
     */
    private static void scheduleMidnightReschedule(Context context) {
        Calendar midnight = Calendar.getInstance();
        midnight.add(Calendar.DAY_OF_MONTH, 1);
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 30); // 30 seconds past midnight to avoid edge cases
        midnight.set(Calendar.MILLISECOND, 0);

        scheduleAlarm(context, midnight, PrayerAlarmReceiver.ACTION_RESCHEDULE, "", CODE_MIDNIGHT_RESCHEDULE);
        Log.d(TAG, "Midnight reschedule alarm set for " + midnight.getTime());
    }
}
