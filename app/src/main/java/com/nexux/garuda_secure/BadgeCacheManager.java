package com.nexux.garuda_secure;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BadgeCacheManager {
    private static final String TAG = "BadgeCacheManager";
    private static final String CACHE_KEY = "cached_badges";
    private static final String CACHE_TIMESTAMP = "badges_cache_time";

    private Context context;
    private android.content.SharedPreferences cache;
    private Map<String, Bitmap> memoryCache = new HashMap<>();

    public BadgeCacheManager(Context context) {
        this.context = context;
        this.cache = context.getSharedPreferences("badge_cache", Context.MODE_PRIVATE);
    }

    /**
     * Get badges with intelligent caching and auto-sync
     * 1. Load from memory cache (instant)
     * 2. Load from disk cache (fast)
     * 3. Fetch from Firebase and cache (updates automatically)
     * 4. Downloads and caches ALL badge images for offline use
     */
    public void getBadgesWithCache(Badge.BadgeCallback callback) {
        // Step 1: Check memory cache
        if (!memoryCache.isEmpty()) {
            Log.d(TAG, "Returning from memory cache");
        }

        // Step 2: Load from disk cache immediately (for instant display)
        List<Badge> cachedBadges = loadFromCache();
        if (cachedBadges != null && !cachedBadges.isEmpty()) {
            Log.d(TAG, "Loading from disk cache: " + cachedBadges.size() + " badges");
            callback.onBadgesLoaded(cachedBadges.toArray(new Badge[0]));
        }

        // Step 3: Always fetch from Firebase to get latest badges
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

                Log.d(TAG, "Synced from Firebase: " + badges.size() + " badges");

                // Cache the new data
                cacheToLocal(badges);

                // Download and cache images for ALL badges (including new ones)
                downloadBadgeImages(badges);

                // Return fresh data
                callback.onBadgesLoaded(badges.toArray(new Badge[0]));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Firebase sync failed: " + error.getMessage());

                // Use cached data if Firebase fails (offline mode)
                List<Badge> cachedBadges = loadFromCache();
                if (cachedBadges != null && !cachedBadges.isEmpty()) {
                    Log.d(TAG, "Using cached data (offline mode)");
                    callback.onBadgesLoaded(cachedBadges.toArray(new Badge[0]));
                } else {
                    callback.onError(error.getMessage());
                }
            }
        });
    }

    /**
     * Download and cache badge images for offline use
     * Automatically downloads ANY new badge icons added to Firebase
     */
    private void downloadBadgeImages(List<Badge> badges) {
        for (Badge badge : badges) {
            String imageUrl = badge.getImageUrl();
            if (imageUrl == null || imageUrl.isEmpty()) continue;

            // Check if already cached (skip if exists)
            String cachedImage = cache.getString("badge_img_" + badge.getId(), null);
            if (cachedImage != null) {
                // Load into memory cache
                Bitmap bitmap = getCachedBadgeImage(badge.getId());
                if (bitmap != null) {
                    memoryCache.put(badge.getId(), bitmap);
                }
                continue;
            }

            // Download and cache NEW badge icon
            Log.d(TAG, "Downloading new badge icon: " + badge.getId());

            Glide.with(context)
                    .asBitmap()
                    .load(imageUrl)
                    .into(new CustomTarget<Bitmap>() {
                        @Override
                        public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                            try {
                                // Convert to base64 and cache to disk
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                resource.compress(Bitmap.CompressFormat.PNG, 100, baos);
                                byte[] imageBytes = baos.toByteArray();
                                String base64Image = Base64.encodeToString(imageBytes, Base64.DEFAULT);

                                cache.edit()
                                        .putString("badge_img_" + badge.getId(), base64Image)
                                        .apply();

                                // Store in memory cache
                                memoryCache.put(badge.getId(), resource);

                                Log.d(TAG, "✓ Cached new badge icon: " + badge.getId());
                            } catch (Exception e) {
                                Log.e(TAG, "Failed to cache image: " + badge.getId(), e);
                            }
                        }

                        @Override
                        public void onLoadCleared(@Nullable Drawable placeholder) {
                        }

                        @Override
                        public void onLoadFailed(@Nullable Drawable errorDrawable) {
                            Log.e(TAG, "Failed to download badge icon: " + badge.getId());
                        }
                    });
        }
    }

    /**
     * Get cached image as Bitmap
     * First checks memory, then disk cache
     */
    public Bitmap getCachedBadgeImage(String badgeId) {
        // Check memory cache first
        if (memoryCache.containsKey(badgeId)) {
            return memoryCache.get(badgeId);
        }

        // Check disk cache
        String base64Image = cache.getString("badge_img_" + badgeId, null);
        if (base64Image == null) return null;

        try {
            byte[] decodedBytes = Base64.decode(base64Image, Base64.DEFAULT);
            Bitmap bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.length);

            // Store in memory cache for next time
            if (bitmap != null) {
                memoryCache.put(badgeId, bitmap);
            }

            return bitmap;
        } catch (Exception e) {
            Log.e(TAG, "Failed to decode cached image: " + badgeId, e);
            return null;
        }
    }

    /**
     * Load badges from local cache
     */
    private List<Badge> loadFromCache() {
        String cachedData = cache.getString(CACHE_KEY, null);

        if (cachedData == null) {
            return null;
        }

        try {
            JSONArray jsonArray = new JSONArray(cachedData);
            List<Badge> badges = new ArrayList<>();

            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject json = jsonArray.getJSONObject(i);

                Badge badge = new Badge();
                badge.setId(json.getString("id"));
                badge.setName(json.getString("name"));
                badge.setInfo(json.getString("info"));
                badge.setImageUrl(json.getString("imageUrl"));

                badges.add(badge);
            }

            return badges;
        } catch (Exception e) {
            Log.e(TAG, "Failed to parse cached badges", e);
            return null;
        }
    }

    /**
     * Cache badges locally
     */
    private void cacheToLocal(List<Badge> badges) {
        try {
            JSONArray jsonArray = new JSONArray();

            for (Badge badge : badges) {
                JSONObject json = new JSONObject();
                json.put("id", badge.getId());
                json.put("name", badge.getName());
                json.put("info", badge.getInfo());
                json.put("imageUrl", badge.getImageUrl());
                jsonArray.put(json);
            }

            cache.edit()
                    .putString(CACHE_KEY, jsonArray.toString())
                    .putLong(CACHE_TIMESTAMP, System.currentTimeMillis())
                    .apply();

            Log.d(TAG, "✓ Cached " + badges.size() + " badges to disk");
        } catch (Exception e) {
            Log.e(TAG, "Failed to cache badges", e);
        }
    }

    /**
     * Clear all cached data (useful for testing)
     */
    public void clearCache() {
        cache.edit().clear().apply();
        memoryCache.clear();
        Log.d(TAG, "All cache cleared");
    }

    /**
     * Clear only image cache (keeps badge data)
     */
    public void clearImageCache() {
        android.content.SharedPreferences.Editor editor = cache.edit();
        Map<String, ?> allPrefs = cache.getAll();

        for (String key : allPrefs.keySet()) {
            if (key.startsWith("badge_img_")) {
                editor.remove(key);
            }
        }

        editor.apply();
        memoryCache.clear();
        Log.d(TAG, "Image cache cleared");
    }
}