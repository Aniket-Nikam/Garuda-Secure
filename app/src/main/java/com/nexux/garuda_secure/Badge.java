package com.nexux.garuda_secure;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

public class Badge {
    private String id;
    private String name;
    private String info;
    private String imageUrl;
    private boolean isOwned;
    private boolean isSelected;

    // Cache version - increment this when you update badge images
    private static final int CACHE_VERSION = 2; // Changed from 1 to 2

    // Default constructor required for Firebase
    public Badge() {
    }

    public Badge(String id, String name, String info, String imageUrl) {
        this.id = id;
        this.name = name;
        this.info = info;
        this.imageUrl = imageUrl;
        this.isOwned = false;
        this.isSelected = false;
    }

    // Getters
    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getInfo() {
        return info;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public boolean isOwned() {
        return isOwned;
    }

    public boolean isSelected() {
        return isSelected;
    }

    // Setters
    public void setId(String id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setInfo(String info) {
        this.info = info;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public void setOwned(boolean owned) {
        isOwned = owned;
    }

    public void setSelected(boolean selected) {
        isSelected = selected;
    }

    /**
     * Get all badges from Firebase with offline cache support
     * Automatically caches badge images for offline use
     */
    public static void getAllBadges(Context context, BadgeCallback callback) {
        BadgeCacheManager cacheManager = new BadgeCacheManager(context);

        // Check cache version and clear if outdated
        checkAndClearOldCache(context);

        cacheManager.getBadgesWithCache(callback);
    }

    /**
     * Legacy method for backward compatibility (without cache)
     */
    public static void getAllBadges(BadgeCallback callback) {
        DatabaseReference badgesRef = FirebaseDatabase.getInstance().getReference("badges");

        badgesRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<Badge> badges = new ArrayList<>();

                for (DataSnapshot badgeSnapshot : snapshot.getChildren()) {
                    Badge badge = badgeSnapshot.getValue(Badge.class);
                    if (badge != null) {
                        if (badge.getId() == null || badge.getId().isEmpty()) {
                            badge.setId(badgeSnapshot.getKey());
                        }
                        badges.add(badge);
                    }
                }

                callback.onBadgesLoaded(badges.toArray(new Badge[0]));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(error.getMessage());
            }
        });
    }

    /**
     * Check cache version and clear if outdated
     */
    private static void checkAndClearOldCache(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences("badge_cache", Context.MODE_PRIVATE);
        int cachedVersion = prefs.getInt("cache_version", 0);

        if (cachedVersion < CACHE_VERSION) {
            // Cache is outdated, clear it
            BadgeCacheManager cacheManager = new BadgeCacheManager(context);
            cacheManager.clearCache();

            // Update version
            prefs.edit().putInt("cache_version", CACHE_VERSION).apply();

            android.util.Log.d("Badge", "Cache cleared due to version update: " + cachedVersion + " -> " + CACHE_VERSION);
        }
    }

    /**
     * Force clear all badge cache (for manual refresh)
     */
    public static void clearBadgeCache(Context context) {
        BadgeCacheManager cacheManager = new BadgeCacheManager(context);
        cacheManager.clearCache();

        // Also clear Glide cache
        new Thread(() -> {
            com.bumptech.glide.Glide.get(context).clearDiskCache();
        }).start();
        com.bumptech.glide.Glide.get(context).clearMemory();

        android.util.Log.d("Badge", "All badge cache cleared");
    }

    /**
     * Get the mandatory badge ID for a given role
     * This is now dynamic - fetches from Firebase to support new roles without rebuilding APK
     * @param role User role
     * @param callback Callback with the mandatory badge ID
     */
    public static void getMandatoryBadgeForRole(String role, RoleBadgeCallback callback) {
        if (role == null || role.isEmpty()) {
            callback.onBadgeIdLoaded(null);
            return;
        }

        // First check local cache for common roles
        String localBadgeId = getLocalMandatoryBadge(role);

        // Also check Firebase for dynamic role-badge mappings
        DatabaseReference rolesRef = FirebaseDatabase.getInstance()
                .getReference("role_badge_mapping")
                .child(role.toLowerCase());

        rolesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                String badgeId = snapshot.getValue(String.class);
                // Use Firebase value if available, otherwise use local
                callback.onBadgeIdLoaded(badgeId != null ? badgeId : localBadgeId);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Fallback to local if Firebase fails
                callback.onBadgeIdLoaded(localBadgeId);
            }
        });
    }

    /**
     * Local fallback for mandatory badge mapping (works offline)
     */
    private static String getLocalMandatoryBadge(String role) {
        switch (role.toLowerCase()) {
            case "admin":
                return "admin";
            case "developer":
                return "developer";
            case "firstaccount":
                return "firstaccount";
            case "government":
            case "gov":
                return "government";
            case "pokie":
                return "pokie";
            case "verified":
                return "verified";
            case "cybersec":
                return "cybersec";
            default:
                return null;
        }
    }

    /**
     * Check if a badge is role-based (mandatory)
     * This is now dynamic - checks Firebase for role badges
     * @param badgeId Badge ID to check
     * @param callback Callback with the result
     */
    public static void isRoleBadge(String badgeId, RoleBadgeCheckCallback callback) {
        if (badgeId == null) {
            callback.onResult(false);
            return;
        }

        // First check local cache
        boolean localResult = isLocalRoleBadge(badgeId);

        // Also check Firebase for dynamic role badges
        DatabaseReference roleBadgesRef = FirebaseDatabase.getInstance()
                .getReference("role_badges")
                .child(badgeId.toLowerCase());

        roleBadgesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Boolean isRole = snapshot.getValue(Boolean.class);
                // Use Firebase value if available, otherwise use local
                callback.onResult(isRole != null ? isRole : localResult);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                // Fallback to local if Firebase fails
                callback.onResult(localResult);
            }
        });
    }

    /**
     * Local fallback for role badge check (works offline)
     */
    private static boolean isLocalRoleBadge(String badgeId) {
        switch (badgeId.toLowerCase()) {
            case "admin":
            case "developer":
            case "firstaccount":
            case "government":
            case "pokie":
            case "verified":
            case "cybersec":
                return true;
            default:
                return false;
        }
    }

    // Callback interfaces
    public interface BadgeCallback {
        void onBadgesLoaded(Badge[] badges);
        void onError(String error);
    }

    public interface RoleBadgeCallback {
        void onBadgeIdLoaded(String badgeId);
    }

    public interface RoleBadgeCheckCallback {
        void onResult(boolean isRoleBadge);
    }
}