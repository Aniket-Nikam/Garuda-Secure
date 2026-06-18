package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class SettingsFragment extends Fragment {

    // SharedPreferences key for Garuda Protect
    public static final String PREF_GARUDA_PROTECT = "garuda_protect_enabled";

    private FirebaseAuth mAuth;
    private DatabaseReference userRef;
    private ValueEventListener roleListener;

    // Held so applyGarudaProtectUi can safely call findViewById during onCreateView
    private View rootView;

    private ImageView profileImage;
    private TextView profileName, profileEmail, currentTheme;
    private TextView developerSectionHeader;
    private SwitchCompat notificationSwitch, developerModeSwitch;

    // Garuda Protect views
    private SwitchCompat garudaProtectSwitch;
    private TextView garudaProtectStatus;
    private View garudaProtectBanner;

    private MaterialCardView developerSection;
    private View profileSection;
    private View themeOption, reportBug, contactSupport, aboutGaruda, deleteAccount, logout;
    private SharedPreferences prefs;
    private String userRole = "user";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_settings, container, false);
        rootView = view; // store before any UI calls

        mAuth = FirebaseAuth.getInstance();
        prefs = requireActivity().getSharedPreferences("GarudaPrefs", 0);

        initializeViews(view);
        loadUserProfile();
        setupClickListeners();
        loadCurrentTheme();
        loadNotificationPreference();
        loadDeveloperModePreference();
        loadGarudaProtectPreference();  // Load cached Garuda Protect state

        startRoleListener();

        return view;
    }

    private void initializeViews(View view) {
        profileSection          = view.findViewById(R.id.profileSection);
        profileImage            = view.findViewById(R.id.profileImage);
        profileName             = view.findViewById(R.id.profileName);
        profileEmail            = view.findViewById(R.id.profileEmail);
        themeOption             = view.findViewById(R.id.themeOption);
        currentTheme            = view.findViewById(R.id.currentTheme);
        notificationSwitch      = view.findViewById(R.id.notificationSwitch);
        developerSectionHeader  = view.findViewById(R.id.developerSectionHeader);
        developerSection        = view.findViewById(R.id.developerSection);
        developerModeSwitch     = view.findViewById(R.id.developerModeSwitch);
        reportBug               = view.findViewById(R.id.reportBug);
        contactSupport          = view.findViewById(R.id.contactSupport);
        aboutGaruda             = view.findViewById(R.id.aboutGaruda);
        deleteAccount           = view.findViewById(R.id.deleteAccount);
        logout                  = view.findViewById(R.id.logout);

        // Garuda Protect
        garudaProtectSwitch  = view.findViewById(R.id.garudaProtectSwitch);
        garudaProtectStatus  = view.findViewById(R.id.garudaProtectStatus);
        garudaProtectBanner  = view.findViewById(R.id.garudaProtectBanner);
    }

    // ================================================================
    //  GARUDA PROTECT — load cached state and wire up the toggle
    // ================================================================

    /**
     * Reads the cached Garuda Protect state from SharedPreferences and
     * applies it to the UI without triggering the listener (to avoid
     * writing back the same value during initialisation).
     *
     * When the user turns the toggle ON, we intercept and show the
     * consent dialog BEFORE actually saving/enabling the feature.
     * The toggle is reverted to OFF if the user dismisses the dialog.
     */
    private void loadGarudaProtectPreference() {
        boolean isProtectOn = prefs.getBoolean(PREF_GARUDA_PROTECT, false);

        // Detach listener during programmatic restore to avoid triggering consent
        garudaProtectSwitch.setOnCheckedChangeListener(null);
        garudaProtectSwitch.setChecked(isProtectOn);
        applyGarudaProtectUi(isProtectOn);

        // Wire live listener — intercept ON with consent dialog
        garudaProtectSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                // Don't save yet — wait for explicit consent
                garudaProtectSwitch.setOnCheckedChangeListener(null);
                garudaProtectSwitch.setChecked(false);   // visually revert until consent
                applyGarudaProtectUi(false);
                // Re-attach after revert to avoid re-triggering
                garudaProtectSwitch.setOnCheckedChangeListener(null);
                showGarudaProtectConsentDialog();
            } else {
                // Turning OFF — no consent needed, save immediately
                saveGarudaProtect(false);
                applyGarudaProtectUi(false);
            }
        });
    }

    /**
     * Shows the Garuda Protect consent/info dialog.
     * Only enables the feature (and saves state) if the user taps "I Agree & Enable".
     * If dismissed, the toggle stays OFF.
     */
    private void showGarudaProtectConsentDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_garuda_protect_consent);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.setCancelable(false); // force explicit choice

        TextView btnAgree  = dialog.findViewById(R.id.btnConsentAgree);
        TextView btnCancel = dialog.findViewById(R.id.btnConsentCancel);

        btnAgree.setOnClickListener(v -> {
            dialog.dismiss();
            // User consented — now save and enable
            saveGarudaProtect(true);
            // Re-attach listener and flip switch ON
            garudaProtectSwitch.setOnCheckedChangeListener(null);
            garudaProtectSwitch.setChecked(true);
            applyGarudaProtectUi(true);
            reAttachProtectListener();
            // Request notification listener permission if not already granted
            requestNotificationListenerPermission();
        });

        btnCancel.setOnClickListener(v -> {
            dialog.dismiss();
            // Leave toggle OFF, nothing saved
            reAttachProtectListener();
            showToast("Garuda Protect not enabled");
        });

        dialog.show();
    }

    /**
     * Re-attaches the live toggle listener after the consent dialog has
     * programmatically altered the switch state.
     */
    private void reAttachProtectListener() {
        garudaProtectSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                garudaProtectSwitch.setOnCheckedChangeListener(null);
                garudaProtectSwitch.setChecked(false);
                applyGarudaProtectUi(false);
                garudaProtectSwitch.setOnCheckedChangeListener(null);
                showGarudaProtectConsentDialog();
            } else {
                saveGarudaProtect(false);
                applyGarudaProtectUi(false);
            }
        });
    }

    /**
     * After consent: request both Notification Access AND overlay permission.
     * Both are needed for Garuda Protect to work fully.
     */
    private void requestNotificationListenerPermission() {
        // Step 1 — check overlay permission first (needed for floating card)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M
                && !android.provider.Settings.canDrawOverlays(requireContext())) {
            new android.app.AlertDialog.Builder(requireContext())
                    .setTitle("Allow Display Over Other Apps")
                    .setMessage("Garuda Protect needs permission to show floating threat alerts over any app — just like Truecaller.\n\nTap OK to grant this in Settings.")
                    .setPositiveButton("Open Settings", (d, w) -> {
                        Intent intent = new Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + requireContext().getPackageName()));
                        startActivity(intent);
                        // After overlay, we'll prompt notification access in onResume
                    })
                    .setNegativeButton("Skip", (d, w) -> checkAndRequestNotificationAccess())
                    .show();
        } else {
            checkAndRequestNotificationAccess();
        }
    }

    /**
     * Opens Notification Listener settings if access hasn't been granted yet.
     */
    private void checkAndRequestNotificationAccess() {
        try {
            String flat = android.provider.Settings.Secure.getString(
                    requireContext().getContentResolver(), "enabled_notification_listeners");
            boolean granted = flat != null && flat.contains(
                    new android.content.ComponentName(
                            requireContext(), GarudaNotificationService.class)
                            .flattenToString());

            if (!granted) {
                showToast("Please grant Notification Access for Garuda Protect");
                Intent intent = new Intent(
                        android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                startActivity(intent);
            }
        } catch (Exception e) {
            Intent intent = new Intent(
                    android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            startActivity(intent);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        loadUserProfile();
        // Re-check overlay permission after returning from settings
        // so the UI stays in sync if the user just granted it
//        if (GarudaOverlayManager.canDrawOverlays(requireContext())) {
//            // Permission granted — nothing extra to do, the service uses it automatically
//        }
    }

    /**
     * Persists the Garuda Protect toggle state to SharedPreferences (cache).
     */
    private void saveGarudaProtect(boolean enabled) {
        prefs.edit().putBoolean(PREF_GARUDA_PROTECT, enabled).apply();
        showToast(enabled ? "Garuda Protect enabled" : "Garuda Protect disabled");
    }

    /**
     * Updates all Garuda Protect UI elements to reflect the current state.
     * - Status text below the title
     * - Green "active" banner
     * - Card stroke colour (green when ON, default when OFF)
     */
    private void applyGarudaProtectUi(boolean enabled) {
        if (enabled) {
            garudaProtectStatus.setText("Protection is ON");
            garudaProtectStatus.setTextColor(Color.parseColor("#4CAF50"));
            garudaProtectBanner.setVisibility(View.VISIBLE);

            // Highlight card border in green when active
            MaterialCardView card = rootView.findViewById(R.id.garudaProtectCard);
            if (card != null) {
                card.setStrokeColor(Color.parseColor("#4CAF50"));
                card.setStrokeWidth(dpToPx(2));
            }
        } else {
            garudaProtectStatus.setText("Protection is OFF");
            garudaProtectStatus.setTextColor(
                    requireContext().getResources().getColor(android.R.color.secondary_text_light, null));
            garudaProtectBanner.setVisibility(View.GONE);

            // Reset card border
            MaterialCardView card = rootView.findViewById(R.id.garudaProtectCard);
            if (card != null) {
                card.setStrokeColor(Color.parseColor("#12000000"));
                card.setStrokeWidth(dpToPx(1));
            }
        }
    }

    /** Converts dp to pixels for stroke width calculations. */
    private int dpToPx(int dp) {
        float density = requireContext().getResources().getDisplayMetrics().density;
        return Math.round(dp * density);
    }

    // ================================================================
    //  Public helper — lets other parts of the app query protect state
    // ================================================================
    public boolean isGarudaProtectEnabled() {
        return prefs.getBoolean(PREF_GARUDA_PROTECT, false);
    }

    // ================================================================
    //  Role listener
    // ================================================================
    private void startRoleListener() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        userRef = FirebaseDatabase.getInstance().getReference("users").child(user.getUid());

        roleListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String role = snapshot.child("role").getValue(String.class);
                userRole = (role != null) ? role.toLowerCase() : "user";

                if (userRole.equals("dev") || userRole.equals("admin") || userRole.equals("developer")) {
                    showDeveloperSection();
                } else {
                    hideDeveloperSection();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                showToast("Failed to sync role");
            }
        };

        userRef.addValueEventListener(roleListener);
    }

    private void showDeveloperSection() {
        if (developerSectionHeader != null && developerSection != null) {
            developerSectionHeader.setVisibility(View.VISIBLE);
            developerSection.setVisibility(View.VISIBLE);
        }
    }

    private void hideDeveloperSection() {
        if (developerSectionHeader != null && developerSection != null) {
            developerSectionHeader.setVisibility(View.GONE);
            developerSection.setVisibility(View.GONE);
        }
    }

    // ================================================================
    //  Profile
    // ================================================================
    private void loadUserProfile() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        String name = user.getDisplayName();
        if (name == null || name.isEmpty()) {
            name = user.getEmail() != null ? user.getEmail().split("@")[0] : "User";
        }
        profileName.setText(name);

        String email = user.getEmail();
        profileEmail.setText(email != null ? email : "No email");

        String photoUrl = user.getPhotoUrl() != null ? user.getPhotoUrl().toString() : "";
        if (!photoUrl.isEmpty()) {
            Glide.with(requireContext())
                    .load(photoUrl)
                    .circleCrop()
                    .placeholder(R.drawable.ic_profile)
                    .error(R.drawable.ic_profile)
                    .into(profileImage);
        } else {
            profileImage.setImageResource(R.drawable.ic_profile);
        }
    }

    // ================================================================
    //  Click listeners (unchanged except Garuda Protect is wired in
    //  loadGarudaProtectPreference above)
    // ================================================================
    private void setupClickListeners() {
        profileSection.setOnClickListener(v -> showToast("Profile editing coming soon"));
        themeOption.setOnClickListener(v -> showThemeDialog());

        notificationSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("notifications_enabled", isChecked).apply();
            showToast(isChecked ? "Notifications enabled" : "Notifications disabled");
        });

        if (developerModeSwitch != null) {
            developerModeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                prefs.edit().putBoolean("developer_mode", isChecked).apply();
                showToast(isChecked ? "Developer mode enabled" : "Developer mode disabled");
            });
        }

        aboutGaruda.setOnClickListener(v -> showAboutDialog());
        deleteAccount.setOnClickListener(v -> showDeleteAccountDialog());
        logout.setOnClickListener(v -> showLogoutDialog());
    }

    // ================================================================
    //  Theme dialog
    // ================================================================
    private void showThemeDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_theme_selector);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));

        RadioButton lightRadio  = dialog.findViewById(R.id.lightThemeRadio);
        RadioButton darkRadio   = dialog.findViewById(R.id.darkThemeRadio);
        RadioButton systemRadio = dialog.findViewById(R.id.systemThemeRadio);
        MaterialCardView lightCard  = dialog.findViewById(R.id.lightThemeCard);
        MaterialCardView darkCard   = dialog.findViewById(R.id.darkThemeCard);
        MaterialCardView systemCard = dialog.findViewById(R.id.systemThemeCard);
        TextView cancelBtn = dialog.findViewById(R.id.cancelButton);
        TextView applyBtn  = dialog.findViewById(R.id.applyButton);

        int currentMode = prefs.getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        lightRadio.setChecked(currentMode  == AppCompatDelegate.MODE_NIGHT_NO);
        darkRadio.setChecked(currentMode   == AppCompatDelegate.MODE_NIGHT_YES);
        systemRadio.setChecked(currentMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

        View.OnClickListener cardClick = v -> {
            lightRadio.setChecked(v.getId()  == R.id.lightThemeCard);
            darkRadio.setChecked(v.getId()   == R.id.darkThemeCard);
            systemRadio.setChecked(v.getId() == R.id.systemThemeCard);
        };
        lightCard.setOnClickListener(cardClick);
        darkCard.setOnClickListener(cardClick);
        systemCard.setOnClickListener(cardClick);

        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        applyBtn.setOnClickListener(v -> {
            int mode = lightRadio.isChecked()  ? AppCompatDelegate.MODE_NIGHT_NO :
                    darkRadio.isChecked()   ? AppCompatDelegate.MODE_NIGHT_YES :
                            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
            String themeName = lightRadio.isChecked()  ? "Light" :
                    darkRadio.isChecked()   ? "Dark"  : "System Default";
            setTheme(mode, themeName);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void setTheme(int mode, String themeName) {
        prefs.edit().putInt("theme_mode", mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
        currentTheme.setText(themeName);
        showToast(themeName + " theme applied");
        MainActivity.markThemeJustChanged((MainActivity) requireActivity());
    }

    private void loadCurrentTheme() {
        int mode = prefs.getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        currentTheme.setText(
                mode == AppCompatDelegate.MODE_NIGHT_NO  ? "Light" :
                        mode == AppCompatDelegate.MODE_NIGHT_YES ? "Dark"  : "System Default");
    }

    private void loadNotificationPreference() {
        notificationSwitch.setChecked(prefs.getBoolean("notifications_enabled", true));
    }

    private void loadDeveloperModePreference() {
        if (developerModeSwitch != null) {
            developerModeSwitch.setChecked(prefs.getBoolean("developer_mode", false));
        }
    }

    // ================================================================
    //  Dialogs
    // ================================================================
    private void showAboutDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_about_garuda);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.findViewById(R.id.closeButton).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void showDeleteAccountDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_delete_account);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.findViewById(R.id.cancelDeleteButton).setOnClickListener(v -> dialog.dismiss());
        dialog.findViewById(R.id.confirmDeleteButton).setOnClickListener(v -> {
            dialog.dismiss();
            deleteUserAccount();
        });
        dialog.show();
    }

    private void showLogoutDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_logout);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        dialog.findViewById(R.id.cancelLogoutButton).setOnClickListener(v -> dialog.dismiss());
        dialog.findViewById(R.id.confirmLogoutButton).setOnClickListener(v -> {
            dialog.dismiss();
            logoutUser();
        });
        dialog.show();
    }

    // ================================================================
    //  Account management
    // ================================================================
    private void deleteUserAccount() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) { showToast("No user logged in"); return; }

        String userId = user.getUid();

        Dialog progress = new Dialog(requireContext());
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        progress.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        progress.setCancelable(false);
        progress.show();

        DatabaseReference rootRef  = FirebaseDatabase.getInstance().getReference();
        DatabaseReference likesRef = rootRef.child("post_likes");

        likesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                for (DataSnapshot postSnapshot : snapshot.getChildren()) {
                    likesRef.child(postSnapshot.getKey()).child(userId).removeValue();
                }

                rootRef.child("community_posts").orderByChild("userId").equalTo(userId)
                        .addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override
                            public void onDataChange(@NonNull DataSnapshot postSnapshot) {
                                for (DataSnapshot post : postSnapshot.getChildren()) post.getRef().removeValue();

                                rootRef.child("users").child(userId).removeValue()
                                        .addOnSuccessListener(aVoid -> user.delete().addOnCompleteListener(task -> {
                                            progress.dismiss();
                                            if (task.isSuccessful()) {
                                                showToast("Account deleted successfully");
                                                navigateToLogin();
                                            } else {
                                                showToast("Profile deleted, but auth failed. Re-login to finish.");
                                            }
                                        }))
                                        .addOnFailureListener(e -> {
                                            progress.dismiss();
                                            showToast("Failed to delete profile: " + e.getMessage());
                                        });
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {
                                progress.dismiss();
                                showToast("Error deleting posts: " + error.getMessage());
                            }
                        });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                progress.dismiss();
                showToast("Error deleting likes: " + error.getMessage());
            }
        });
    }

    private void logoutUser() {
        mAuth.signOut();
        prefs.edit().clear().apply();
        showToast("Logged out successfully");
        navigateToLogin();
    }

    private void navigateToLogin() {
        Intent intent = new Intent(requireActivity(), LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        requireActivity().finish();
    }

    private void showToast(String message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (userRef != null && roleListener != null) {
            userRef.removeEventListener(roleListener);
        }
    }

    // ================================================================
    //  Public accessors
    // ================================================================
    public boolean isDeveloperModeEnabled() {
        return prefs.getBoolean("developer_mode", false);
    }

    public String getUserRole() {
        return userRole;
    }
}