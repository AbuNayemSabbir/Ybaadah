package com.example.ebda;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Switch;
import android.widget.CompoundButton;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class HomeActivity extends AppCompatActivity {

    private LinearLayout namajLayout;
    private SharedPreferences namajPreferences;
    boolean namajDataFound = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        Window window = getWindow();
        window.setStatusBarColor(Color.parseColor("#174154"));

        // For light status bar (dark icons) - API 23+
        window.getDecorView().setSystemUiVisibility(0);

        namajLayout = findViewById(R.id.namajLayout);
        Button editNamajButton = findViewById(R.id.editNamajButton);

        namajPreferences = getSharedPreferences("NamajPreferences", MODE_PRIVATE);

        displayNamajCards();

        String[] namajTitles = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha", "Jummah"};

        for (String namajTitle : namajTitles) {
            String startTimeKey = "startTime_" + namajTitle;
            String finishTimeKey = "finishTime_" + namajTitle;

            // Check if namaj data is available in SharedPreferences
            if (!namajPreferences.getString(startTimeKey, "").isEmpty() &&
                    !namajPreferences.getString(finishTimeKey, "").isEmpty()) {
                namajDataFound = true;
                break; // Exit the loop as soon as namaj data is found
            }
        }

        editNamajButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goToCardActivity();
            }
        });

        // Our Mission functionality moved to footer

        // Add warning notification button functionality
//        Button warningNotificationButton = findViewById(R.id.warningNotificationButton);
        SharedPreferences preferences = getSharedPreferences("AppPreferences", MODE_PRIVATE);
      //  boolean notificationsEnabled = preferences.getBoolean("warningNotificationsEnabled", true);
        
        // Set initial button text based on current state
        //updateWarningButtonText(warningNotificationButton, notificationsEnabled);

        // In the warningNotificationButton onClick listener
//        warningNotificationButton.setOnClickListener(new View.OnClickListener() {
//            @Override
//            public void onClick(View v) {
//                // Toggle notification state
//                boolean currentState = preferences.getBoolean("warningNotificationsEnabled", true);
//                boolean newState = !currentState;
//
//                // Save the new state
//                SharedPreferences.Editor editor = preferences.edit();
//                editor.putBoolean("warningNotificationsEnabled", newState);
//                editor.apply();
//
//                // Update button text
//                updateWarningButtonText(warningNotificationButton, newState);
//
//                // Show feedback to user
//                String message = newState ? "Warning notifications enabled" : "Warning notifications disabled";
//                Toast.makeText(HomeActivity.this, message, Toast.LENGTH_SHORT).show();
//
//                // Restart the service to apply changes if any prayer is active
//                if (isAnyPrayerActive()) {
//                    stopForegroundService();
//                    startForegroundService();
//                }
//            }
//        });
    }

    // Helper method for warning notification button
