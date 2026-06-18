package com.nexux.garuda_secure;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class CommunityFragment extends Fragment {

    private static final String TAG = "CommunityFragment";

    private RecyclerView recyclerPosts;
    private View emptyState;
    private FloatingActionButton fabPost;
    private MaterialButton btnCreateFirstPost;
    private SwipeRefreshLayout swipeRefreshLayout;
    private ImageView postFilter;

    private DatabaseReference postsRef;
    private DatabaseReference usersRef;

    private PostAdapter adapter;
    private List<Post> postList = new ArrayList<>();
    private List<Post> filteredPostList = new ArrayList<>();
    private Map<String, String> userRoles = new HashMap<>();

    private String currentFilter = "all"; // Track current filter

    // Activity Result Launcher for CreatePostActivity
    private ActivityResultLauncher<Intent> createPostLauncher;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Initialize the Activity Result Launcher
        createPostLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        // Post was created successfully
                        Toast.makeText(requireContext(), "Post created successfully!", Toast.LENGTH_SHORT).show();
                        // Refresh posts to show the new one
                        loadPosts();
                    }
                }
        );
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_community, container, false);

        recyclerPosts = view.findViewById(R.id.recyclerPosts);
        emptyState = view.findViewById(R.id.emptyState);
        fabPost = view.findViewById(R.id.fabPost);
        btnCreateFirstPost = view.findViewById(R.id.btnCreateFirstPost);
        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshLayout);
        postFilter = view.findViewById(R.id.postfilter);

        // Use "community_posts" - same as CreatePostActivity
        postsRef = FirebaseDatabase.getInstance().getReference("community_posts");
        usersRef = FirebaseDatabase.getInstance().getReference("users");

        Log.d(TAG, "Initializing CommunityFragment");
        Log.d(TAG, "Posts reference path: community_posts");

        setupRecyclerView();
        setupSwipeRefresh();
        setupButtons();
        setupFilterButton();
        loadPosts();

        return view;
    }

    private void setupRecyclerView() {
        recyclerPosts.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new PostAdapter(filteredPostList, requireContext(), this::deletePost, userRoles);

        // Set click listener to open PostDetailActivity
        adapter.setOnPostClickListener(this::openPostDetail);

        // Set comment click listener to also open PostDetailActivity (scrolled to comments)
        adapter.setCommentClickListener(this::openPostDetailWithComments);

        recyclerPosts.setAdapter(adapter);
        Log.d(TAG, "RecyclerView setup complete");
    }

    private void setupSwipeRefresh() {
        swipeRefreshLayout.setOnRefreshListener(this::loadPosts);
        swipeRefreshLayout.setColorSchemeResources(R.color.purple_primary);
    }

    private void setupFilterButton() {
        if (postFilter != null) {
            postFilter.setOnClickListener(v -> showFilterDialog());
        }
    }

    private void showFilterDialog() {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_filter_posts);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        ChipGroup chipGroup = dialog.findViewById(R.id.chipGroupFilter);
        MaterialButton btnCancel = dialog.findViewById(R.id.btnCancelFilter);
        MaterialButton btnApply = dialog.findViewById(R.id.btnApplyFilter);

        // Set current selection
        selectCurrentFilter(chipGroup);

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnApply.setOnClickListener(v -> {
            int selectedChipId = chipGroup.getCheckedChipId();
            String newFilter = getFilterFromChipId(selectedChipId);

            if (!newFilter.equals(currentFilter)) {
                currentFilter = newFilter;
                applyFilter();

                // Show feedback
                String filterName = getFilterDisplayName(currentFilter);
//                Toast.makeText(requireContext(),
//                        currentFilter.equals("all") ? "Showing all posts" : "Filtered by: " + filterName,
//                        Toast.LENGTH_SHORT).show();
            }

            dialog.dismiss();
        });

        dialog.show();
    }

    private void selectCurrentFilter(ChipGroup chipGroup) {
        int chipId;
        switch (currentFilter) {
            case "notice": chipId = R.id.chipNotice; break;
            case "advisory": chipId = R.id.chipAdvisory; break;
            case "awareness": chipId = R.id.chipAwareness; break;
            case "scam": chipId = R.id.chipScam; break;
            case "security_risk": chipId = R.id.chipSecurityRisk; break;
            case "new_fraud": chipId = R.id.chipNewFraud; break;
            case "question": chipId = R.id.chipQuestion; break;
            case "other": chipId = R.id.chipOther; break;
            default: chipId = R.id.chipAll; break;
        }
        chipGroup.check(chipId);
    }

    private String getFilterFromChipId(int chipId) {
        if (chipId == R.id.chipAll) return "all";
        if (chipId == R.id.chipNotice) return "notice";
        if (chipId == R.id.chipAdvisory) return "advisory";
        if (chipId == R.id.chipAwareness) return "awareness";
        if (chipId == R.id.chipScam) return "scam";
        if (chipId == R.id.chipSecurityRisk) return "security_risk";
        if (chipId == R.id.chipNewFraud) return "new_fraud";
        if (chipId == R.id.chipQuestion) return "question";
        if (chipId == R.id.chipOther) return "other";
        return "all";
    }

    private String getFilterDisplayName(String filter) {
        switch (filter) {
            case "notice": return "Notice";
            case "advisory": return "Advisory";
            case "awareness": return "Awareness";
            case "scam": return "Scam Alert";
            case "security_risk": return "Security Risk";
            case "new_fraud": return "New Fraud";
            case "question": return "Question";
            case "other": return "Other";
            default: return "All Posts";
        }
    }

    private void applyFilter() {
        filteredPostList.clear();

        if (currentFilter.equals("all")) {
            filteredPostList.addAll(postList);
        } else {
            for (Post post : postList) {
                if (currentFilter.equals(post.getCategory())) {
                    filteredPostList.add(post);
                }
            }
        }

        adapter.notifyDataSetChanged();
        updateEmptyState();

        Log.d(TAG, "Filter applied: " + currentFilter + ", Posts shown: " + filteredPostList.size());
    }

    private void loadPosts() {
        Log.d(TAG, "Loading posts from community_posts...");

        postsRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Log.d(TAG, "Posts data received. Count: " + snapshot.getChildrenCount());

                postList.clear();
                List<Post> tempList = new ArrayList<>();

                for (DataSnapshot postSnapshot : snapshot.getChildren()) {
                    try {
                        Post post = postSnapshot.getValue(Post.class);
                        if (post != null) {
                            post.setPostId(postSnapshot.getKey());
                            tempList.add(post);
                            Log.d(TAG, "Post loaded: " + post.getPostId() + " - " + post.getContent());
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error parsing post: " + postSnapshot.getKey(), e);
                    }
                }

                // Sort by timestamp (newest first)
                Collections.sort(tempList, (p1, p2) ->
                        Long.compare(p2.getTimestamp(), p1.getTimestamp()));

                postList.addAll(tempList);

                // Load user roles for all posts
                loadUserRoles(() -> {
                    applyFilter(); // Apply current filter after loading
                    swipeRefreshLayout.setRefreshing(false);
                    Log.d(TAG, "Posts displayed: " + filteredPostList.size());
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load posts: " + error.getMessage());
                Toast.makeText(requireContext(), "Failed to load posts: " + error.getMessage(),
                        Toast.LENGTH_SHORT).show();
                swipeRefreshLayout.setRefreshing(false);
            }
        });
    }

    private void loadUserRoles(Runnable onComplete) {
        if (postList.isEmpty()) {
            onComplete.run();
            return;
        }

        final int[] loadedCount = {0};
        final int totalPosts = postList.size();

        for (Post post : postList) {
            String userId = post.getUserId();

            if (userRoles.containsKey(userId)) {
                loadedCount[0]++;
                if (loadedCount[0] == totalPosts) {
                    onComplete.run();
                }
                continue;
            }

            usersRef.child(userId).child("role")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String role = snapshot.getValue(String.class);
                            if (role != null) {
                                userRoles.put(userId, role);
                                Log.d(TAG, "User role loaded: " + userId + " -> " + role);
                            } else {
                                userRoles.put(userId, "user");
                            }

                            loadedCount[0]++;
                            if (loadedCount[0] == totalPosts) {
                                onComplete.run();
                            }
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            userRoles.put(userId, "user");
                            loadedCount[0]++;
                            if (loadedCount[0] == totalPosts) {
                                onComplete.run();
                            }
                        }
                    });
        }
    }

    private void updateEmptyState() {
        if (filteredPostList.isEmpty()) {
            emptyState.setVisibility(View.VISIBLE);
            recyclerPosts.setVisibility(View.GONE);

            // Update empty state message based on filter
            TextView emptyMessage = emptyState.findViewById(R.id.textEmptyMessage);
            if (emptyMessage != null) {
                if (currentFilter.equals("all")) {
                    emptyMessage.setText("Be the first to share your experience and help protect others from scams.");
                } else {
                    emptyMessage.setText("No posts found for this category.");
                }
            }

            Log.d(TAG, "No posts - showing empty state");
        } else {
            emptyState.setVisibility(View.GONE);
            recyclerPosts.setVisibility(View.VISIBLE);
            Log.d(TAG, "Posts available - showing list");
        }
    }

    private void setupButtons() {
        // Updated to open CreatePostActivity instead of dialog
        fabPost.setOnClickListener(v -> openCreatePostActivity());
        if (btnCreateFirstPost != null) {
            btnCreateFirstPost.setOnClickListener(v -> openCreatePostActivity());
        }
    }

    /**
     * Opens the CreatePostActivity
     */
    private void openCreatePostActivity() {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(requireContext(), "Please login to create a post", Toast.LENGTH_SHORT).show();
            return;
        }

        Log.d(TAG, "Opening CreatePostActivity");
        Intent intent = new Intent(requireContext(), CreatePostActivity.class);
        createPostLauncher.launch(intent);
    }

    /**
     * Opens PostDetailActivity when clicking on a post
     */
    private void openPostDetail(Post post) {
        Intent intent = new Intent(requireContext(), PostDetailActivity.class);
        intent.putExtra("POST_ID", post.getPostId());
        startActivity(intent);
    }

    /**
     * Opens PostDetailActivity with focus on comments
     * Called when user clicks the comment button
     */
    private void openPostDetailWithComments(Post post) {
        Intent intent = new Intent(requireContext(), PostDetailActivity.class);
        intent.putExtra("POST_ID", post.getPostId());
        intent.putExtra("SCROLL_TO_COMMENTS", true);
        startActivity(intent);
    }

    private void deletePost(Post post) {
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        if (currentUser == null || !post.getUserId().equals(currentUser.getUid())) {
            Toast.makeText(requireContext(), "You can only delete your own posts", Toast.LENGTH_SHORT).show();
            return;
        }

        showDeleteConfirmationDialog(post);
    }

    private void showDeleteConfirmationDialog(Post post) {
        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_delete_post);
        dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        TextView btnCancel = dialog.findViewById(R.id.btnCancelDelete);
        TextView btnDelete = dialog.findViewById(R.id.btnConfirmDelete);

        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnDelete.setOnClickListener(v -> {
            postsRef.child(post.getPostId()).removeValue()
                    .addOnSuccessListener(aVoid -> {
                        Toast.makeText(requireContext(), "Post deleted", Toast.LENGTH_SHORT).show();

                        DatabaseReference likesRef = FirebaseDatabase.getInstance()
                                .getReference("post_likes")
                                .child(post.getPostId());
                        likesRef.removeValue();

                        DatabaseReference commentsRef = FirebaseDatabase.getInstance()
                                .getReference("post_comments")
                                .child(post.getPostId());
                        commentsRef.removeValue();
                    })
                    .addOnFailureListener(e ->
                            Toast.makeText(requireContext(), "Failed to delete post", Toast.LENGTH_SHORT).show());

            dialog.dismiss();
        });

        dialog.show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        Log.d(TAG, "CommunityFragment destroyed");
    }

    public static String getTimeAgo(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        if (diff < 0) return "Just now";

        long seconds = TimeUnit.MILLISECONDS.toSeconds(diff);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(diff);
        long hours = TimeUnit.MILLISECONDS.toHours(diff);
        long days = TimeUnit.MILLISECONDS.toDays(diff);
        long weeks = days / 7;
        long years = days / 365;

        if (seconds < 60) {
            return "Just now";
        } else if (minutes < 60) {
            return minutes + "m";
        } else if (hours < 24) {
            return hours + "h";
        } else if (days < 7) {
            return days + "d";
        } else if (weeks < 52) {
            return weeks + "w";
        } else if (years < 10) {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM d", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        } else {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM d, yyyy", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        }
    }

    public interface OnPostDeleteListener {
        void onDeletePost(Post post);
    }
}