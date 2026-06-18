package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.SimpleTarget;
import com.bumptech.glide.request.transition.Transition;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ProfileFragment extends Fragment {

    private static final String TAG = "ProfileFragment";

    private FirebaseAuth mAuth;
    private DatabaseReference userRef, postsRef, savedRef, retweetsRef;

    private ShapeableImageView profileImage;
    private TextView usernameText, displayName, bioText, joinDateText;
    private TextView toolbarTitle, toolbarPostsCount;
    private MaterialButton editProfileButton;
    private ImageView settingsButton;

    private TextView postsCount, savedCount, retweetCount;
    private View postsSection, savedSection, retweetSection;

    private TabLayout contentTabs;
    private ViewPager2 contentViewPager;

    // Badge UI elements
    private MaterialButton btnManageBadges;
    private LinearLayout profileBadgeContainer;
    private RecyclerView recyclerAllBadges;
    private TextView noEarnedBadgesText;

    private int totalPosts = 0;
    private int totalSaved = 0;
    private int totalRetweets = 0;
    private String currentUserId;

    private List<String> selectedBadgeIds = new ArrayList<>();
    private Map<String, Boolean> ownedBadges = new HashMap<>();
    private String userRole = "user"; // Default role
    private String mandatoryBadgeId = null; // Role-based mandatory badge

    private PagerSnapHelper badgeSnapHelper;
    private BadgeAdapter badgeAdapter;

    private SharedPreferences profileCache;

    private ValueEventListener profileListener;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        mAuth = FirebaseAuth.getInstance();
        FirebaseUser user = mAuth.getCurrentUser();
        if (user != null) {
            currentUserId = user.getUid();
        }

        // Initialize SharedPreferences for caching
        profileCache = requireContext().getSharedPreferences("profile_cache_" + currentUserId, Context.MODE_PRIVATE);

        initializeViews(view);

        // Load from cache first (instant)
        loadCachedProfile();

        // Setup real-time listener for profile updates
        setupProfileListener();

        loadUserStats();
        setupClickListeners();
        setupTabs();

        return view;
    }

    private void initializeViews(View view) {
        profileImage = view.findViewById(R.id.profileImage);
        usernameText = view.findViewById(R.id.usernameText);
        displayName = view.findViewById(R.id.displayName);
        bioText = view.findViewById(R.id.bioText);
        joinDateText = view.findViewById(R.id.joinDateText);
        editProfileButton = view.findViewById(R.id.editProfileButton);
        settingsButton = view.findViewById(R.id.settingsButton);

        toolbarTitle = view.findViewById(R.id.toolbarTitle);
        toolbarPostsCount = view.findViewById(R.id.toolbarPostsCount);

        postsCount = view.findViewById(R.id.postsCount);
        savedCount = view.findViewById(R.id.savedCount);
        retweetCount = view.findViewById(R.id.retweetCount);

        postsSection = view.findViewById(R.id.postsSection);
        savedSection = view.findViewById(R.id.savedSection);
        retweetSection = view.findViewById(R.id.retweetSection);

        contentTabs = view.findViewById(R.id.contentTabs);
        contentViewPager = view.findViewById(R.id.contentViewPager);

        // Badge UI elements
//        btnManageBadges = view.findViewById(R.id.btnManageBadges);
        profileBadgeContainer = view.findViewById(R.id.profileBadgeContainer);
        recyclerAllBadges = view.findViewById(R.id.recyclerAllBadges);
        noEarnedBadgesText = view.findViewById(R.id.noEarnedBadgesText);
    }