//    private void updateWarningButtonText(Button button, boolean enabled) {
//        if (enabled) {
//            button.setText("Disable Warning Notifications");
//        } else {
//            button.setText("Enable Warning Notifications");
//        }
//    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finishAffinity();
        finish();
    }

    public void goToCardActivity() {
        Intent intent = new Intent(this, EditNamajActivity.class);
        startActivity(intent);
    }
    
    private void startForegroundService() {
        Intent serviceIntent = new Intent(this, PrayerForegroundService.class);
        stopService(serviceIntent);

        startService(serviceIntent);
        Toast.makeText(HomeActivity.this, "Prayer silent system activated!", Toast.LENGTH_SHORT).show();

    }

    private void stopForegroundService() {
        Intent serviceIntent = new Intent(this, PrayerForegroundService.class);
        stopService(serviceIntent);
        Toast.makeText(HomeActivity.this, "Prayer silent system deactivated!", Toast.LENGTH_SHORT).show();

    }
    public void refresh() {
        Intent intent = new Intent(this, HomeActivity.class);
        startActivity(intent);
    }
    
    private void displayNamajCards() {
        LayoutInflater inflater = LayoutInflater.from(this);
        SimpleDateFormat sdf24hr = new SimpleDateFormat("HH:mm", Locale.getDefault());
        SimpleDateFormat sdf12hr = new SimpleDateFormat("hh:mm a", Locale.getDefault()); // 12-hour format
    
        // Clear existing cards
        namajLayout.removeAllViews();
    
        // List of prayer titles
        String[] prayerTitles = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha", "Jummah"};
    
        for (String prayerTitle : prayerTitles) {
            String startTimeKey = "startTime_" + prayerTitle;
            String finishTimeKey = "finishTime_" + prayerTitle;
            String activeKey = "active_" + prayerTitle;
            String deactivateKey = "deactivate_" + prayerTitle;
    
            // Check if prayer data is available in SharedPreferences
            if (!namajPreferences.getString(startTimeKey, "").isEmpty() &&
                !namajPreferences.getString(finishTimeKey, "").isEmpty()) {
    
                View cardView = inflater.inflate(R.layout.prayer_card, namajLayout, false);
    
                TextView titleTextView = cardView.findViewById(R.id.cardTitleTextView);
                TextView timeTextView = cardView.findViewById(R.id.cardTimeTextView);
                TextView statusTextView = cardView.findViewById(R.id.statusTextView);
                // Change from Switch to SwitchMaterial
                com.google.android.material.switchmaterial.SwitchMaterial activeSwitch = cardView.findViewById(R.id.activeSwitch);
                Button deleteButton = cardView.findViewById(R.id.deleteButton);
    
                String startTime = namajPreferences.getString(startTimeKey, "");
                String finishTime = namajPreferences.getString(finishTimeKey, "");
                boolean isActive = namajPreferences.getBoolean(activeKey, true);
                boolean isDeactivated = namajPreferences.getBoolean(deactivateKey, false);
                
    
                // Format times for display
                String displayStartTime = "";
                String displayFinishTime = "";
                try {
                    Date startDate = sdf24hr.parse(startTime);
                    Date finishDate = sdf24hr.parse(finishTime);
                    if (startDate != null && finishDate != null) {
                        displayStartTime = sdf12hr.format(startDate);
                        displayFinishTime = sdf12hr.format(finishDate);
                    }
                } catch (ParseException e) {
                    e.printStackTrace();
                }

                // Set the title text
                titleTextView.setText(prayerTitle + " silent time: ");

// Create the time text with colored "From" and "to"
                String timeText = String.format("From  %s  to  %s  ", displayStartTime, displayFinishTime);
                SpannableString spannableTimeText = new SpannableString(timeText);

// Find positions of "From" and "to"
                int fromStart = timeText.indexOf("From");
                int fromEnd = fromStart + "From".length();

                int toStart = timeText.indexOf(" to ");
                int toEnd = toStart + " to ".length();

// Apply color to "From"
                spannableTimeText.setSpan(
                        new ForegroundColorSpan(Color.parseColor("#22637c")), // Change to your color
                        fromStart,
                        fromEnd,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                );

// Apply color to "to"
                spannableTimeText.setSpan(
                        new ForegroundColorSpan(Color.parseColor("#22637c")), // Change to your color
                        toStart,
                        toEnd,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                );

// Set the spannable text to TextView
                timeTextView.setText(spannableTimeText);
                // In the displayNamajCards method, after setting the switch state:
                boolean switchState = !isDeactivated && isActive;
                activeSwitch.setChecked(switchState);
                // Set switch colors based on state
                updateSwitchColors(activeSwitch, switchState);
                
                // Update status text based on switch state
                updateStatusText(statusTextView, !isDeactivated && isActive);
    
                // Set switch listener to update active/deactivate status
                final String finalPrayerTitle = prayerTitle;
                activeSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                        // Stop the service first
                        stopForegroundService();
    
                        // Update only this prayer's deactivation status
                        SharedPreferences.Editor editor = namajPreferences.edit();
                        editor.putBoolean(deactivateKey, !isChecked);
                        editor.apply();
    
                        // Update status text
                        updateStatusText(statusTextView, isChecked);
                        
                        // Update switch colors immediately
                        updateSwitchColors(activeSwitch, isChecked);
    
                        if (isChecked) {
                            Toast.makeText(HomeActivity.this, finalPrayerTitle + " silent mode activated", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(HomeActivity.this, finalPrayerTitle + " silent mode deactivated", Toast.LENGTH_SHORT).show();
                        }
    
                        // Restart the service if any prayer is still active
                        if (isAnyPrayerActive()) {
                            startForegroundService();
                        }
                    }
                });
                
                // Set delete button click listener
                deleteButton.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        // Show confirmation dialog before deleting
                        AlertDialog.Builder builder = new AlertDialog.Builder(HomeActivity.this);
                        builder.setTitle("Confirm Delete");
                        builder.setMessage("Are you sure you want to delete " + finalPrayerTitle + " silent time?");
                        
                        // Add Yes button
                        builder.setPositiveButton("Yes", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                // Delete prayer time from SharedPreferences
                                deleteNamajPreferences(finalPrayerTitle);
                                
                                // Remove the card from the layout
                                namajLayout.removeView(cardView);
                                
                                // Show feedback to user
                                Toast.makeText(HomeActivity.this, finalPrayerTitle + " prayer time deleted", Toast.LENGTH_SHORT).show();
                                
                                // Restart the service if any prayer is still active
                                if (isAnyPrayerActive()) {
                                    stopForegroundService();
                                    startForegroundService();
                                } else {
                                    stopForegroundService();
                                }
                            }
                        });
                        
                        // Add No button
                        builder.setNegativeButton("No", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                // Just dismiss the dialog
                                dialog.dismiss();
                            }
                        });
                        
                        // Show the dialog
                        builder.show();
                    }
                });

                namajLayout.addView(cardView);
            }
        }
    }

    // Helper method to update status text based on switch state
    private void updateStatusText(TextView statusTextView, boolean isActive) {

    }
    
    // Helper method to check if any prayer is active
    private boolean isAnyPrayerActive() {
        String[] prayerTitles = {"Fajr", "Dhuhr", "Asr", "Maghrib", "Isha", "Jummah"};
        
        for (String prayerTitle : prayerTitles) {
            String activeKey = "active_" + prayerTitle;
            String deactivateKey = "deactivate_" + prayerTitle;
            
            boolean isActive = namajPreferences.getBoolean(activeKey, false);
            boolean isDeactivated = namajPreferences.getBoolean(deactivateKey, true);
            
            if (isActive && !isDeactivated) {
                return true;
            }
        }
        
        return false;
    }
    
    private void deleteNamajPreferences(String prayerTitle) {
        // Delete SharedPreferences values associated with the given prayer title
        SharedPreferences.Editor editor = namajPreferences.edit();
        editor.remove("startTime_" + prayerTitle);
        editor.remove("finishTime_" + prayerTitle);
        editor.remove("active_" + prayerTitle);
        editor.remove("deactivate_" + prayerTitle);
        editor.apply();
    }
    
    // Helper method to update switch colors based on state
    private void updateSwitchColors(com.google.android.material.switchmaterial.SwitchMaterial switchView, boolean isActive) {
        if (isActive) {
            // Blue color for active state - using direct color values for reliability
            switchView.setThumbTintList(ColorStateList.valueOf(Color.parseColor("#E3B652"))); // Blue
            switchView.setTrackTintList(ColorStateList.valueOf(Color.parseColor("#E2CCAC"))); // Light Blue
        } else {
            // Grey color for inactive state - using direct color values for reliability
            switchView.setThumbTintList(ColorStateList.valueOf(Color.parseColor("#9E9E9E"))); // Grey
            switchView.setTrackTintList(ColorStateList.valueOf(Color.parseColor("#E2CCAC"))); // Light Grey
        }
    }
}
