package com.example.ebda;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.lang.reflect.Field;
import java.util.Calendar;
import java.util.Locale;
import java.util.Objects;

public class EditNamajActivity extends AppCompatActivity {

    private SharedPreferences namajPreferences;
    private static final int NUMBER_OF_CARDS = 6;
    private static final int NOTIFICATION_PERMISSION_CODE = 123;
    private ActivityResultLauncher<String> requestPermissionLauncher;

    private String fajrTitle, dhuhrTitle, asrTitle, maghribTitle, ishaTitle, jummahTitle;
    private String fajrStartTime, fajrFinishTime, dhuhrStartTime, dhuhrFinishTime,
            asrStartTime, asrFinishTime, maghribStartTime, maghribFinishTime,
            ishaStartTime, ishaFinishTime, jummahStartTime, jummahFinishTime;
    // Add active status variables for each prayer
    private boolean fajrActive, dhuhrActive, asrActive, maghribActive, ishaActive, jummahActive;

    private EditText startTimeEditText1, finishTimeEditText1;
    private EditText startTimeEditText2, finishTimeEditText2;
    private EditText startTimeEditText3, finishTimeEditText3;
    private EditText startTimeEditText4, finishTimeEditText4;
    private EditText startTimeEditText5, finishTimeEditText5;
    private EditText startTimeEditText6, finishTimeEditText6;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit_namaj);
        Window window = getWindow();
        window.setStatusBarColor(Color.parseColor("#174154"));

        // For light status bar (dark icons) - API 23+
        window.getDecorView().setSystemUiVisibility(0);

        // Initialize permission launcher
        requestPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isGranted -> {
                    if (isGranted) {
                        // Permission granted
                        Toast.makeText(this, "Notification permission granted", Toast.LENGTH_SHORT).show();
                    } else {
                        // Permission denied
                        Toast.makeText(this, "Notification permission is required for proper functioning", Toast.LENGTH_LONG).show();
                    }
                }
        );

        // The EditText views are still accessible with the same IDs
        startTimeEditText1 = findViewById(R.id.startTimeEditText1);
        finishTimeEditText1 = findViewById(R.id.finishTimeEditText1);

        startTimeEditText2 = findViewById(R.id.startTimeEditText2);
        finishTimeEditText2 = findViewById(R.id.finishTimeEditText2);

        startTimeEditText3 = findViewById(R.id.startTimeEditText3);
        finishTimeEditText3 = findViewById(R.id.finishTimeEditText3);

        startTimeEditText4 = findViewById(R.id.startTimeEditText4);
        finishTimeEditText4 = findViewById(R.id.finishTimeEditText4);

        startTimeEditText5 = findViewById(R.id.startTimeEditText5);
        finishTimeEditText5 = findViewById(R.id.finishTimeEditText5);

        startTimeEditText6 = findViewById(R.id.startTimeEditText6);
        finishTimeEditText6 = findViewById(R.id.finishTimeEditText6);

        namajPreferences = getSharedPreferences("NamajPreferences", MODE_PRIVATE);

        // Setup edit cards for each prayer
        setupEditCard("Fajr", R.id.editCard1, R.id.startTimeEditText1, R.id.finishTimeEditText1, R.id.titleTextView1);
        setupEditCard("Dhuhr", R.id.editCard2, R.id.startTimeEditText2, R.id.finishTimeEditText2, R.id.titleTextView2);
        setupEditCard("Asr", R.id.editCard3, R.id.startTimeEditText3, R.id.finishTimeEditText3, R.id.titleTextView3);
        setupEditCard("Maghrib", R.id.editCard4, R.id.startTimeEditText4, R.id.finishTimeEditText4, R.id.titleTextView4);
        setupEditCard("Isha", R.id.editCard5, R.id.startTimeEditText5, R.id.finishTimeEditText5, R.id.titleTextView5);
        setupEditCard("Jummah", R.id.editCard6, R.id.startTimeEditText6, R.id.finishTimeEditText6, R.id.titleTextView6);

        Button saveButton = findViewById(R.id.saveButton);

        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Check if all time fields are properly filled
                if (validateTimeInputs()) {
                    // Check notification permission before saving
                    if (checkAndRequestNotificationPermission()) {
                        // FIRST: Cancel all existing alarms and restore normal mode
                        // This ensures old alarms don't persist when times are changed
                        PrayerAlarmScheduler.cancelAllAlarms(EditNamajActivity.this);
                        PrayerAlarmScheduler.restoreNormalModeIfNeeded(EditNamajActivity.this);

                        // Save the new data
                        saveData();

                        // Schedule new alarms with the updated times
                        PrayerAlarmScheduler.scheduleAllAlarms(EditNamajActivity.this);

                        // Enqueue WorkManager safety net
                        PrayerRescheduleWorker.enqueue(EditNamajActivity.this);

                        // Request battery optimization exemption (first time only)
                        requestBatteryOptimizationExemption();

                        Toast.makeText(EditNamajActivity.this, "Data Saved!", Toast.LENGTH_SHORT).show();
                        goToHomeActivity();
                        startForegroundService();
                    }
                } else {
                    Toast.makeText(EditNamajActivity.this, "Please fill both start and end times for each prayer", Toast.LENGTH_LONG).show();
                }
            }
        });

        // Our Mission functionality moved to footer
    }

    private boolean checkAndRequestNotificationPermission() {
        // For Android 13 (API 33) and above, we need to request POST_NOTIFICATIONS permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {

                // Show explanation if needed
                if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS)) {
                    showNotificationPermissionDialog();
                    return false;
                } else {
                    // Request the permission
                    requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                    return false;
                }
            }
        }
        return true;
    }

    private void showNotificationPermissionDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Notification Permission Required");
        builder.setMessage("This app needs notification permission to show prayer time notifications. Please grant this permission for the app to function properly.");
        builder.setPositiveButton("Grant Permission", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });
        builder.setNegativeButton("Cancel", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                Toast.makeText(EditNamajActivity.this, "Notification permission is required", Toast.LENGTH_LONG).show();
            }
        });
        builder.setCancelable(false);
        builder.show();
    }

    private void startForegroundService() {
        try {
            Intent serviceIntent = new Intent(this, PrayerForegroundService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent);
            } else {
                startService(serviceIntent);
            }
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, "Error starting service: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
    public void goToHomeActivity() {
        Intent intent = new Intent(this, HomeActivity.class);
        startActivity(intent);
    }

    /**
     * Request the user to disable battery optimization for this app.
     * This is crucial for keeping alarms and the service alive on OEM devices.
     */
    @SuppressLint("BatteryLife")
    private void requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                // Only ask once — save a flag
                SharedPreferences prefs = getSharedPreferences("AppPreferences", MODE_PRIVATE);
                boolean alreadyAsked = prefs.getBoolean("battery_optimization_asked", false);
                if (!alreadyAsked) {
                    prefs.edit().putBoolean("battery_optimization_asked", true).apply();
                    try {
                        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        intent.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        }
    }
    
    // Method to setup each edit card
    private void setupEditCard(String prayerName, int cardId, int startTimeEditTextId, int finishTimeEditTextId, int titleTextViewId) {
        // Get references to the views
        RelativeLayout cardView = findViewById(cardId);
        TextView titleTextView = findViewById(titleTextViewId);
        EditText startTimeEditText = findViewById(startTimeEditTextId);
        EditText finishTimeEditText = findViewById(finishTimeEditTextId);

        // Set the title text
        if (titleTextView != null) {
            titleTextView.setText(prayerName + " silent time:");
        }

        // Set up the start time edit text
        if (startTimeEditText != null) {
            // Get the saved start time or use a default value
            String startTimeKey = "startTime_" + prayerName;
            String savedStartTime = namajPreferences.getString(startTimeKey, "");
            
            // Convert to 12-hour format for display if it's in 24-hour format
            if (!savedStartTime.isEmpty() && !savedStartTime.contains("AM") && !savedStartTime.contains("PM")) {
                String displayTime = convertTo12HourFormat(savedStartTime);
                startTimeEditText.setText(displayTime);
                startTimeEditText.setTag(savedStartTime); // Store original 24-hour format
            } else {
                startTimeEditText.setText(savedStartTime);
            }

            // Set up the click listener to show the time picker dialog
            startTimeEditText.setOnClickListener(v -> showTimePickerDialog(startTimeEditText));
        }

        // Set up the finish time edit text
        if (finishTimeEditText != null) {
            // Get the saved finish time or use a default value
            String finishTimeKey = "finishTime_" + prayerName;
            String savedFinishTime = namajPreferences.getString(finishTimeKey, "");
            
            // Convert to 12-hour format for display if it's in 24-hour format
            if (!savedFinishTime.isEmpty() && !savedFinishTime.contains("AM") && !savedFinishTime.contains("PM")) {
                String displayTime = convertTo12HourFormat(savedFinishTime);
                finishTimeEditText.setText(displayTime);
                finishTimeEditText.setTag(savedFinishTime); // Store original 24-hour format
            } else {
                finishTimeEditText.setText(savedFinishTime);
            }

            // Set up the click listener to show the time picker dialog
            finishTimeEditText.setOnClickListener(v -> showTimePickerDialog(finishTimeEditText));
        }
    }

    // Helper method to convert 24-hour format to 12-hour format
    private String convertTo12HourFormat(String time24) {
        try {
            if (time24.isEmpty() || time24.contains("AM") || time24.contains("PM")) {
                return time24;
            }
            
            String[] parts = time24.split(":");
            if (parts.length != 2) {
                return time24;
            }
            
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            
            String amPm = hour < 12 ? "AM" : "PM";
            int hour12 = hour % 12;
            if (hour12 == 0) hour12 = 12;
            
            return String.format(Locale.getDefault(), "%02d:%02d %s", hour12, minute, amPm);
        } catch (Exception e) {
            e.printStackTrace();
            return time24;
        }
    }

    // Method to save data for each prayer
    private void saveData() {
        SharedPreferences.Editor editor = namajPreferences.edit();

        // Get existing active status for each prayer
        boolean existingFajrDeactivated = namajPreferences.getBoolean("deactivate_Fajr", false);
        boolean existingDhuhrDeactivated = namajPreferences.getBoolean("deactivate_Dhuhr", false);
        boolean existingAsrDeactivated = namajPreferences.getBoolean("deactivate_Asr", false);
        boolean existingMaghribDeactivated = namajPreferences.getBoolean("deactivate_Maghrib", false);
        boolean existingIshaDeactivated = namajPreferences.getBoolean("deactivate_Isha", false);
        boolean existingJummahDeactivated = namajPreferences.getBoolean("deactivate_Jummah", false);

        // For each prayer time, get the 24-hour format from the tag if available
        // Otherwise use the displayed text (for backward compatibility)
        
        // Fajr
        fajrStartTime = getTimeValue(startTimeEditText1);
        fajrFinishTime = getTimeValue(finishTimeEditText1);
        editor.putString("Fajr", "Fajr");
        editor.putString("startTime_Fajr", fajrStartTime);
        editor.putString("finishTime_Fajr", fajrFinishTime);
        fajrActive = !fajrStartTime.isEmpty() && !fajrFinishTime.isEmpty();
        editor.putBoolean("active_Fajr", fajrActive);
        editor.putBoolean("deactivate_Fajr", existingFajrDeactivated);

        // Dhuhr
        dhuhrStartTime = getTimeValue(startTimeEditText2);
        dhuhrFinishTime = getTimeValue(finishTimeEditText2);
        editor.putString("Dhuhr", "Dhuhr");
        editor.putString("startTime_Dhuhr", dhuhrStartTime);
        editor.putString("finishTime_Dhuhr", dhuhrFinishTime);
        dhuhrActive = !dhuhrStartTime.isEmpty() && !dhuhrFinishTime.isEmpty();
        editor.putBoolean("active_Dhuhr", dhuhrActive);
        editor.putBoolean("deactivate_Dhuhr", existingDhuhrDeactivated);

        // Asr
        asrStartTime = getTimeValue(startTimeEditText3);
        asrFinishTime = getTimeValue(finishTimeEditText3);
        editor.putString("Asr", "Asr");
        editor.putString("startTime_Asr", asrStartTime);
        editor.putString("finishTime_Asr", asrFinishTime);
        asrActive = !asrStartTime.isEmpty() && !asrFinishTime.isEmpty();
        editor.putBoolean("active_Asr", asrActive);
        editor.putBoolean("deactivate_Asr", existingAsrDeactivated);

        // Maghrib
        maghribStartTime = getTimeValue(startTimeEditText4);
        maghribFinishTime = getTimeValue(finishTimeEditText4);
        editor.putString("Maghrib", "Maghrib");
        editor.putString("startTime_Maghrib", maghribStartTime);
        editor.putString("finishTime_Maghrib", maghribFinishTime);
        maghribActive = !maghribStartTime.isEmpty() && !maghribFinishTime.isEmpty();
        editor.putBoolean("active_Maghrib", maghribActive);
        editor.putBoolean("deactivate_Maghrib", existingMaghribDeactivated);

        // Isha
        ishaStartTime = getTimeValue(startTimeEditText5);
        ishaFinishTime = getTimeValue(finishTimeEditText5);
        editor.putString("Isha", "Isha");
        editor.putString("startTime_Isha", ishaStartTime);
        editor.putString("finishTime_Isha", ishaFinishTime);
        ishaActive = !ishaStartTime.isEmpty() && !ishaFinishTime.isEmpty();
        editor.putBoolean("active_Isha", ishaActive);
        editor.putBoolean("deactivate_Isha", existingIshaDeactivated);

        // Jummah
        jummahStartTime = getTimeValue(startTimeEditText6);
        jummahFinishTime = getTimeValue(finishTimeEditText6);
        editor.putString("Jummah", "Jummah");
        editor.putString("startTime_Jummah", jummahStartTime);
        editor.putString("finishTime_Jummah", jummahFinishTime);
        jummahActive = !jummahStartTime.isEmpty() && !jummahFinishTime.isEmpty();
        editor.putBoolean("active_Jummah", jummahActive);
        editor.putBoolean("deactivate_Jummah", existingJummahDeactivated);

        editor.apply();
    }

    // Helper method to get the 24-hour time value from an EditText
    private String getTimeValue(EditText editText) {
        if (editText.getText().toString().isEmpty()) {
            return "";
        }
        
        // If we have a tag with 24-hour format, use it
        if (editText.getTag() != null) {
            return editText.getTag().toString();
        }
        
        // Otherwise, use the displayed text (for backward compatibility)
        return editText.getText().toString();
    }

    // Method to show time picker dialog
    private void showTimePickerDialog(final EditText editText) {
        Calendar calendar = Calendar.getInstance();
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);

        TimePickerDialog timePickerDialog = new TimePickerDialog(
                this,
                R.style.TimePickerTheme, // Custom style
                new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                        // Save in 24-hour format for internal use
                        String timeValue24h = String.format(Locale.getDefault(), "%02d:%02d", hourOfDay, minute);

                        // Display in 12-hour format with AM/PM
                        String amPm = hourOfDay < 12 ? "AM" : "PM";
                        int hour12 = hourOfDay % 12;
                        if (hour12 == 0) hour12 = 12;
                        String displayTime = String.format(Locale.getDefault(), "%02d:%02d %s", hour12, minute, amPm);

                        // Set the display text to 12-hour format
                        editText.setText(displayTime);

                        // Store the actual 24-hour value in the tag for saving
                        editText.setTag(timeValue24h);
                    }
                },
                hour,
                minute,
                false // Always use 12-hour format for display
        );

        // Set input mode to keyboard
        Objects.requireNonNull(timePickerDialog.getWindow()).setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);

        // Add Hour and Minute labels and color AM/PM
        try {
            @SuppressLint("DiscouragedPrivateApi") Field field = timePickerDialog.getClass().getDeclaredField("mTimePicker");
            field.setAccessible(true);
            TimePicker timePicker = (TimePicker) field.get(timePickerDialog);

            // Add custom title to the dialog
            timePickerDialog.setTitle("Select Hour and Minute");

            if (timePicker != null) {
                // Method 1: Try multiple possible AM/PM view IDs
                colorAmPmViews(timePicker);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        timePickerDialog.show();
    }

    // Helper method to color AM/PM views
    private void colorAmPmViews(TimePicker timePicker) {
        try {
            // List of possible AM/PM view resource identifiers
            String[] amPmIds = {
                    "android:id/am_pm_picker",
                    "android:id/amPm",
                    "android:id/am_pm",
                    "android:id/ampm_picker"
            };

            for (String id : amPmIds) {
                try {
                    int resourceId = getResources().getIdentifier(id.replace("android:id/", ""), "id", "android");
                    if (resourceId != 0) {
                        View amPmView = timePicker.findViewById(resourceId);
                        if (amPmView != null) {
                            if (amPmView instanceof TextView) {
                                ((TextView) amPmView).setTextColor(getResources().getColor(R.color.error));
                                return; // Success, exit
                            }
                        }
                    }
                } catch (Exception e) {
                    // Continue to next ID
                }
            }

            // Method 2: Search recursively through all child views
            searchAndColorAmPmViews(timePicker);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // Recursive method to find and color AM/PM TextViews
    private void searchAndColorAmPmViews(View view) {
        try {
            if (view instanceof TextView) {
                TextView textView = (TextView) view;
                String text = textView.getText().toString().toUpperCase();

                // Check if this TextView contains AM/PM text
                if (text.contains("AM") || text.contains("PM")) {
                    textView.setTextColor(getResources().getColor(R.color.error));
                }
            } else if (view instanceof android.view.ViewGroup) {
                android.view.ViewGroup viewGroup = (android.view.ViewGroup) view;
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    searchAndColorAmPmViews(viewGroup.getChildAt(i));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    // Add this new method to validate time inputs
    private boolean validateTimeInputs() {
        boolean isValid = isPairValid(startTimeEditText1.getText().toString(), finishTimeEditText1.getText().toString());

        // Check each pair of time inputs
        if (!isPairValid(startTimeEditText2.getText().toString(), finishTimeEditText2.getText().toString())) isValid = false;
        if (!isPairValid(startTimeEditText3.getText().toString(), finishTimeEditText3.getText().toString())) isValid = false;
        if (!isPairValid(startTimeEditText4.getText().toString(), finishTimeEditText4.getText().toString())) isValid = false;
        if (!isPairValid(startTimeEditText5.getText().toString(), finishTimeEditText5.getText().toString())) isValid = false;
        if (!isPairValid(startTimeEditText6.getText().toString(), finishTimeEditText6.getText().toString())) isValid = false;

        return isValid;
    }

    private boolean isPairValid(String startTime, String finishTime) {
        // Either both must be filled or both must be empty
        return (startTime.isEmpty() && finishTime.isEmpty()) ||
                (!startTime.isEmpty() && !finishTime.isEmpty());
    }
}