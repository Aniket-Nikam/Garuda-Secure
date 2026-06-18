package com.nexux.garuda_secure;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.view.WindowCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.nexux.garuda_secure.databinding.ActivityLoginBinding;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "LoginActivity";
    private ActivityLoginBinding binding;
    private GoogleSignInClient googleSignInClient;
    private FirebaseAuth auth;

    private final ActivityResultLauncher<Intent> googleSignInLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(result.getData());
                try {
                    GoogleSignInAccount account = task.getResult(ApiException.class);
                    if (account != null) {
                        firebaseAuthWithGoogle(account.getIdToken());
                    }
                } catch (ApiException e) {
                    Log.e(TAG, "Google sign in failed", e);
                    hideLoading();
                    showIOSAlert("Sign In Failed",
                            "Unable to sign in with Google. Please try again.",
                            R.drawable.ic_error);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Enable edge-to-edge
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Initialize Firebase Auth
        auth = FirebaseAuth.getInstance();

        // Configure Google Sign In
        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .build();

        googleSignInClient = GoogleSignIn.getClient(this, gso);

        // Sign out from Google to ensure account picker shows
        // This runs silently in background and doesn't affect the user
        googleSignInClient.signOut();

        // Update button appearance based on theme
        updateGoogleButtonTheme();

        // Set click listener with iOS-style feedback
        binding.signInCard.setOnClickListener(v -> {
            animateButtonPress(v);
            signInWithGoogle();
        });

        // Add entrance animations
        animateEntrance();
    }

    private void animateEntrance() {
        // Fade in content
        binding.contentContainer.setAlpha(0f);
        binding.contentContainer.setTranslationY(-50f);
        binding.contentContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(600)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        // Slide up button
        binding.signInCard.setAlpha(0f);
        binding.signInCard.setTranslationY(100f);
        binding.signInCard.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(600)
                .setStartDelay(200)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void animateButtonPress(View view) {
        // iOS-style button press animation
        view.animate()
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(100)
                .withEndAction(() -> {
                    view.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(100)
                            .start();
                })
                .start();
    }

    private void updateGoogleButtonTheme() {
        int nightModeFlags = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean isDarkMode = nightModeFlags == Configuration.UI_MODE_NIGHT_YES;

        if (isDarkMode) {
            binding.buttonContent.setBackgroundResource(R.drawable.google_button_dark);
            binding.signInText.setTextColor(getResources().getColor(android.R.color.white, null));
        } else {
            binding.buttonContent.setBackgroundResource(R.drawable.google_button_light);
            binding.signInText.setTextColor(getResources().getColor(android.R.color.black, null));
        }
    }

    private void signInWithGoogle() {
        showLoading();

        // Sign out from Google to force account picker to show every time
        googleSignInClient.signOut().addOnCompleteListener(this, task -> {
            // After signing out, launch the sign-in intent
            Intent signInIntent = googleSignInClient.getSignInIntent();
            googleSignInLauncher.launch(signInIntent);
        });
    }

    private void showLoading() {
        // Fade out button content
        binding.buttonContent.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction(() -> {
                    binding.buttonContent.setVisibility(View.INVISIBLE);
                    binding.loadingIndicator.setVisibility(View.VISIBLE);

                    // Fade in loading indicator
                    binding.loadingIndicator.setAlpha(0f);
                    binding.loadingIndicator.animate()
                            .alpha(1f)
                            .setDuration(200)
                            .start();
                })
                .start();

        // Disable clicking
        binding.signInCard.setEnabled(false);
    }

    private void hideLoading() {
        // Fade out loading indicator
        binding.loadingIndicator.animate()
                .alpha(0f)
                .setDuration(200)
                .withEndAction(() -> {
                    binding.loadingIndicator.setVisibility(View.GONE);
                    binding.buttonContent.setVisibility(View.VISIBLE);

                    // Fade in button content
                    binding.buttonContent.setAlpha(0f);
                    binding.buttonContent.animate()
                            .alpha(1f)
                            .setDuration(200)
                            .start();
                })
                .start();

        // Re-enable clicking
        binding.signInCard.setEnabled(true);
    }

    private void firebaseAuthWithGoogle(String idToken) {
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
        auth.signInWithCredential(credential)
                .addOnCompleteListener(this, task -> {
                    hideLoading();

                    if (task.isSuccessful()) {
                        Log.d(TAG, "signInWithCredential:success");
                        FirebaseUser firebaseUser = auth.getCurrentUser();

                        if (firebaseUser != null) {
                            // Save user to database with complete data
                            saveUserToDatabase(firebaseUser);

                            animateSuccess(() -> {
                                Intent intent = new Intent(LoginActivity.this, MainActivity.class);
                                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                startActivity(intent);
                                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                                finish();
                            });
                        }
                    } else {
                        Log.w(TAG, "signInWithCredential:failure", task.getException());
                        showIOSAlert("Authentication Failed",
                                "Unable to authenticate with Firebase. Please try again.",
                                R.drawable.ic_error);
                    }
                });
    }

    /**
     * Save user to Firebase Database with complete data
     * - For new users: Creates account with joining date, role, and empty bio
     * - For existing users: Updates only basic info, preserves role and joining date
     */
    private void saveUserToDatabase(FirebaseUser firebaseUser) {
        if (firebaseUser == null) return;

        String userId = firebaseUser.getUid();
        String name = firebaseUser.getDisplayName() != null ? firebaseUser.getDisplayName() : "User";
        String email = firebaseUser.getEmail() != null ? firebaseUser.getEmail() : "";
        String profileImageUrl = firebaseUser.getPhotoUrl() != null ? firebaseUser.getPhotoUrl().toString() : "";

        DatabaseReference userRef = FirebaseDatabase.getInstance().getReference("users").child(userId);

        // Check if user already exists
        userRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    // Existing user → Update only basic info, preserve role and joining date
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("name", name);
                    updates.put("email", email);
                    updates.put("profileImageUrl", profileImageUrl);

                    userRef.updateChildren(updates)
                            .addOnSuccessListener(aVoid ->
                                    Log.d(TAG, "Existing user updated (role and joining date preserved)"))
                            .addOnFailureListener(e ->
                                    Log.e(TAG, "Failed to update user: " + e.getMessage()));
                } else {
                    // New user → Create complete profile
                    Long joiningDate = getCurrentTimestampMs();
                    String role = "user";
                    String bio = ""; // Empty bio for new users

                    Map<String, Object> userData = new HashMap<>();
                    userData.put("userId", userId);
                    userData.put("name", name);
                    userData.put("email", email);
                    userData.put("profileImageUrl", profileImageUrl);
                    userData.put("role", role);
                    userData.put("bio", bio);
                    userData.put("joinDate", joiningDate);

                    userRef.setValue(userData)
                            .addOnSuccessListener(aVoid ->
                                    Log.d(TAG, "New user created successfully with joining date: " + joiningDate))
                            .addOnFailureListener(e ->
                                    Log.e(TAG, "Failed to create user: " + e.getMessage()));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Database error: " + error.getMessage());
            }
        });
    }

    /**
     * Get current date in readable format
     * @return Current date as "dd MMM yyyy" (e.g., "13 Jan 2026")
     */
    private long getCurrentTimestampMs() {
        return System.currentTimeMillis();
    }

    private void animateSuccess(Runnable onComplete) {
        // Quick scale animation
        binding.signInCard.animate()
                .scaleX(1.1f)
                .scaleY(1.1f)
                .alpha(0.8f)
                .setDuration(150)
                .withEndAction(() -> {
                    binding.signInCard.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(150)
                            .withEndAction(() -> {
                                if (onComplete != null) {
                                    onComplete.run();
                                }
                            })
                            .start();
                })
                .start();
    }

    private void showIOSAlert(String title, String message, int iconRes) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_ios_alert);
        dialog.setCancelable(true);

        // Make background transparent
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        // Set content
        TextView dialogTitle = dialog.findViewById(R.id.dialogTitle);
        TextView dialogMessage = dialog.findViewById(R.id.dialogMessage);
        ImageView dialogIcon = dialog.findViewById(R.id.dialogIcon);
        TextView dialogButton = dialog.findViewById(R.id.dialogButton);

        dialogTitle.setText(title);
        dialogMessage.setText(message);
        dialogIcon.setImageResource(iconRes);

        // Button click
        dialogButton.setOnClickListener(v -> {
            animateButtonPress(v);
            dialog.dismiss();
        });

        // Show with animation
        dialog.show();

        // Scale animation
        View dialogView = dialog.findViewById(R.id.dialogIcon).getRootView();
        dialogView.setScaleX(0.8f);
        dialogView.setScaleY(0.8f);
        dialogView.setAlpha(0f);
        dialogView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(250)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Check if user is already signed in
        FirebaseUser currentUser = auth.getCurrentUser();
        if (currentUser != null) {
            // User is signed in, navigate to main activity
            Intent intent = new Intent(LoginActivity.this, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        }
    }
}