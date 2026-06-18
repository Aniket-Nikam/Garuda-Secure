package com.nexux.garuda_secure;

import android.app.Dialog;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PublicProfileFragment extends Fragment {

    private static final String TAG = "PublicProfileFragment";

    private String viewedUserId;
    private DatabaseReference userRef;

    private ShapeableImageView profileImage;
    private TextView displayName, usernameText, bioText, joinDateText;
    private LinearLayout profileBadgeContainer;
    private TextView postsCount;
    private TabLayout contentTabs;
    private ViewPager2 contentViewPager;

    // Badge UI
    private RecyclerView recyclerAllBadges;
    private TextView noEarnedBadgesText;
    private LinearLayout badgeSection;

    private List<String> selectedBadgeIds = new ArrayList<>();
    private Map<String, Boolean> ownedBadges = new HashMap<>();
    private String userRole = "user";
    private String mandatoryBadgeId = null;

    private PagerSnapHelper badgeSnapHelper;
    private BadgeAdapter badgeAdapter;

    public static PublicProfileFragment newInstance(String userId) {
        PublicProfileFragment fragment = new PublicProfileFragment();
        Bundle args = new Bundle();
        args.putString("userId", userId);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            viewedUserId = getArguments().getString("userId");
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_public_profile, container, false);

        profileImage = view.findViewById(R.id.profileImage);
        displayName = view.findViewById(R.id.displayName);
        usernameText = view.findViewById(R.id.usernameText);
        bioText = view.findViewById(R.id.bioText);
        joinDateText = view.findViewById(R.id.joinDateText);
        profileBadgeContainer = view.findViewById(R.id.profileBadgeContainer);
        postsCount = view.findViewById(R.id.postsCount);
        contentTabs = view.findViewById(R.id.contentTabs);
        contentViewPager = view.findViewById(R.id.contentViewPager);

        recyclerAllBadges = view.findViewById(R.id.recyclerAllBadges);
        noEarnedBadgesText = view.findViewById(R.id.noEarnedBadgesText);
        badgeSection = view.findViewById(R.id.badgeSection);

        // Back button
        view.findViewById(R.id.backButton).setOnClickListener(v -> requireActivity().onBackPressed());

        loadPublicProfile();
        setupTabs();

        return view;
    }

    private void loadPublicProfile() {
        if (viewedUserId == null) return;

        userRef = FirebaseDatabase.getInstance().getReference("users").child(viewedUserId);

        userRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    displayName.setText("User not found");
                    return;
                }

                String name = snapshot.child("name").getValue(String.class);
                String username = snapshot.child("username").getValue(String.class);
                String bio = snapshot.child("bio").getValue(String.class);
                String photoUrl = snapshot.child("profileImageUrl").getValue(String.class);
                String role = snapshot.child("role").getValue(String.class);
                Long joinTimestamp = snapshot.child("joinDate").getValue(Long.class);

                // Display Name
                displayName.setText(name != null && !name.isEmpty() ? name : "User");

                // Username
                if (username == null || username.isEmpty()) {
                    String email = snapshot.child("email").getValue(String.class);
                    username = (email != null && email.contains("@")) ? email.split("@")[0] : "user";
                }
                usernameText.setText("@" + username);

                // Bio - Only show if exists
                if (bio != null && !bio.isEmpty()) {
                    bioText.setText(bio);
                    bioText.setVisibility(View.VISIBLE);
                } else {
                    bioText.setVisibility(View.GONE);
                }

                // Join Date - Shorter format
                if (joinTimestamp != null) {
                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.getDefault());
                    joinDateText.setText("Joined " + sdf.format(new java.util.Date(joinTimestamp)));
                } else {
                    joinDateText.setText("Joined recently");
                }

                // User Role
                userRole = (role != null && !role.isEmpty()) ? role : "user";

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

                // Load selected display badges
                selectedBadgeIds.clear();
                if (snapshot.child("badges").child("display").exists()) {
                    for (DataSnapshot badgeSnap : snapshot.child("badges").child("display").getChildren()) {
                        String badgeId = badgeSnap.getValue(String.class);
                        if (badgeId != null) {
                            selectedBadgeIds.add(badgeId);
                        }
                    }
                }

                // Get mandatory badge for role
                Badge.getMandatoryBadgeForRole(userRole, new Badge.RoleBadgeCallback() {
                    @Override
                    public void onBadgeIdLoaded(String badgeId) {
                        mandatoryBadgeId = badgeId;

                        if (mandatoryBadgeId != null) {
                            ownedBadges.put(mandatoryBadgeId, true);
                            selectedBadgeIds.remove(mandatoryBadgeId);
                            selectedBadgeIds.add(0, mandatoryBadgeId);
                        }

                        // Display badges
                        displayProfileBadges();
                        displayAllEarnedBadges();
                    }
                });

                // Profile Image
                if (photoUrl != null && !photoUrl.isEmpty()) {
                    Glide.with(requireContext())
                            .load(photoUrl)
                            .circleCrop()
                            .placeholder(R.drawable.ic_profile)
                            .error(R.drawable.ic_profile)
                            .into(profileImage);
                } else {
                    profileImage.setImageResource(R.drawable.ic_profile);
                }

                // Toolbar title
                TextView toolbarName = getView().findViewById(R.id.toolbarDisplayName);
                if (toolbarName != null) {
                    toolbarName.setText(name != null && !name.isEmpty() ? name : "User");
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load profile: " + error.getMessage());
            }
        });

        // Load public post count with proper query
        FirebaseDatabase.getInstance().getReference("community_posts")
                .orderByChild("userId").equalTo(viewedUserId)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long count = snapshot.getChildrenCount();

                        Log.d(TAG, "Post count for user " + viewedUserId + ": " + count);
                        postsCount.setText(count + " Posts");

                        TextView toolbarPosts = getView() != null ? getView().findViewById(R.id.toolbarPostsCount) : null;
                        if (toolbarPosts != null) {
                            toolbarPosts.setText(count + (count == 1 ? " post" : " posts"));
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "Failed to load posts count: " + error.getMessage());
                    }
                });
    }

    private void displayProfileBadges() {
        Log.d(TAG, "displayProfileBadges called");
        profileBadgeContainer.removeAllViews();

        if (selectedBadgeIds.isEmpty()) {
            profileBadgeContainer.setVisibility(View.GONE);
            return;
        }

        profileBadgeContainer.setVisibility(View.VISIBLE);

        Badge.getAllBadges(requireContext(), new Badge.BadgeCallback() {
            @Override
            public void onBadgesLoaded(Badge[] allBadges) {
                // Display up to 2 badges
                for (int i = 0; i < Math.min(selectedBadgeIds.size(), 2); i++) {
                    String badgeId = selectedBadgeIds.get(i);
                    Badge badge = findBadgeById(allBadges, badgeId);

                    if (badge != null) {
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

    private void displayAllEarnedBadges() {
        int earnedCount = 0;
        for (Map.Entry<String, Boolean> entry : ownedBadges.entrySet()) {
            if (entry.getValue()) {
                earnedCount++;
            }
        }

        if (earnedCount == 0) {
            recyclerAllBadges.setVisibility(View.GONE);
            noEarnedBadgesText.setVisibility(View.VISIBLE);
            badgeSection.setVisibility(View.GONE);
            return;
        }

        badgeSection.setVisibility(View.VISIBLE);
        recyclerAllBadges.setVisibility(View.VISIBLE);
        noEarnedBadgesText.setVisibility(View.GONE);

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
                badgeSection.setVisibility(View.GONE);
            }
        });
    }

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

    private void setupTabs() {
        PublicProfileAdapter adapter = new PublicProfileAdapter(this, viewedUserId);
        contentViewPager.setAdapter(adapter);

        new TabLayoutMediator(contentTabs, contentViewPager, (tab, position) -> {
            if (position == 0) {
                tab.setText("Posts");
            } else if (position == 1) {
                tab.setText("Comments");
            }
        }).attach();
    }

    // Proper adapter with distinct fragments for Posts and Comments
    private static class PublicProfileAdapter extends FragmentStateAdapter {
        private final String userId;

        public PublicProfileAdapter(@NonNull Fragment fragment, String userId) {
            super(fragment);
            this.userId = userId;
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            if (position == 0) {
                // Posts tab - show user's original posts
                return UserPostsTabFragment.newInstance(userId, false);
            } else {
                // Comments tab - show user's comments
                return UserPostsTabFragment.newInstance(userId, true);
            }
        }

        @Override
        public int getItemCount() {
            return 2;
        }
    }

    // UserPostsTabFragment using Post class and PostAdapter
    public static class UserPostsTabFragment extends Fragment {
        private static final String ARG_USER_ID = "user_id";
        private static final String ARG_SHOW_COMMENTS = "show_comments";
        private static final String TAG = "UserPostsTab";

        private String userId;
        private boolean showComments;
        private RecyclerView recyclerView;
        private TextView emptyView;
        private PostAdapter adapter;
        private List<Post> posts = new ArrayList<>();
        private Map<String, String> userRoles = new HashMap<>();

        public static UserPostsTabFragment newInstance(String userId, boolean showComments) {
            UserPostsTabFragment fragment = new UserPostsTabFragment();
            Bundle args = new Bundle();
            args.putString(ARG_USER_ID, userId);
            args.putBoolean(ARG_SHOW_COMMENTS, showComments);
            fragment.setArguments(args);
            return fragment;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (getArguments() != null) {
                userId = getArguments().getString(ARG_USER_ID);
                showComments = getArguments().getBoolean(ARG_SHOW_COMMENTS, false);
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            View view = inflater.inflate(R.layout.fragment_user_posts_tab, container, false);

            recyclerView = view.findViewById(R.id.recyclerUserPosts);
            emptyView = view.findViewById(R.id.emptyPostsText);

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

                            Log.d(TAG, "Loading posts for user: " + userId + ", showComments: " + showComments);
                            Log.d(TAG, "Total posts found: " + snapshot.getChildrenCount());

                            for (DataSnapshot postSnapshot : snapshot.getChildren()) {
                                try {
                                    Post post = postSnapshot.getValue(Post.class);
                                    if (post != null) {
                                        post.setPostId(postSnapshot.getKey());

                                        // Load user role
                                        loadUserRole(post.getUserId());

                                        // For now, add all posts to main tab
                                        // You can add comment filtering logic later if needed
                                        if (!showComments) {
                                            posts.add(post);
                                        }
                                    }
                                } catch (Exception e) {
                                    Log.e(TAG, "Error parsing post: " + e.getMessage());
                                }
                            }

                            // Sort by timestamp (newest first)
                            posts.sort((p1, p2) -> Long.compare(p2.getTimestamp(), p1.getTimestamp()));

                            Log.d(TAG, "Filtered posts count: " + posts.size());

                            adapter.notifyDataSetChanged();

                            if (posts.isEmpty()) {
                                recyclerView.setVisibility(View.GONE);
                                emptyView.setVisibility(View.VISIBLE);
                                emptyView.setText(showComments ? "No comments yet" : "No posts yet");
                            } else {
                                recyclerView.setVisibility(View.VISIBLE);
                                emptyView.setVisibility(View.GONE);
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.e(TAG, "Failed to load posts: " + error.getMessage());
                            emptyView.setVisibility(View.VISIBLE);
                            emptyView.setText("Failed to load posts");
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
}