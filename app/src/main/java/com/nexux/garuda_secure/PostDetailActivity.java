package com.nexux.garuda_secure;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PostDetailActivity extends AppCompatActivity {

    private static final String TAG = "PostDetailActivity";

    // UI Components
    private ImageView btnBack, btnMoreOptions, btnLike, btnShare, btnBookmark;
    private ShapeableImageView userAvatar, badgeIcon;
    private TextView textDisplayName, textUsername, textTimestamp, textContent;
    private TextView textLikeCount, textCommentCount;
    private Chip categoryChip;
    private RecyclerView recyclerMediaPreview, recyclerComments;
    private LinearLayout commentSection, emptyCommentsState;
    private TextInputEditText editComment;
    private MaterialButton btnSendComment;
    private ProgressBar loadingComments;

    // Data
    private Post post;
    private String postId;
    private List<Comment> commentList = new ArrayList<>();
    private CommentAdapter commentAdapter;
    private boolean isLiked = false;
    private boolean isBookmarked = false;

    // Firebase
    private FirebaseAuth mAuth;
    private DatabaseReference databaseReference;
    private FirebaseUser currentUser;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_post_detail);

        // Initialize Firebase
        mAuth = FirebaseAuth.getInstance();
        currentUser = mAuth.getCurrentUser();
        databaseReference = FirebaseDatabase.getInstance().getReference();

        // Get post data from intent
        postId = getIntent().getStringExtra("POST_ID");
        if (postId == null) {
            Toast.makeText(this, "Invalid post", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        // Initialize views
        initializeViews();

        // Setup listeners
        setupListeners();

        // Load post data
        loadPostData();

        // Load comments
        loadComments();
    }

    private void initializeViews() {
        btnBack = findViewById(R.id.btnBack);
        btnMoreOptions = findViewById(R.id.btnMoreOptions);
        btnLike = findViewById(R.id.btnLike);
        btnShare = findViewById(R.id.btnShare);
        btnBookmark = findViewById(R.id.btnBookmark);

        userAvatar = findViewById(R.id.userAvatar);
        badgeIcon = findViewById(R.id.badgeIcon);
        textDisplayName = findViewById(R.id.textDisplayName);
        textUsername = findViewById(R.id.textUsername);
        textTimestamp = findViewById(R.id.textTimestamp);
        textContent = findViewById(R.id.textContent);
        textLikeCount = findViewById(R.id.textLikeCount);
        textCommentCount = findViewById(R.id.textCommentCount);
        categoryChip = findViewById(R.id.categoryChip);

        recyclerMediaPreview = findViewById(R.id.recyclerMediaPreview);
        recyclerComments = findViewById(R.id.recyclerComments);
        commentSection = findViewById(R.id.commentSection);
        emptyCommentsState = findViewById(R.id.emptyCommentsState);
        editComment = findViewById(R.id.editComment);
        btnSendComment = findViewById(R.id.btnSendComment);
        loadingComments = findViewById(R.id.loadingComments);

        // Setup RecyclerViews
        recyclerMediaPreview.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));

        commentAdapter = new CommentAdapter(commentList, this);
        recyclerComments.setLayoutManager(new LinearLayoutManager(this));
        recyclerComments.setAdapter(commentAdapter);
        recyclerComments.setNestedScrollingEnabled(false);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> finish());

        btnMoreOptions.setOnClickListener(v -> showOptionsMenu());

        btnLike.setOnClickListener(v -> toggleLike());

        btnShare.setOnClickListener(v -> sharePost());

        btnBookmark.setOnClickListener(v -> toggleBookmark());

        btnSendComment.setOnClickListener(v -> postComment());

        // Navigate to public profile on avatar click
        userAvatar.setOnClickListener(v -> navigateToPublicProfile());

        // Navigate to public profile on username/display name click
        textDisplayName.setOnClickListener(v -> navigateToPublicProfile());
        textUsername.setOnClickListener(v -> navigateToPublicProfile());
    }

    private void loadPostData() {
        databaseReference.child("community_posts").child(postId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            post = snapshot.getValue(Post.class);
                            if (post != null) {
                                displayPostData();
                            }
                        } else {
                            Toast.makeText(PostDetailActivity.this,
                                    "Post not found", Toast.LENGTH_SHORT).show();
                            finish();
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Toast.makeText(PostDetailActivity.this,
                                "Failed to load post", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void displayPostData() {
        // User info
        textDisplayName.setText(post.getUserName());
        textUsername.setText("@" + (post.getUserEmail() != null ?
                post.getUserEmail().split("@")[0] : "user"));
        textTimestamp.setText(CommunityFragment.getTimeAgo(post.getTimestamp()));

        // Load avatar
        if (post.getUserProfileImage() != null && !post.getUserProfileImage().isEmpty()) {
            Glide.with(this)
                    .load(post.getUserProfileImage())
                    .placeholder(R.drawable.ic_profile)
                    .circleCrop()
                    .into(userAvatar);
        }

        // Load badge
        loadUserBadge(post.getUserId());

        // Content
        textContent.setText(post.getContent());

        // Category
        setupCategoryChip(post.getCategory());

        // Media
        if (post.getMediaUrls() != null && !post.getMediaUrls().isEmpty()) {
            recyclerMediaPreview.setVisibility(View.VISIBLE);
            PostMediaAdapter mediaAdapter = new PostMediaAdapter(
                    this, post.getMediaUrls(), url -> {
                // Open full screen media viewer
                openMediaViewer(post.getMediaUrls(),
                        post.getMediaUrls().indexOf(url));
            });
            recyclerMediaPreview.setAdapter(mediaAdapter);
        } else {
            recyclerMediaPreview.setVisibility(View.GONE);
        }

        // Engagement stats
        updateEngagementStats();
        checkIfLiked();
        checkIfBookmarked();
    }

    private void loadUserBadge(String userId) {
        databaseReference.child("users").child(userId).child("role")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String role = snapshot.getValue(String.class);
                        if (role != null && !role.equalsIgnoreCase("user")) {
                            databaseReference.child("badges").child(role.toLowerCase())
                                    .addListenerForSingleValueEvent(new ValueEventListener() {
                                        @Override
                                        public void onDataChange(@NonNull DataSnapshot badgeSnapshot) {
                                            if (badgeSnapshot.exists()) {
                                                String imageUrl = badgeSnapshot.child("imageUrl")
                                                        .getValue(String.class);
                                                if (imageUrl != null) {
                                                    badgeIcon.setVisibility(View.VISIBLE);
                                                    Glide.with(PostDetailActivity.this)
                                                            .load(imageUrl)
                                                            .into(badgeIcon);
                                                }
                                            }
                                        }

                                        @Override
                                        public void onCancelled(@NonNull DatabaseError error) {}
                                    });
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });
    }

    private void setupCategoryChip(String category) {
        if (category == null || category.isEmpty()) {
            categoryChip.setVisibility(View.GONE);
            return;
        }

        categoryChip.setVisibility(View.VISIBLE);
        Map<String, String> categoryMap = getCategoryDisplayNames();
        String displayName = categoryMap.getOrDefault(category, category);
        categoryChip.setText(displayName);
    }

    private Map<String, String> getCategoryDisplayNames() {
        Map<String, String> map = new HashMap<>();
        map.put("notice", "📢 Notice");
        map.put("advisory", "📋 Advisory");
        map.put("awareness", "🚨 Awareness");
        map.put("scam", "⚠️ Scam Alert");
        map.put("security_risk", "🛡️ Security Risk");
        map.put("new_fraud", "🚨 New Fraud");
        map.put("question", "❓ Question");
        map.put("other", "💬 Other");
        return map;
    }

    private void updateEngagementStats() {
        // Like count
        databaseReference.child("post_likes").child(postId)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        long likeCount = snapshot.getChildrenCount();
                        textLikeCount.setText(String.valueOf(likeCount));
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });

        // Comment count
        textCommentCount.setText(String.valueOf(commentList.size()));
    }

    private void checkIfLiked() {
        if (currentUser == null) return;

        databaseReference.child("post_likes").child(postId).child(currentUser.getUid())
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        isLiked = snapshot.exists();
                        updateLikeButton();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });
    }

    private void checkIfBookmarked() {
        if (currentUser == null) return;

        databaseReference.child("user_bookmarks").child(currentUser.getUid())
                .child(postId).addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        isBookmarked = snapshot.exists();
                        updateBookmarkButton();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });
    }

    private void toggleLike() {
        if (currentUser == null) return;

        DatabaseReference likeRef = databaseReference.child("post_likes")
                .child(postId).child(currentUser.getUid());

        if (isLiked) {
            likeRef.removeValue();
        } else {
            likeRef.setValue(true);
        }
    }

    private void updateLikeButton() {
        if (isLiked) {
            btnLike.setImageResource(R.drawable.ic_like_filled);
            btnLike.setColorFilter(getColor(R.color.ios_red));
        } else {
            btnLike.setImageResource(R.drawable.ic_like);
            btnLike.setColorFilter(getColor(R.color.grey));
        }
    }

    private void toggleBookmark() {
        if (currentUser == null) return;

        DatabaseReference bookmarkRef = databaseReference.child("user_bookmarks")
                .child(currentUser.getUid()).child(postId);

        if (isBookmarked) {
            bookmarkRef.removeValue();
            Toast.makeText(this, "Removed from bookmarks", Toast.LENGTH_SHORT).show();
        } else {
            bookmarkRef.setValue(true);
            Toast.makeText(this, "Added to bookmarks", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateBookmarkButton() {
        if (isBookmarked) {
            btnBookmark.setImageResource(R.drawable.ic_bookmark_filled);
            btnBookmark.setColorFilter(getColor(R.color.purple_primary));
        } else {
            btnBookmark.setImageResource(R.drawable.ic_bookmark);
            btnBookmark.setColorFilter(getColor(R.color.grey));
        }
    }

    private void loadComments() {
        loadingComments.setVisibility(View.VISIBLE);

        databaseReference.child("post_comments").child(postId)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        commentList.clear();
                        for (DataSnapshot commentSnapshot : snapshot.getChildren()) {
                            Comment comment = commentSnapshot.getValue(Comment.class);
                            if (comment != null) {
                                commentList.add(comment);
                            }
                        }

                        loadingComments.setVisibility(View.GONE);
                        commentAdapter.notifyDataSetChanged();
                        textCommentCount.setText(String.valueOf(commentList.size()));

                        if (commentList.isEmpty()) {
                            emptyCommentsState.setVisibility(View.VISIBLE);
                            recyclerComments.setVisibility(View.GONE);
                        } else {
                            emptyCommentsState.setVisibility(View.GONE);
                            recyclerComments.setVisibility(View.VISIBLE);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        loadingComments.setVisibility(View.GONE);
                    }
                });
    }

    private void postComment() {
        String commentText = editComment.getText().toString().trim();
        if (commentText.isEmpty()) {
            editComment.setError("Comment cannot be empty");
            return;
        }

        if (currentUser == null) return;

        String commentId = databaseReference.child("post_comments").child(postId).push().getKey();
        if (commentId == null) return;

        // Get user data
        databaseReference.child("users").child(currentUser.getUid())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String userName = snapshot.child("name").getValue(String.class);
                        String profileImage = snapshot.child("profileImageUrl").getValue(String.class);
                        String userRole = snapshot.child("role").getValue(String.class);

                        if (userName == null) userName = "Anonymous";
                        if (userRole == null) userRole = "user";

                        // Create comment with correct constructor signature
                        Comment comment = new Comment(
                                currentUser.getUid(),
                                userName,
                                profileImage,
                                userRole,
                                commentText,
                                System.currentTimeMillis()
                        );

                        databaseReference.child("post_comments").child(postId)
                                .child(commentId).setValue(comment)
                                .addOnSuccessListener(aVoid -> {
                                    editComment.setText("");
                                    Toast.makeText(PostDetailActivity.this,
                                            "Comment posted", Toast.LENGTH_SHORT).show();
                                })
                                .addOnFailureListener(e ->
                                        Toast.makeText(PostDetailActivity.this,
                                                "Failed to post comment", Toast.LENGTH_SHORT).show());
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {}
                });
    }

    private void showOptionsMenu() {
        if (currentUser == null) return;

        AlertDialog.Builder builder = new AlertDialog.Builder(this);

        if (post.getUserId().equals(currentUser.getUid())) {
            // Owner options
            builder.setItems(new String[]{"Edit Post", "Delete Post", "Cancel"},
                    (dialog, which) -> {
                        if (which == 0) {
                            // Edit post
                            Toast.makeText(this, "Edit feature coming soon", Toast.LENGTH_SHORT).show();
                        } else if (which == 1) {
                            // Delete post
                            confirmDeletePost();
                        }
                    });
        } else {
            // Non-owner options
            builder.setItems(new String[]{"Report Post", "Cancel"},
                    (dialog, which) -> {
                        if (which == 0) {
                            Toast.makeText(this, "Report feature coming soon", Toast.LENGTH_SHORT).show();
                        }
                    });
        }

        builder.show();
    }

    private void confirmDeletePost() {
        new AlertDialog.Builder(this)
                .setTitle("Delete Post")
                .setMessage("Are you sure you want to delete this post? This action cannot be undone.")
                .setPositiveButton("Delete", (dialog, which) -> deletePost())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deletePost() {
        if (post == null) return;

        // Show progress
        ProgressBar progressBar = new ProgressBar(this);
        AlertDialog loadingDialog = new AlertDialog.Builder(this)
                .setView(progressBar)
                .setMessage("Deleting post...")
                .setCancelable(false)
                .create();
        loadingDialog.show();

        // Delete media from Cloudinary first
        if (post.getMediaUrls() != null && !post.getMediaUrls().isEmpty()) {
            CloudinaryUploadHelper.deleteMedia(this, post.getMediaUrls(),
                    new CloudinaryUploadHelper.DeleteCallback() {
                        @Override
                        public void onDeleteSuccess() {
                            deletePostFromDatabase(loadingDialog);
                        }

                        @Override
                        public void onDeleteError(String error) {
                            // Still delete from database even if Cloudinary delete fails
                            deletePostFromDatabase(loadingDialog);
                        }
                    });
        } else {
            deletePostFromDatabase(loadingDialog);
        }
    }

    private void deletePostFromDatabase(AlertDialog loadingDialog) {
        // Delete post data
        databaseReference.child("community_posts").child(postId).removeValue();

        // Delete likes
        databaseReference.child("post_likes").child(postId).removeValue();

        // Delete comments
        databaseReference.child("post_comments").child(postId).removeValue();

        loadingDialog.dismiss();
        Toast.makeText(this, "Post deleted successfully", Toast.LENGTH_SHORT).show();

        // Return to previous screen
        setResult(RESULT_OK);
        finish();
    }

    private void sharePost() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_TEXT,
                "Check out this post on Garuda Secure:\n\n" + post.getContent());
        startActivity(Intent.createChooser(shareIntent, "Share post via"));
    }

    private void openMediaViewer(List<String> mediaUrls, int position) {
        Intent intent = new Intent(this, MediaViewerActivity.class);
        intent.putStringArrayListExtra("MEDIA_URLS", new ArrayList<>(mediaUrls));
        intent.putExtra("POSITION", position);
        startActivity(intent);
    }

    /**
     * Navigate to the profile of the post author
     * Shows ProfileFragment for own profile, PublicProfileFragment for others
     */
    private void navigateToPublicProfile() {
        if (post == null || post.getUserId() == null) {
            Toast.makeText(this, "Unable to view profile", Toast.LENGTH_SHORT).show();
            return;
        }

        // Check if viewing own profile
        if (currentUser != null && post.getUserId().equals(currentUser.getUid())) {
            // Show own ProfileFragment as overlay
            ProfileFragment fragment = new ProfileFragment();

            getSupportFragmentManager()
                    .beginTransaction()
                    .setCustomAnimations(
                            R.anim.slide_in_right,
                            R.anim.slide_out_left,
                            R.anim.slide_in_left,
                            R.anim.slide_out_right
                    )
                    .add(android.R.id.content, fragment, "PROFILE")
                    .addToBackStack("PROFILE")
                    .commit();
        } else {
            // Show PublicProfileFragment for other users
            PublicProfileFragment fragment = PublicProfileFragment.newInstance(post.getUserId());

            getSupportFragmentManager()
                    .beginTransaction()
                    .setCustomAnimations(
                            R.anim.slide_in_right,
                            R.anim.slide_out_left,
                            R.anim.slide_in_left,
                            R.anim.slide_out_right
                    )
                    .add(android.R.id.content, fragment, "PUBLIC_PROFILE")
                    .addToBackStack("PUBLIC_PROFILE")
                    .commit();
        }
    }
}