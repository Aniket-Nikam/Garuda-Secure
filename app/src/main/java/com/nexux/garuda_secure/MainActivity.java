package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.Calendar;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String KEY_JUST_CHANGED_THEME = "just_changed_theme";

    // ── Fragment tags ─────────────────────────────────────────────────────────
    // We keep ONE instance of each fragment alive for the entire Activity
    // lifetime and simply show/hide them. This prevents any re-fetch on tab
    // switch because the fragment is never destroyed.
    private static final String TAG_HOME      = "tag_home";
    private static final String TAG_VERIFY    = "tag_verify";
    private static final String TAG_COMMUNITY = "tag_community";
    private static final String TAG_GAME      = "tag_game";
    private static final String TAG_PROFILE   = "tag_profile";

    // The currently visible fragment (tracked so we can hide it on tab switch)
    private Fragment activeFragment;

    // ── In-memory profile image cache ─────────────────────────────────────────
    private static String  sCachedProfileUrl    = null;
    private static Bitmap  sCachedProfileBitmap = null;
    private static String  sCachedUserId        = null;

    private FirebaseAuth         mAuth;
    private DatabaseReference    userRef;
    private BottomNavigationView bottomNavigationView;
    private SharedPreferences    prefs;
    private MenuItem             profileMenuItem;

    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences("GarudaPrefs", MODE_PRIVATE);
        int savedTheme = prefs.getInt("theme_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(savedTheme);

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);

        mAuth = FirebaseAuth.getInstance();
        FirebaseUser currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            startActivity(new Intent(this, LoginActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }

        // If the signed-in user changed (e.g. after logout/login) wipe the cache
        if (!currentUser.getUid().equals(sCachedUserId)) {
            clearProfileCache();
            sCachedUserId = currentUser.getUid();
        }

        // Clear badge cache once every 24 h
        SharedPreferences badgePrefs = getSharedPreferences("badge_cache_prefs", MODE_PRIVATE);
        long lastCacheTime = badgePrefs.getLong("last_cache_time", 0);
        long currentTime   = System.currentTimeMillis();
        if (currentTime - lastCacheTime > 24 * 60 * 60 * 1000L) {
            Badge.clearBadgeCache(this);
            badgePrefs.edit().putLong("last_cache_time", currentTime).apply();
            Log.d(TAG, "Badge cache cleared");
        }

        bottomNavigationView = findViewById(R.id.bottom_navigation);
        if (bottomNavigationView != null) {
            profileMenuItem = bottomNavigationView.getMenu().findItem(R.id.nav_profile);
            loadUserProfileImage();
        }

        // ── Set up persistent fragments (show/hide pattern) ───────────────────
        if (savedInstanceState == null) {
            setupFragments();
        } else {
            // After a config change (rotation) the FM already has the fragments;
            // just re-find the currently active one.
            restoreActiveFragment();
        }

        bottomNavigationView.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if      (id == R.id.nav_home)      showFragment(TAG_HOME);
            else if (id == R.id.nav_verify)    showFragment(TAG_VERIFY);
            else if (id == R.id.nav_community) showFragment(TAG_COMMUNITY);
            else if (id == R.id.nav_game)      showFragment(TAG_GAME);
            else if (id == R.id.nav_profile)   showFragment(TAG_PROFILE);
            return true;
        });

        boolean justChangedTheme = prefs.getBoolean(KEY_JUST_CHANGED_THEME, false);
        if (!justChangedTheme) {
            checkAndShowWelcomeDialog(currentUser);
        } else {
            prefs.edit().putBoolean(KEY_JUST_CHANGED_THEME, false).apply();
        }
    }

    // ── Fragment management ───────────────────────────────────────────────────

    /**
     * Called once on first launch. Adds all fragments to the container but
     * hides all except HomeFragment. This keeps every fragment alive in memory
     * so switching tabs is instant and no data re-fetch occurs.
     */
    private void setupFragments() {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction ft = fm.beginTransaction();

        HomeFragment      homeFragment      = new HomeFragment();
        VerifyFragment    verifyFragment    = new VerifyFragment();
        CommunityFragment communityFragment = new CommunityFragment();
        GamesFragment     gamesFragment     = new GamesFragment();
        ProfileFragment   profileFragment   = new ProfileFragment();

        ft.add(R.id.fragment_container, profileFragment,   TAG_PROFILE)  .hide(profileFragment);
        ft.add(R.id.fragment_container, gamesFragment,     TAG_GAME)     .hide(gamesFragment);
        ft.add(R.id.fragment_container, communityFragment, TAG_COMMUNITY) .hide(communityFragment);
        ft.add(R.id.fragment_container, verifyFragment,    TAG_VERIFY)   .hide(verifyFragment);
        ft.add(R.id.fragment_container, homeFragment,      TAG_HOME);   // visible by default

        ft.commit();

        activeFragment = homeFragment;
        bottomNavigationView.setSelectedItemId(R.id.nav_home);
    }

    /**
     * After a configuration change the FM restores all fragments automatically.
     * We just need to find which one should be visible.
     */
    private void restoreActiveFragment() {
        FragmentManager fm = getSupportFragmentManager();

        // Try to find whichever fragment is currently shown
        for (String tag : new String[]{TAG_HOME, TAG_VERIFY, TAG_COMMUNITY, TAG_GAME, TAG_PROFILE}) {
            Fragment f = fm.findFragmentByTag(tag);
            if (f != null && f.isVisible()) {
                activeFragment = f;
                return;
            }
        }

        // Fallback: show home
        activeFragment = fm.findFragmentByTag(TAG_HOME);
    }

    /**
     * Hides the currently active fragment and shows the one identified by tag.
     * No fragment is ever re-created; their views and data survive tab switches.
     */
    private void showFragment(String tag) {
        FragmentManager fm = getSupportFragmentManager();
        Fragment target = fm.findFragmentByTag(tag);

        if (target == null || target == activeFragment) return;

        fm.beginTransaction()
                .hide(activeFragment)
                .show(target)
                .commit();

        activeFragment = target;
    }

    // ── Profile image — 3-level cache ─────────────────────────────────────────

    private void loadUserProfileImage() {
        if (profileMenuItem == null) return;

        if (sCachedProfileBitmap != null) {
            applyBitmapToMenuItem(sCachedProfileBitmap);
            Log.d(TAG, "Profile icon: bitmap cache hit");
            return;
        }

        if (sCachedProfileUrl != null) {
            if (sCachedProfileUrl.isEmpty()) {
                setFallbackToAppLogo();
            } else {
                renderUrlIntoNavBar(sCachedProfileUrl);
                Log.d(TAG, "Profile icon: URL cache hit → Glide disk cache");
            }
            return;
        }

        Log.d(TAG, "Profile icon: cache miss → fetching from Firebase");
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) { setFallbackToAppLogo(); return; }

        userRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(user.getUid());

        userRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String photoUrl = snapshot.child("profileImageUrl").getValue(String.class);
                sCachedProfileUrl = (photoUrl != null && !photoUrl.isEmpty()) ? photoUrl : "";

                if (sCachedProfileUrl.isEmpty()) {
                    setFallbackToAppLogo();
                } else {
                    renderUrlIntoNavBar(sCachedProfileUrl);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load profile image URL", error.toException());
                setFallbackToAppLogo();
            }
        });
    }

    private void renderUrlIntoNavBar(String url) {
        Glide.with(this)
                .asBitmap()
                .load(url)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                .circleCrop()
                .into(new CustomTarget<Bitmap>(32, 32) {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource,
                                                @Nullable Transition<? super Bitmap> transition) {
                        Bitmap circular = getCircularBitmap(resource);
                        sCachedProfileBitmap = circular;
                        applyBitmapToMenuItem(circular);
                    }

                    @Override
                    public void onLoadFailed(@Nullable Drawable errorDrawable) {
                        setFallbackToAppLogo();
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) { }
                });
    }

    private void applyBitmapToMenuItem(Bitmap bitmap) {
        if (profileMenuItem != null) {
            profileMenuItem.setIcon(new BitmapDrawable(getResources(), bitmap));
        }
    }

    private void setFallbackToAppLogo() {
        if (profileMenuItem != null) {
            profileMenuItem.setIcon(R.drawable.ic_logo);
        }
    }

    public void invalidateProfileImageCache() {
        clearProfileCache();
        loadUserProfileImage();
    }

    private static void clearProfileCache() {
        sCachedProfileUrl    = null;
        sCachedProfileBitmap = null;
    }

    // ── Bitmap helper ─────────────────────────────────────────────────────────

    private Bitmap getCircularBitmap(Bitmap bitmap) {
        int size    = (int) (32 * getResources().getDisplayMetrics().density);
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, size, size, true);
        Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint  paint  = new Paint(Paint.ANTI_ALIAS_FLAG);
        Rect   rect   = new Rect(0, 0, size, size);
        RectF  rectF  = new RectF(rect);

        canvas.drawARGB(0, 0, 0, 0);
        canvas.drawOval(rectF, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(scaled, rect, rect, paint);

        return output;
    }

    // ── Welcome dialog ────────────────────────────────────────────────────────

    private void checkAndShowWelcomeDialog(FirebaseUser user) {
        String userName = user.getDisplayName();
        if (userName == null || userName.isEmpty()) {
            String email = user.getEmail();
            userName = (email != null && !email.isEmpty())
                    ? email.split("@")[0].substring(0, 1).toUpperCase()
                    + email.split("@")[0].substring(1)
                    : "User";
        } else {
            userName = userName.split(" ")[0];
        }

        String finalUserName = userName;
        getWindow().getDecorView().postDelayed(() -> showWelcomeDialog(finalUserName), 600);
    }

    private void showWelcomeDialog(String userName) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_welcome);
        dialog.setCancelable(true);
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));

        TextView title   = dialog.findViewById(R.id.dialogTitle);
        TextView message = dialog.findViewById(R.id.dialogMessage);
        TextView button  = dialog.findViewById(R.id.dialogButton);

        title.setText("Hello, " + userName + "! 👋");
        message.setText(getGreeting() + "\n\nWelcome to Garuda Secure! Stay safe from scams.");
        button.setText("Get Started 🚀");
        button.setOnClickListener(v -> dialog.dismiss());
        dialog.show();

        View container = dialog.findViewById(R.id.dialogContainer);
        if (container != null) {
            container.setScaleX(0.8f);
            container.setScaleY(0.8f);
            container.setAlpha(0f);
            container.animate()
                    .scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(300)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }
    }

    private String getGreeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        Random random = new Random();
        String[][] greetings = {
                {"Morning hits different when you're here.", "You make mornings worth waking up for.", "Welcome back, early bird. Let's make today legendary.", "Good things happen in the morning. Like you being here.", "Rise and shine, the world's been waiting for you."},
                {"Afternoon energy just got a whole lot better.", "The best part of my afternoon just arrived.", "Right on time. The afternoon was waiting for you.", "Lunch break's over, but the real highlight just showed up.", "Perfect timing, things are about to get interesting."},
                {"Perfect timing, the evening just got interesting.", "Evenings are for good vibes and great company.", "Golden hour looks better with you around.", "The evening just got a whole lot more interesting.", "Sunset vibes and good times, let's go."},
                {"The moon is beautiful tonight, isn't it?", "Late night energy, let's make it count.", "Night owl mode activated. Welcome back.", "The stars aren't the only thing shining tonight.", "Perfect night for something legendary."}
        };
        int index = hour < 12 ? 0 : hour < 17 ? 1 : hour < 21 ? 2 : 3;
        return greetings[index][random.nextInt(greetings[index].length)];
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    protected void onResume() {
        super.onResume();
        // Intentionally empty — fragments are kept alive; no re-fetch needed.
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing()) {
            clearProfileCache();
            sCachedUserId = null;
        }
    }

    public static void markThemeJustChanged(MainActivity activity) {
        activity.prefs.edit().putBoolean(KEY_JUST_CHANGED_THEME, true).apply();
    }
}