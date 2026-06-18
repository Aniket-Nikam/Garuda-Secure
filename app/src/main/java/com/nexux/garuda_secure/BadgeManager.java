package com.nexux.garuda_secure;

import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

public class BadgeManager {
    private static final String TAG = "BadgeManager";
    private static final String BADGES_PATH = "badges";

    private DatabaseReference badgesRef;

    public interface BadgeLoadListener {
        void onBadgesLoaded(List<Badge> badges);
        void onError(String error);
    }

    public BadgeManager() {
        FirebaseDatabase database = FirebaseDatabase.getInstance();
        badgesRef = database.getReference(BADGES_PATH);
    }

    /**
     * Fetch all badges from Firebase
     * All badge data (name, info, imageUrl) is stored in Firebase
     */
    public void getAllBadges(BadgeLoadListener listener) {
        badgesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<Badge> badges = new ArrayList<>();

                for (DataSnapshot badgeSnapshot : snapshot.getChildren()) {
                    Badge badge = badgeSnapshot.getValue(Badge.class);
                    if (badge != null) {
                        // Ensure ID is set from the key if not already set
                        if (badge.getId() == null || badge.getId().isEmpty()) {
                            badge.setId(badgeSnapshot.getKey());
                        }
                        badges.add(badge);
                    }
                }

                Log.d(TAG, "Loaded " + badges.size() + " badges from Firebase");
                listener.onBadgesLoaded(badges);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load badges: " + error.getMessage());
                listener.onError(error.getMessage());
            }
        });
    }

    /**
     * Fetch all badges with real-time updates
     */
    public void getAllBadgesRealtime(BadgeLoadListener listener) {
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

                Log.d(TAG, "Real-time update: " + badges.size() + " badges");
                listener.onBadgesLoaded(badges);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Real-time listener cancelled: " + error.getMessage());
                listener.onError(error.getMessage());
            }
        });
    }

    /**
     * Fetch a specific badge by ID from Firebase
     */
    public void getBadgeById(String badgeId, BadgeLoadListener listener) {
        badgesRef.child(badgeId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Badge badge = snapshot.getValue(Badge.class);
                List<Badge> badges = new ArrayList<>();
                if (badge != null) {
                    if (badge.getId() == null || badge.getId().isEmpty()) {
                        badge.setId(snapshot.getKey());
                    }
                    badges.add(badge);
                }
                listener.onBadgesLoaded(badges);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load badge: " + error.getMessage());
                listener.onError(error.getMessage());
            }
        });
    }

    /**
     * Add or update a badge in Firebase
     * Used by admins to manage badge data
     */
    public void saveBadge(Badge badge, OnCompleteListener listener) {
        if (badge.getId() == null || badge.getId().isEmpty()) {
            listener.onError("Badge ID cannot be empty");
            return;
        }

        badgesRef.child(badge.getId()).setValue(badge)
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "Badge saved: " + badge.getId());
                    listener.onSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to save badge: " + badge.getId(), e);
                    listener.onError(e.getMessage());
                });
    }

    /**
     * Delete a badge from Firebase
     */
    public void deleteBadge(String badgeId, OnCompleteListener listener) {
        badgesRef.child(badgeId).removeValue()
                .addOnSuccessListener(aVoid -> {
                    Log.d(TAG, "Badge deleted: " + badgeId);
                    listener.onSuccess();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Failed to delete badge: " + badgeId, e);
                    listener.onError(e.getMessage());
                });
    }

    public interface OnCompleteListener {
        void onSuccess();
        void onError(String error);
    }
}