// Replace the setupProfileListener method in ProfileFragment.java

    private void setupProfileListener() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        userRef = FirebaseDatabase.getInstance().getReference("users").child(currentUserId);

        // Remove old listener first (CRITICAL)
        if (profileListener != null) {
            userRef.removeEventListener(profileListener);
        }

        profileListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    ProfileData data = new ProfileData();

                    // Username
                    String username = snapshot.child("username").getValue(String.class);
                    if (username == null || username.isEmpty()) {
                        username = user.getEmail() != null ? user.getEmail().split("@")[0] : "user";
                    }
                    data.username = username;
                    usernameText.setText("@" + username);

                    // Display Name
                    String name = snapshot.child("name").getValue(String.class);
                    if (name == null || name.isEmpty()) {
                        name = user.getDisplayName() != null ? user.getDisplayName() : username;
                    }
                    data.name = name;
                    displayName.setText(name);
                    toolbarTitle.setText(name);

                    // Bio
                    String bio = snapshot.child("bio").getValue(String.class);
                    data.bio = bio;
                    if (bio != null && !bio.isEmpty()) {
                        bioText.setText(bio);
                    } else {
                        bioText.setText("No bio yet.");
                    }

                    // Join Date
                    Long joinTimestamp = snapshot.child("joinDate").getValue(Long.class);
                    if (joinTimestamp != null) {
                        SimpleDateFormat sdf = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());
                        data.joinDate = "Joined " + sdf.format(new Date(joinTimestamp));
                    } else {
                        Long createdAt = snapshot.child("createdAt").getValue(Long.class);
                        if (createdAt != null) {
                            SimpleDateFormat sdf = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());
                            data.joinDate = "Joined " + sdf.format(new Date(createdAt));
                        } else {
                            data.joinDate = "Joined recently";
                        }
                    }
                    joinDateText.setText(data.joinDate);

                    // Profile Image
                    String photoUrl = snapshot.child("profileImageUrl").getValue(String.class);
                    if (photoUrl == null || photoUrl.isEmpty()) {
                        photoUrl = user.getPhotoUrl() != null ? user.getPhotoUrl().toString() : "";
                    }
                    data.profileImageUrl = photoUrl;

                    if (!photoUrl.isEmpty()) {
                        loadAndCacheImage(photoUrl, data);
                    } else {
                        profileImage.setImageResource(R.drawable.ic_profile);
                        data.profileImageBase64 = null;
                    }

                    // Load user role
                    String newRole = snapshot.child("role").getValue(String.class);
                    if (newRole == null || newRole.isEmpty()) {
                        newRole = "user";
                    }

                    userRole = newRole;
                    data.role = userRole;

                    // Load owned badges
                    ownedBadges.clear();
                    if (snapshot.child("badges").child("owned").exists()) {
                        for (DataSnapshot badgeSnap : snapshot.child("badges").child("owned").getChildren()) {
                            String badgeId = badgeSnap.getKey();
                            Boolean isOwned = badgeSnap.getValue(Boolean.class);
                            if (badgeId != null && isOwned != null && isOwned) {
                                ownedBadges.put(badgeId, true);
                            }
                        }
                    }

                    data.ownedBadges = new HashMap<>(ownedBadges);

                    // Load selected badges
                    selectedBadgeIds.clear();
                    if (snapshot.child("badges").child("display").exists()) {
                        for (DataSnapshot badgeSnap : snapshot.child("badges").child("display").getChildren()) {
                            String badgeId = badgeSnap.getValue(String.class);
                            if (badgeId != null && !selectedBadgeIds.contains(badgeId)) {
                                selectedBadgeIds.add(badgeId);
                            }
                        }
                    }

                    data.selectedBadgeIds = new ArrayList<>(selectedBadgeIds);

                    // Get mandatory badge
                    Badge.getMandatoryBadgeForRole(userRole, new Badge.RoleBadgeCallback() {
                        @Override
                        public void onBadgeIdLoaded(String badgeId) {
                            mandatoryBadgeId = badgeId;

                            if (mandatoryBadgeId != null) {
                                // Add to owned badges
                                ownedBadges.put(mandatoryBadgeId, true);

                                // CRITICAL FIX: Remove ALL occurrences of mandatory badge first
                                selectedBadgeIds.removeAll(java.util.Collections.singleton(mandatoryBadgeId));

                                // Then add it ONCE at the beginning
                                selectedBadgeIds.add(0, mandatoryBadgeId);

                                Log.d(TAG, "Mandatory badge added: " + mandatoryBadgeId);
                                Log.d(TAG, "Final selectedBadgeIds: " + selectedBadgeIds.toString());
                            }

                            cacheProfileData(data);
                            displayProfileBadges();
                            displayAllEarnedBadges();
                        }
                    });
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(requireContext(), "Failed to load profile", Toast.LENGTH_SHORT).show();
            }
        };

        // Use addListenerForSingleValueEvent for initial load, then addValueEventListener for updates
        userRef.addValueEventListener(profileListener);
    }

    private void loadCachedProfile() {
        String cachedData = profileCache.getString("profile_data", null);
        if (cachedData != null) {
            try {
                ProfileData data = parseProfileData(cachedData);
                displayCachedProfile(data);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private ProfileData parseProfileData(String jsonString) {
        try {
            JSONObject json = new JSONObject(jsonString);
            ProfileData data = new ProfileData();

            data.username = json.optString("username", "");
            data.name = json.optString("name", "");
            data.bio = json.optString("bio", "");
            data.joinDate = json.optString("joinDate", "");
            data.profileImageUrl = json.optString("profileImageUrl", "");
            data.profileImageBase64 = json.optString("profileImageBase64", "");
            data.role = json.optString("role", "user");

            // Parse owned badges
            if (json.has("ownedBadges")) {
                JSONObject badgesObj = json.getJSONObject("ownedBadges");
                data.ownedBadges = new HashMap<>();
                Iterator<String> keys = badgesObj.keys();
                while (keys.hasNext()) {
                    String key = keys.next();
                    data.ownedBadges.put(key, badgesObj.getBoolean(key));
                }
            }

            // Parse selected badge IDs
            if (json.has("selectedBadgeIds")) {
                JSONArray badgeArray = json.getJSONArray("selectedBadgeIds");
                data.selectedBadgeIds = new ArrayList<>();
                for (int i = 0; i < badgeArray.length(); i++) {
                    data.selectedBadgeIds.add(badgeArray.getString(i));
                }
            }

            return data;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    private void displayCachedProfile(ProfileData data) {
        if (data == null) return;

        usernameText.setText("@" + data.username);
        displayName.setText(data.name);
        toolbarTitle.setText(data.name);
        bioText.setText(data.bio != null && !data.bio.isEmpty() ? data.bio : "No bio yet.");
        joinDateText.setText(data.joinDate);

        // Load cached profile image from base64
        if (data.profileImageBase64 != null && !data.profileImageBase64.isEmpty()) {
            try {
                byte[] decodedBytes = Base64.decode(data.profileImageBase64, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.length);
                profileImage.setImageBitmap(bitmap);
            } catch (Exception e) {
                e.printStackTrace();
                profileImage.setImageResource(R.drawable.ic_profile);
            }
        } else {
            profileImage.setImageResource(R.drawable.ic_profile);
        }

        if (data.ownedBadges != null) {
            ownedBadges = data.ownedBadges;
        }
        if (data.selectedBadgeIds != null) {
            selectedBadgeIds = data.selectedBadgeIds;
        }
        userRole = data.role != null ? data.role : "user";

        // Get mandatory badge ID from Firebase with callback
        Badge.getMandatoryBadgeForRole(userRole, new Badge.RoleBadgeCallback() {
            @Override
            public void onBadgeIdLoaded(String badgeId) {
                mandatoryBadgeId = badgeId;

                // Now display badges after mandatory badge ID is loaded
                displayProfileBadges();
                displayAllEarnedBadges();
            }
        });
    }

    private void loadAndCacheImage(String imageUrl, ProfileData data) {
        Glide.with(requireContext())
                .asBitmap()
                .load(imageUrl)
                .circleCrop()
                .placeholder(R.drawable.ic_profile)
                .error(R.drawable.ic_profile)
                .into(new SimpleTarget<Bitmap>() {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                        profileImage.setImageBitmap(resource);

                        // Convert bitmap to base64 and cache it
                        try {
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            resource.compress(Bitmap.CompressFormat.JPEG, 80, baos);
                            byte[] imageBytes = baos.toByteArray();
                            String base64Image = Base64.encodeToString(imageBytes, Base64.DEFAULT);
                            data.profileImageBase64 = base64Image;
                            cacheProfileData(data);
                        } catch (Exception e) {
                            e.printStackTrace();
                            cacheProfileData(data);
                        }
                    }

                    @Override
                    public void onLoadFailed(@Nullable android.graphics.drawable.Drawable errorDrawable) {
                        profileImage.setImageResource(R.drawable.ic_profile);
                        data.profileImageBase64 = null;
                        cacheProfileData(data);
                    }
                });
    }

    private void cacheProfileData(ProfileData data) {
        try {
            JSONObject json = new JSONObject();
            json.put("username", data.username);
            json.put("name", data.name);
            json.put("bio", data.bio);
            json.put("joinDate", data.joinDate);
            json.put("profileImageUrl", data.profileImageUrl);
            json.put("profileImageBase64", data.profileImageBase64);
            json.put("role", data.role);

            // Store owned badges
            if (data.ownedBadges != null) {
                JSONObject badgesObj = new JSONObject();
                for (Map.Entry<String, Boolean> entry : data.ownedBadges.entrySet()) {
                    badgesObj.put(entry.getKey(), entry.getValue());
                }
                json.put("ownedBadges", badgesObj);
            }

            // Store selected badge IDs
            if (data.selectedBadgeIds != null) {
                JSONArray badgeArray = new JSONArray();
                for (String id : data.selectedBadgeIds) {
                    badgeArray.put(id);
                }
                json.put("selectedBadgeIds", badgeArray);
            }

            profileCache.edit()
                    .putString("profile_data", json.toString())
                    .putLong("last_update", System.currentTimeMillis())
                    .apply();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

// Replace displayProfileBadges in ProfileFragment.java

// Replace the displayProfileBadges method in ProfileFragment.java

    private void displayProfileBadges() {
        Log.d(TAG, "displayProfileBadges called");
        Log.d(TAG, "selectedBadgeIds: " + selectedBadgeIds.toString());
        Log.d(TAG, "mandatoryBadgeId: " + mandatoryBadgeId);

        profileBadgeContainer.removeAllViews();

        if (selectedBadgeIds.isEmpty()) {
            Log.d(TAG, "No selected badges, hiding container");
            profileBadgeContainer.setVisibility(View.GONE);
            return;
        }

        profileBadgeContainer.setVisibility(View.VISIBLE);

        Badge.getAllBadges(requireContext(), new Badge.BadgeCallback() {
            @Override
            public void onBadgesLoaded(Badge[] allBadges) {
                Log.d(TAG, "All badges loaded: " + allBadges.length);

                // Use a Set to track which badges we've already displayed
                java.util.Set<String> displayedBadges = new java.util.HashSet<>();

                // Display up to 2 UNIQUE badges (mandatory + 1 optional)
                for (int i = 0; i < selectedBadgeIds.size() && displayedBadges.size() < 2; i++) {
                    String badgeId = selectedBadgeIds.get(i);

                    // Skip if already displayed
                    if (displayedBadges.contains(badgeId)) {
                        Log.d(TAG, "Skipping duplicate badge: " + badgeId);
                        continue;
                    }

                    Log.d(TAG, "Looking for badge: " + badgeId);
                    Badge badge = findBadgeById(allBadges, badgeId);

                    if (badge != null) {
                        Log.d(TAG, "Found badge: " + badge.getName());

                        ImageView badgeView = new ImageView(requireContext());
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                                dpToPx(20), dpToPx(20));
                        params.setMargins(dpToPx(4), 0, 0, 0);
                        badgeView.setLayoutParams(params);
                        badgeView.setScaleType(ImageView.ScaleType.CENTER_CROP);

                        Glide.with(requireContext())
                                .load(badge.getImageUrl())
                                .placeholder(R.drawable.ic_profile)
                                .error(R.drawable.ic_profile)
                                .circleCrop()
                                .into(badgeView);

                        final Badge clickedBadge = badge;
                        badgeView.setOnClickListener(v -> showBadgeDetailDialog(clickedBadge));

                        profileBadgeContainer.addView(badgeView);
                        displayedBadges.add(badgeId); // Mark as displayed
                        Log.d(TAG, "Badge view added: " + badgeId);
                    } else {
                        Log.w(TAG, "Badge not found: " + badgeId);
                    }
                }
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "Failed to load badges: " + error);
                profileBadgeContainer.setVisibility(View.GONE);
            }
        });
    }

// Replace displayAllEarnedBadges in ProfileFragment.java

    private void displayAllEarnedBadges() {
        Log.d(TAG, "displayAllEarnedBadges called");

        int earnedCount = 0;
        for (Map.Entry<String, Boolean> entry : ownedBadges.entrySet()) {
            if (entry.getValue()) {
                earnedCount++;
            }
        }

        Log.d(TAG, "Earned badge count: " + earnedCount);

        if (earnedCount == 0) {
            recyclerAllBadges.setVisibility(View.GONE);
            noEarnedBadgesText.setVisibility(View.VISIBLE);
            noEarnedBadgesText.setText("No badges earned yet");

            if (badgeSnapHelper != null) {
                badgeSnapHelper.attachToRecyclerView(null);
                badgeSnapHelper = null;
            }
            return;
        }

        recyclerAllBadges.setVisibility(View.VISIBLE);
        noEarnedBadgesText.setVisibility(View.GONE);

        // Use cached badges
        Badge.getAllBadges(requireContext(), new Badge.BadgeCallback() {
            @Override
            public void onBadgesLoaded(Badge[] allBadges) {
                List<Badge> earnedBadgesList = new ArrayList<>();

                for (Badge badge : allBadges) {
                    if (ownedBadges.containsKey(badge.getId()) && ownedBadges.get(badge.getId())) {
                        Badge b = new Badge(
                                badge.getId(),
                                badge.getName(),
                                badge.getInfo(),
                                badge.getImageUrl()
                        );
                        b.setOwned(true);
                        b.setSelected(selectedBadgeIds.contains(badge.getId()));
                        earnedBadgesList.add(b);
                    }
                }

                if (badgeSnapHelper == null) {
                    badgeSnapHelper = new PagerSnapHelper();
                }

                if (!(recyclerAllBadges.getLayoutManager() instanceof LinearLayoutManager)) {
                    LinearLayoutManager layoutManager = new LinearLayoutManager(
                            requireContext(),
                            LinearLayoutManager.HORIZONTAL,
                            false
                    );
                    recyclerAllBadges.setLayoutManager(layoutManager);
                }

                if (badgeAdapter == null) {
                    badgeAdapter = new BadgeAdapter(earnedBadgesList, requireContext(), false, mandatoryBadgeId, badge -> {
                        showBadgeDetailDialog(badge);
                    });
                    recyclerAllBadges.setAdapter(badgeAdapter);
                    badgeSnapHelper.attachToRecyclerView(recyclerAllBadges);

                    int sidePadding = dpToPx(16);
                    recyclerAllBadges.setClipToPadding(false);
                    recyclerAllBadges.setPadding(sidePadding, dpToPx(4), sidePadding, dpToPx(4));

                    recyclerAllBadges.addItemDecoration(
                            new HorizontalSpacingItemDecoration(dpToPx(12))
                    );
                } else {
                    badgeAdapter.updateBadges(earnedBadgesList);
                }
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "Failed to load badges: " + error);
                recyclerAllBadges.setVisibility(View.GONE);
                noEarnedBadgesText.setVisibility(View.VISIBLE);
                noEarnedBadgesText.setText("Failed to load badges");
            }
        });
    }
    // Keep your existing helper method


//    private void displayAllEarnedBadges() {
//        // Count earned badges (including mandatory)
//        int earnedCount = 0;
//        for (Map.Entry<String, Boolean> entry : ownedBadges.entrySet()) {
//            if (entry.getValue()) {
//                earnedCount++;
//            }
//        }
//
//        if (earnedCount == 0) {
//            recyclerAllBadges.setVisibility(View.GONE);
//            noEarnedBadgesText.setVisibility(View.VISIBLE);
//            noEarnedBadgesText.setText("No badges earned yet");
//
//            if (badgeSnapHelper != null) {
//                badgeSnapHelper.attachToRecyclerView(null);
//                badgeSnapHelper = null;
//            }
//            return;
//        }
//
//        recyclerAllBadges.setVisibility(View.VISIBLE);
//        noEarnedBadgesText.setVisibility(View.GONE);
//
//        // Fetch badges from Firebase
//        Badge.getAllBadges(new Badge.BadgeCallback() {
//            @Override
//            public void onBadgesLoaded(Badge[] allBadges) {
//                List<Badge> earnedBadgesList = new ArrayList<>();
//
//                // Add all earned badges to display
//                for (Badge badge : allBadges) {
//                    if (ownedBadges.containsKey(badge.getId()) && ownedBadges.get(badge.getId())) {
//                        Badge b = new Badge(
//                                badge.getId(),
//                                badge.getName(),
//                                badge.getInfo(),
//                                badge.getImageUrl()
//                        );
//                        b.setOwned(true);
//                        b.setSelected(selectedBadgeIds.contains(badge.getId()));
//                        earnedBadgesList.add(b);
//                    }
//                }
//
//                // Setup RecyclerView on UI thread
//                if (badgeSnapHelper == null) {
//                    badgeSnapHelper = new PagerSnapHelper();
//                }
//
//                if (!(recyclerAllBadges.getLayoutManager() instanceof LinearLayoutManager)) {
//                    LinearLayoutManager layoutManager = new LinearLayoutManager(
//                            requireContext(),
//                            LinearLayoutManager.HORIZONTAL,
//                            false
//                    );
//                    recyclerAllBadges.setLayoutManager(layoutManager);
//                }
//
//                if (badgeAdapter == null) {
//                    badgeAdapter = new BadgeAdapter(earnedBadgesList, requireContext(), false, mandatoryBadgeId, badge -> {
//                        // Badge click listener
//                        showBadgeDetailDialog(badge);
//                    });
//                    recyclerAllBadges.setAdapter(badgeAdapter);
//                    badgeSnapHelper.attachToRecyclerView(recyclerAllBadges);
//
//                    int sidePadding = dpToPx(16);
//                    recyclerAllBadges.setClipToPadding(false);
//                    recyclerAllBadges.setPadding(sidePadding, dpToPx(4), sidePadding, dpToPx(4));
//
//                    recyclerAllBadges.addItemDecoration(
//                            new HorizontalSpacingItemDecoration(dpToPx(12))
//                    );
//                } else {
//                    badgeAdapter.updateBadges(earnedBadgesList);
//                }
//            }
//
//            @Override
//            public void onError(String error) {
//                Log.e("ProfileFragment", "Failed to load badges: " + error);
//
//                // Show error state
//                recyclerAllBadges.setVisibility(View.GONE);
//                noEarnedBadgesText.setVisibility(View.VISIBLE);
//                noEarnedBadgesText.setText("Failed to load badges");
//
//                // Optionally notify user
//                // Toast.makeText(requireContext(), "Failed to load badges", Toast.LENGTH_SHORT).show();
//            }
//        });
//    }

    private void showBadgeDetailDialog(Badge badge) {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_badge_detail);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        ImageView badgeImageDetail = dialog.findViewById(R.id.badgeImageDetail);
        TextView badgeNameDetail = dialog.findViewById(R.id.badgeNameDetail);
        TextView badgeInfoDetail = dialog.findViewById(R.id.badgeInfoDetail);
        MaterialButton btnCloseBadgeDetail = dialog.findViewById(R.id.btnCloseBadgeDetail);

        // Load badge image
        Glide.with(requireContext())
                .load(badge.getImageUrl())
                .placeholder(R.drawable.ic_profile)
                .error(R.drawable.ic_profile)
                .into(badgeImageDetail);

        badgeNameDetail.setText(badge.getName());
        badgeInfoDetail.setText(badge.getInfo());

        btnCloseBadgeDetail.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    private Badge findBadgeById(Badge[] badges, String id) {
        for (Badge badge : badges) {
            if (badge.getId().equals(id)) {
                return badge;
            }
        }
        return null;
    }

    private int dpToPx(int dp) {
        float density = requireContext().getResources().getDisplayMetrics().density;
        return (int) (dp * density);
    }

    private void loadUserStats() {
        if (currentUserId == null) return;

        // Load cached stats first
        int cachedPosts = profileCache.getInt("total_posts", 0);
        int cachedSaved = profileCache.getInt("total_saved", 0);
        int cachedRetweets = profileCache.getInt("total_retweets", 0);

        postsCount.setText(String.valueOf(cachedPosts));
        savedCount.setText(String.valueOf(cachedSaved));
        retweetCount.setText(String.valueOf(cachedRetweets));
        toolbarPostsCount.setText(cachedPosts + (cachedPosts == 1 ? " post" : " posts"));

        // Update from Firebase
        postsRef = FirebaseDatabase.getInstance().getReference("community_posts");
        postsRef.orderByChild("userId").equalTo(currentUserId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        totalPosts = (int) snapshot.getChildrenCount();
                        postsCount.setText(String.valueOf(totalPosts));
                        toolbarPostsCount.setText(totalPosts + (totalPosts == 1 ? " post" : " posts"));
                        profileCache.edit().putInt("total_posts", totalPosts).apply();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                    }
                });

        savedRef = FirebaseDatabase.getInstance().getReference("saved_posts").child(currentUserId);
        savedRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                totalSaved = (int) snapshot.getChildrenCount();
                savedCount.setText(String.valueOf(totalSaved));
                profileCache.edit().putInt("total_saved", totalSaved).apply();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        });

        retweetsRef = FirebaseDatabase.getInstance().getReference("retweets").child(currentUserId);
        retweetsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                totalRetweets = (int) snapshot.getChildrenCount();
                retweetCount.setText(String.valueOf(totalRetweets));
                profileCache.edit().putInt("total_retweets", totalRetweets).apply();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
            }
        });
    }

    private void setupClickListeners() {
        settingsButton.setOnClickListener(v -> {
            if (getActivity() != null) {
                getActivity().getSupportFragmentManager().beginTransaction()
                        .replace(R.id.fragment_container, new SettingsFragment())
                        .addToBackStack(null)
                        .commit();
            }
        });

        editProfileButton.setOnClickListener(v -> {
            Toast.makeText(requireContext(), "Edit profile coming soon", Toast.LENGTH_SHORT).show();
        });

        profileImage.setOnClickListener(v -> {
            Toast.makeText(requireContext(), "View full profile picture", Toast.LENGTH_SHORT).show();
        });

        postsSection.setOnClickListener(v -> contentTabs.selectTab(contentTabs.getTabAt(0)));
        savedSection.setOnClickListener(v -> contentTabs.selectTab(contentTabs.getTabAt(1)));
        retweetSection.setOnClickListener(v -> contentTabs.selectTab(contentTabs.getTabAt(2)));

        // COMMENTED OUT - Will implement later
        // if (btnManageBadges != null) {
        //     btnManageBadges.setOnClickListener(v -> showBadgeSelectionDialog());
        // }
    }

    // COMMENTED OUT - Badge selection dialog (will implement later)
    /*
    private void showBadgeSelectionDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_badge_selection);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        RecyclerView recyclerBadges = dialog.findViewById(R.id.recyclerBadges);
        ImageView btnClose = dialog.findViewById(R.id.btnCloseBadgeDialog);
        MaterialButton btnCancel = dialog.findViewById(R.id.btnCancelBadges);
        MaterialButton btnSave = dialog.findViewById(R.id.btnSaveBadges);
        TextView dialogSubtitle = dialog.findViewById(R.id.dialogSubtitle);

        // ... rest of the dialog logic

        dialog.show();
    }

    private void saveBadgeSelection(List<Badge> selectedBadges) {
        // ... badge saving logic
    }
    */

    private void setupTabs() {
        ProfileContentAdapter adapter = new ProfileContentAdapter(this, currentUserId);
        contentViewPager.setAdapter(adapter);

        new TabLayoutMediator(contentTabs, contentViewPager,
                (tab, position) -> {
                    switch (position) {
                        case 0:
                            tab.setText("Posts");
                            break;
                        case 1:
                            tab.setText("Saved");
                            break;
                        case 2:
                            tab.setText("Retweets");
                            break;
                    }
                }).attach();
    }





    // ProfileData class for caching
    private static class ProfileData {
        String username;
        String name;
        String bio;
        String joinDate;
        String profileImageUrl;
        String profileImageBase64;
        String role;
        Map<String, Boolean> ownedBadges;
        List<String> selectedBadgeIds;
    }


    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Remove listener to prevent memory leaks
        if (userRef != null && profileListener != null) {
            userRef.removeEventListener(profileListener);
        }
    }

    public void forceRefresh() {
        // Force refresh stats
        loadUserStats();
    }



    private static class ProfileContentAdapter extends FragmentStateAdapter {
        private final String userId;

        public ProfileContentAdapter(@NonNull Fragment fragment, String userId) {
            super(fragment);
            this.userId = userId;
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            switch (position) {
                case 0:
                    return UserPostsTabFragment.newInstance(userId);
                case 1:
                    return SavedPostsTabFragment.newInstance(userId);
                case 2:
                    return RetweetsTabFragment.newInstance(userId);
                default:
                    return UserPostsTabFragment.newInstance(userId);
            }
        }

        @Override
        public int getItemCount() {
            return 3;
        }
    }

    // Add this to your ProfileFragment.java - Replace the UserPostsTabFragment class

    public static class UserPostsTabFragment extends Fragment {
        private static final String TAG = "UserPostsTab";
        private String userId;
        private RecyclerView recyclerView;
        private View emptyView;
        private PostAdapter adapter;
        private List<Post> posts = new ArrayList<>();
        private Map<String, String> userRoles = new HashMap<>();

        public static UserPostsTabFragment newInstance(String userId) {
            UserPostsTabFragment fragment = new UserPostsTabFragment();
            Bundle args = new Bundle();
            args.putString("userId", userId);
            fragment.setArguments(args);
            return fragment;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (getArguments() != null) {
                userId = getArguments().getString("userId");
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.fragment_tab_posts, container, false);
            recyclerView = view.findViewById(R.id.postsRecyclerView);
            emptyView = view.findViewById(R.id.emptyView);

            recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
            adapter = new PostAdapter(posts, requireContext(), null, userRoles);
            recyclerView.setAdapter(adapter);

            loadUserPosts();

            return view;
        }

        private void loadUserPosts() {
            DatabaseReference postsRef = FirebaseDatabase.getInstance()
                    .getReference("community_posts");

            postsRef.orderByChild("userId").equalTo(userId)
                    .addValueEventListener(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            posts.clear();

                            Log.d(TAG, "Loading posts for user: " + userId);
                            Log.d(TAG, "Total posts found: " + snapshot.getChildrenCount());

                            for (DataSnapshot postSnapshot : snapshot.getChildren()) {
                                try {
                                    Post post = postSnapshot.getValue(Post.class);
                                    if (post != null) {
                                        post.setPostId(postSnapshot.getKey());
                                        loadUserRole(post.getUserId());
                                        posts.add(post);
                                    }
                                } catch (Exception e) {
                                    Log.e(TAG, "Error parsing post: " + e.getMessage());
                                }
                            }

                            // Sort by timestamp (newest first)
                            posts.sort((p1, p2) -> Long.compare(p2.getTimestamp(), p1.getTimestamp()));

                            Log.d(TAG, "Posts loaded: " + posts.size());

                            adapter.notifyDataSetChanged();

                            if (posts.isEmpty()) {
                                recyclerView.setVisibility(View.GONE);
                                emptyView.setVisibility(View.VISIBLE);
                            } else {
                                recyclerView.setVisibility(View.VISIBLE);
                                emptyView.setVisibility(View.GONE);
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.e(TAG, "Failed to load posts: " + error.getMessage());
                            emptyView.setVisibility(View.VISIBLE);
                        }
                    });
        }

        private void loadUserRole(String userId) {
            if (userRoles.containsKey(userId)) {
                return;
            }

            DatabaseReference usersRef = FirebaseDatabase.getInstance()
                    .getReference("users");

            usersRef.child(userId).child("role")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String role = snapshot.getValue(String.class);
                            if (role != null) {
                                userRoles.put(userId, role);
                                adapter.notifyDataSetChanged();
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.e(TAG, "Failed to load user role: " + error.getMessage());
                        }
                    });
        }
    }

    public static class SavedPostsTabFragment extends Fragment {
        private String userId;

        public static SavedPostsTabFragment newInstance(String userId) {
            SavedPostsTabFragment fragment = new SavedPostsTabFragment();
            Bundle args = new Bundle();
            args.putString("userId", userId);
            fragment.setArguments(args);
            return fragment;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (getArguments() != null) {
                userId = getArguments().getString("userId");
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.fragment_tab_posts, container, false);
            return view;
        }
    }

    public static class RetweetsTabFragment extends Fragment {
        private String userId;

        public static RetweetsTabFragment newInstance(String userId) {
            RetweetsTabFragment fragment = new RetweetsTabFragment();
            Bundle args = new Bundle();
            args.putString("userId", userId);
            fragment.setArguments(args);
            return fragment;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (getArguments() != null) {
                userId = getArguments().getString("userId");
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.fragment_tab_posts, container, false);
            return view;
        }
    }


}