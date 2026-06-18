package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CreatePostActivity extends AppCompatActivity {

    private static final int MAX_MEDIA_COUNT = 4;
    private long maxTotalSize = 50 * 1024 * 1024; // 50 MB default

    // UI Components
    private ImageView btnClose;
    private LinearLayout btnAddMedia;
    private TextView btnPost, textUserName, textSelectedCategory, textCharCount,
            textLoadingStatus, textMediaSize;
    private ShapeableImageView userAvatar, badgeIcon;
    private EditText editPostContent;
    private RecyclerView recyclerMediaPreview;
    private FrameLayout loadingOverlay;
    private MaterialCardView layoutMediaSize;
    private LinearLayout categoryContainer;
    private ProgressBar progressMediaSize;
    private View rootView; // For Snackbar

    // Data
    private List<MediaPreviewAdapter.MediaItem> mediaItems = new ArrayList<>();
    private MediaPreviewAdapter mediaAdapter;
    private String selectedCategory = "";
    private String userRole = "user";
    private String userName = "Anonymous";
    private String userProfileImageUrl = "";
    private long totalMediaSize = 0;

    // Firebase
    private FirebaseAuth mAuth;
    private DatabaseReference databaseReference;

    // Gemini Verifier
    private GeminiPostVerifier geminiVerifier;

    // Activity Result Launcher
    private ActivityResultLauncher<Intent> mediaPickerLauncher;

    // Handler for UI updates
    private Handler mainHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            setContentView(R.layout.activity_create_post);

            // Get root view for Snackbar
            rootView = findViewById(android.R.id.content);

            // Initialize Handler
            mainHandler = new Handler(Looper.getMainLooper());

            // Initialize Firebase
            mAuth = FirebaseAuth.getInstance();
            databaseReference = FirebaseDatabase.getInstance().getReference();

            // Initialize Gemini Verifier
            geminiVerifier = new GeminiPostVerifier(this);

            // Initialize Views
            initializeViews();

            // Setup Media Picker
            setupMediaPicker();

            // Setup RecyclerView
            setupRecyclerView();

            // Load User Data
            loadUserData();

            // Setup Listeners
            setupListeners();

        } catch (Exception e) {
            e.printStackTrace();
            showSnackbar("Error initializing activity: " + e.getMessage());
            finish();
        }
    }

    private void initializeViews() {
        try {
            btnClose = findViewById(R.id.btnCloseDialog);
            btnPost = findViewById(R.id.btnPost);
            btnAddMedia = findViewById(R.id.btnAddMedia);
            textUserName = findViewById(R.id.textUserName);
            textSelectedCategory = findViewById(R.id.textSelectedCategory);
            textCharCount = findViewById(R.id.textCharCount);
            textLoadingStatus = findViewById(R.id.textLoadingStatus);
            textMediaSize = findViewById(R.id.textMediaSize);
            userAvatar = findViewById(R.id.userAvatar);
            badgeIcon = findViewById(R.id.badgeIcon);
            editPostContent = findViewById(R.id.editPostContent);
            recyclerMediaPreview = findViewById(R.id.recyclerMediaPreview);
            loadingOverlay = findViewById(R.id.loadingOverlay);
            layoutMediaSize = findViewById(R.id.layoutMediaSize);
            progressMediaSize = findViewById(R.id.progressMediaSize);
            categoryContainer = findViewById(R.id.categoryContainer);

            // Initialize visibility
            if (loadingOverlay != null) {
                loadingOverlay.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            e.printStackTrace();
            throw new RuntimeException("Failed to initialize views: " + e.getMessage());
        }
    }

    private void setupMediaPicker() {
        try {
            mediaPickerLauncher = registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        try {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                Intent data = result.getData();

                                if (data.getClipData() != null) {
                                    int count = Math.min(data.getClipData().getItemCount(),
                                            MAX_MEDIA_COUNT - mediaItems.size());
                                    for (int i = 0; i < count; i++) {
                                        Uri uri = data.getClipData().getItemAt(i).getUri();
                                        addMediaItem(uri);
                                    }
                                } else if (data.getData() != null) {
                                    addMediaItem(data.getData());
                                }

                                updateMediaUI();
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackbar("Error loading media: " + e.getMessage());
                        }
                    }
            );
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void setupRecyclerView() {
        try {
            recyclerMediaPreview.setLayoutManager(
                    new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
            mediaAdapter = new MediaPreviewAdapter(mediaItems, this, position -> {
                try {
                    if (position >= 0 && position < mediaItems.size()) {
                        totalMediaSize -= mediaItems.get(position).getSize();
                        mediaItems.remove(position);
                        mediaAdapter.notifyItemRemoved(position);
                        updateMediaUI();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });

            ItemTouchHelper.Callback callback = new MediaPreviewAdapter.MediaItemTouchHelperCallback(mediaAdapter);
            ItemTouchHelper itemTouchHelper = new ItemTouchHelper(callback);
            itemTouchHelper.attachToRecyclerView(recyclerMediaPreview);
            mediaAdapter.setItemTouchHelper(itemTouchHelper);

            recyclerMediaPreview.setAdapter(mediaAdapter);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadUserData() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            showSnackbar("User not authenticated");
            finish();
            return;
        }

        databaseReference.child("users").child(currentUser.getUid())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        try {
                            if (snapshot.exists()) {
                                userName = snapshot.child("name").getValue(String.class);
                                if (userName == null || userName.isEmpty()) {
                                    userName = snapshot.child("displayName").getValue(String.class);
                                }
                                if (userName == null || userName.isEmpty()) {
                                    userName = "Anonymous";
                                }

                                userProfileImageUrl = snapshot.child("profileImageUrl").getValue(String.class);
                                if (userProfileImageUrl == null || userProfileImageUrl.isEmpty()) {
                                    userProfileImageUrl = snapshot.child("profileImage").getValue(String.class);
                                }

                                userRole = snapshot.child("role").getValue(String.class);
                                if (userRole == null) userRole = "user";

                                maxTotalSize = CloudinaryUploadHelper.getMaxUploadSize(userRole);

                                runOnUiThread(() -> {
                                    if (textUserName != null) {
                                        textUserName.setText(userName);
                                    }

                                    if (userAvatar != null && userProfileImageUrl != null && !userProfileImageUrl.isEmpty()) {
                                        try {
                                            Glide.with(CreatePostActivity.this)
                                                    .load(userProfileImageUrl)
                                                    .placeholder(R.drawable.ic_profile)
                                                    .error(R.drawable.ic_profile)
                                                    .circleCrop()
                                                    .into(userAvatar);
                                        } catch (Exception e) {
                                            e.printStackTrace();
                                        }
                                    }

                                    loadRoleBadge(userRole);
                                    setupCategories();
                                });
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackbar("Error loading user data");
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        showSnackbar("Failed to load user data");
                    }
                });
    }

    private void loadRoleBadge(String role) {
        if (role == null || role.isEmpty() || role.equalsIgnoreCase("user")) {
            if (badgeIcon != null) {
                badgeIcon.setVisibility(View.GONE);
            }
            return;
        }

        databaseReference.child("badges").child(role.toLowerCase())
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        try {
                            if (snapshot.exists()) {
                                String badgeImageUrl = snapshot.child("imageUrl").getValue(String.class);

                                runOnUiThread(() -> {
                                    if (badgeIcon != null) {
                                        if (badgeImageUrl != null && !badgeImageUrl.isEmpty()) {
                                            badgeIcon.setVisibility(View.VISIBLE);
                                            try {
                                                Glide.with(CreatePostActivity.this)
                                                        .load(badgeImageUrl)
                                                        .placeholder(R.drawable.ic_verified)
                                                        .error(R.drawable.ic_verified)
                                                        .into(badgeIcon);
                                            } catch (Exception e) {
                                                badgeIcon.setImageResource(R.drawable.ic_verified);
                                            }
                                        } else {
                                            badgeIcon.setVisibility(View.VISIBLE);
                                            badgeIcon.setImageResource(R.drawable.ic_verified);
                                        }
                                    }
                                });
                            } else {
                                if (badgeIcon != null) {
                                    badgeIcon.setVisibility(View.GONE);
                                }
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        if (badgeIcon != null) {
                            badgeIcon.setVisibility(View.GONE);
                        }
                    }
                });
    }

    private void setupCategories() {
        try {
            if (categoryContainer == null) return;

            categoryContainer.removeAllViews();

            if ("gov".equalsIgnoreCase(userRole)) {
                addCategoryChip("📢 Notice", "notice", "#FF5722");
                addCategoryChip("📋 Advisory", "advisory", "#FF9800");
                addCategoryChip("🚨 Awareness", "awareness", "#9C27B0");
                addCategoryChip("⚠️ Scam Alert", "scam", "#F44336");
            } else if ("cybersec".equalsIgnoreCase(userRole)) {
                addCategoryChip("📋 Advisory", "advisory", "#FF9800");
                addCategoryChip("📢 Notice", "notice", "#FF5722");
                addCategoryChip("🛡️ Security Risk", "security_risk", "#E91E63");
                addCategoryChip("🚨 New Fraud Type", "new_fraud", "#F44336");
                addCategoryChip("⚠️ Scam Alert", "scam", "#D32F2F");
            } else if ("admin".equalsIgnoreCase(userRole)) {
                addCategoryChip("📢 Notice", "notice", "#FF5722");
                addCategoryChip("📋 Advisory", "advisory", "#FF9800");
                addCategoryChip("🚨 Awareness", "awareness", "#9C27B0");
                addCategoryChip("⚠️ Scam Alert", "scam", "#F44336");
                addCategoryChip("🛡️ Security Risk", "security_risk", "#E91E63");
            } else {
                addCategoryChip("🚨 Awareness", "awareness", "#9C27B0");
                addCategoryChip("⚠️ Scam Alert", "scam", "#F44336");
                addCategoryChip("❓ Question", "question", "#2196F3");
                addCategoryChip("💬 Other", "other", "#607D8B");
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void addCategoryChip(String label, String category, String colorHex) {
        try {
            Chip chip = new Chip(this);
            chip.setText(label);
            chip.setCheckable(true);
            chip.setTag(category);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.setMarginEnd(16);
            chip.setLayoutParams(params);

            chip.setOnCheckedChangeListener((buttonView, isChecked) -> {
                try {
                    if (isChecked) {
                        for (int i = 0; i < categoryContainer.getChildCount(); i++) {
                            View child = categoryContainer.getChildAt(i);
                            if (child instanceof Chip && child != chip) {
                                ((Chip) child).setChecked(false);
                            }
                        }
                        selectedCategory = category;
                        if (textSelectedCategory != null) {
                            textSelectedCategory.setText(label);
                        }
                        updatePostButton();
                    } else if (selectedCategory.equals(category)) {
                        selectedCategory = "";
                        if (textSelectedCategory != null) {
                            textSelectedCategory.setText("Select category");
                        }
                        updatePostButton();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });

            categoryContainer.addView(chip);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void setupListeners() {
        try {
            if (btnClose != null) {
                btnClose.setOnClickListener(v -> finish());
            }

            if (btnAddMedia != null) {
                btnAddMedia.setOnClickListener(v -> {
                    if (mediaItems.size() >= MAX_MEDIA_COUNT) {
                        showSnackbar("Maximum " + MAX_MEDIA_COUNT + " files allowed");
                        return;
                    }
                    openMediaPicker();
                });
            }

            if (btnPost != null) {
                btnPost.setOnClickListener(v -> createPost());
            }

            if (editPostContent != null) {
                editPostContent.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                    }

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        try {
                            if (textCharCount != null) {
                                textCharCount.setText(s.length() + "/5000");
                            }
                            updatePostButton();
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {
                    }
                });
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void openMediaPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_PICK);
            intent.setType("image/* video/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            mediaPickerLauncher.launch(intent);
        } catch (Exception e) {
            e.printStackTrace();
            showSnackbar("Error opening media picker");
        }
    }

    private void addMediaItem(Uri uri) {
        try {
            if (mediaItems.size() >= MAX_MEDIA_COUNT) {
                showSnackbar("Maximum " + MAX_MEDIA_COUNT + " files allowed");
                return;
            }

            long fileSize = getFileSize(uri);
            if (!CloudinaryUploadHelper.isFileSizeValid(fileSize, totalMediaSize, userRole)) {
                showSnackbar("Total media size cannot exceed " +
                        CloudinaryUploadHelper.getMaxSizeString(userRole));
                return;
            }

            String mimeType = getContentResolver().getType(uri);
            boolean isVideo = mimeType != null && mimeType.startsWith("video/");

            mediaItems.add(new MediaPreviewAdapter.MediaItem(uri, fileSize, isVideo));
            totalMediaSize += fileSize;
        } catch (Exception e) {
            e.printStackTrace();
            showSnackbar("Error adding media");
        }
    }

    private long getFileSize(Uri uri) {
        try {
            Cursor cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null) {
                int sizeIndex = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
                cursor.moveToFirst();
                long size = cursor.getLong(sizeIndex);
                cursor.close();
                return size;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return 0;
    }

    private void updateMediaUI() {
        try {
            if (mediaItems.isEmpty()) {
                if (recyclerMediaPreview != null) {
                    recyclerMediaPreview.setVisibility(View.GONE);
                }
                if (layoutMediaSize != null) {
                    layoutMediaSize.setVisibility(View.GONE);
                }
            } else {
                if (recyclerMediaPreview != null) {
                    recyclerMediaPreview.setVisibility(View.VISIBLE);
                }
                if (layoutMediaSize != null) {
                    layoutMediaSize.setVisibility(View.VISIBLE);
                }
                if (mediaAdapter != null) {
                    mediaAdapter.notifyDataSetChanged();
                }

                String maxSizeStr = CloudinaryUploadHelper.getMaxSizeString(userRole);
                if (textMediaSize != null) {
                    textMediaSize.setText(String.format(Locale.US, "%.1f MB / %s",
                            totalMediaSize / (1024.0 * 1024.0), maxSizeStr));
                }
                if (progressMediaSize != null) {
                    int progress = (int) ((totalMediaSize * 100) / maxTotalSize);
                    progressMediaSize.setProgress(progress);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updatePostButton() {
        try {
            if (editPostContent == null || btnPost == null) return;

            String content = editPostContent.getText().toString().trim();
            boolean hasContent = !content.isEmpty();
            boolean hasCategory = !selectedCategory.isEmpty();

            btnPost.setEnabled(hasContent && hasCategory);
            btnPost.setAlpha(btnPost.isEnabled() ? 1.0f : 0.5f);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void createPost() {
        try {
            if (editPostContent == null) return;

            String content = editPostContent.getText().toString().trim();

            if (content.isEmpty() || selectedCategory.isEmpty()) {
                showSnackbar("Please fill all required fields");
                return;
            }

            // Show loading
            if (loadingOverlay != null) {
                loadingOverlay.setVisibility(View.VISIBLE);
            }
            if (textLoadingStatus != null) {
                textLoadingStatus.setText("Verifying post content...");
            }

            // Verify post with Gemini AI
            if (geminiVerifier != null) {
                geminiVerifier.verifyPost(content, selectedCategory, new GeminiPostVerifier.VerificationCallback() {
                    @Override
                    public void onVerificationComplete(GeminiPostVerifier.VerificationResult result) {
                        mainHandler.post(() -> {
                            try {
                                if (result.isApproved()) {
                                    // Post approved, proceed
                                    if (!mediaItems.isEmpty()) {
                                        uploadMediaAndPost(content);
                                    } else {
                                        savePost(content, new ArrayList<>());
                                    }
                                } else {
                                    // Post rejected
                                    if (loadingOverlay != null) {
                                        loadingOverlay.setVisibility(View.GONE);
                                    }
                                    showRejectionDialog(result);
                                }
                            } catch (Exception e) {
                                e.printStackTrace();
                                if (loadingOverlay != null) {
                                    loadingOverlay.setVisibility(View.GONE);
                                }
                                showSnackbar("Error processing verification");
                            }
                        });
                    }

                    @Override
                    public void onVerificationError(String error) {
                        mainHandler.post(() -> {
                            if (loadingOverlay != null) {
                                loadingOverlay.setVisibility(View.GONE);
                            }
                            showSnackbar("Verification error: " + error);
                        });
                    }
                });
            } else {
                // No verifier, proceed without verification
                if (!mediaItems.isEmpty()) {
                    uploadMediaAndPost(content);
                } else {
                    savePost(content, new ArrayList<>());
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            if (loadingOverlay != null) {
                loadingOverlay.setVisibility(View.GONE);
            }
            showSnackbar("Error creating post");
        }
    }

    private void showRejectionDialog(GeminiPostVerifier.VerificationResult result) {
        try {
            Dialog dialog = new Dialog(this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setContentView(R.layout.dialog_post_verification);

            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            dialog.setCancelable(false);

            // Get views
            ImageView iconStatus = dialog.findViewById(R.id.iconStatus);
            TextView textDialogTitle = dialog.findViewById(R.id.textDialogTitle);
            Chip chipCategory = dialog.findViewById(R.id.chipCategory);
            TextView textReason = dialog.findViewById(R.id.textReason);
            TextView textRecommendation = dialog.findViewById(R.id.textRecommendation);
            TextView textConfidence = dialog.findViewById(R.id.textConfidence);
            MaterialCardView cardRecommendation = dialog.findViewById(R.id.cardRecommendation);
            MaterialButton btnEditPost = dialog.findViewById(R.id.btnEditPost);
            MaterialButton btnCancel = dialog.findViewById(R.id.btnCancel);

            // Set data
            if (textDialogTitle != null) {
                textDialogTitle.setText("Post Rejected");
            }
            if (chipCategory != null) {
                chipCategory.setText("Detected: " + result.getCategory());
            }
            if (textReason != null) {
                textReason.setText(result.getReason());
            }
            if (textConfidence != null) {
                textConfidence.setText(String.format(Locale.US, "%.0f%%", result.getConfidenceScore() * 100));
            }

            if (result.getRecommendation() != null && !result.getRecommendation().isEmpty()) {
                if (cardRecommendation != null) {
                    cardRecommendation.setVisibility(View.VISIBLE);
                }
                if (textRecommendation != null) {
                    textRecommendation.setText(result.getRecommendation());
                }
            } else {
                if (cardRecommendation != null) {
                    cardRecommendation.setVisibility(View.GONE);
                }
            }

            // Set button actions
            if (btnEditPost != null) {
                btnEditPost.setOnClickListener(v -> dialog.dismiss());
            }

            if (btnCancel != null) {
                btnCancel.setOnClickListener(v -> {
                    dialog.dismiss();
                    finish();
                });
            }

            dialog.show();
        } catch (Exception e) {
            e.printStackTrace();
            showSnackbar("Error showing rejection dialog");
        }
    }

    private void uploadMediaAndPost(String content) {
        try {
            if (textLoadingStatus != null) {
                textLoadingStatus.setText("Uploading media...");
            }

            List<Uri> uriList = new ArrayList<>();
            for (MediaPreviewAdapter.MediaItem item : mediaItems) {
                uriList.add(item.getUri());
            }

            CloudinaryUploadHelper.uploadMedia(this, uriList, new CloudinaryUploadHelper.UploadCallback() {
                @Override
                public void onUploadProgress(int progress) {
                    runOnUiThread(() -> {
                        if (textLoadingStatus != null) {
                            textLoadingStatus.setText("Uploading... " + progress + "%");
                        }
                    });
                }

                @Override
                public void onUploadSuccess(List<String> uploadedUrls) {
                    runOnUiThread(() -> {
                        try {
                            if (textLoadingStatus != null) {
                                textLoadingStatus.setText("Creating post...");
                            }
                            savePost(content, uploadedUrls);
                        } catch (Exception e) {
                            e.printStackTrace();
                            if (loadingOverlay != null) {
                                loadingOverlay.setVisibility(View.GONE);
                            }
                            showSnackbar("Error saving post");
                        }
                    });
                }

                @Override
                public void onUploadError(String error) {
                    runOnUiThread(() -> {
                        if (loadingOverlay != null) {
                            loadingOverlay.setVisibility(View.GONE);
                        }
                        showSnackbar("Upload failed: " + error);
                    });
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
            if (loadingOverlay != null) {
                loadingOverlay.setVisibility(View.GONE);
            }
            showSnackbar("Error uploading media");
        }
    }

    private void savePost(String content, List<String> mediaUrls) {
        try {
            FirebaseUser currentUser = mAuth.getCurrentUser();
            if (currentUser == null) {
                showSnackbar("User not authenticated");
                return;
            }

            DatabaseReference communityPostsRef = FirebaseDatabase.getInstance()
                    .getReference("community_posts");

            String postId = communityPostsRef.push().getKey();
            if (postId == null) {
                showSnackbar("Error generating post ID");
                return;
            }

            Post post = new Post(
                    currentUser.getUid(),
                    userName,
                    currentUser.getEmail(),
                    userProfileImageUrl,
                    content,
                    System.currentTimeMillis(),
                    mediaUrls,
                    selectedCategory,
                    totalMediaSize
            );
            post.setPostId(postId);

            databaseReference.child("community_posts").child(postId).setValue(post)
                    .addOnSuccessListener(aVoid -> {
                        showSnackbar("Post created successfully!");
                        setResult(RESULT_OK);
                        finish();
                    })
                    .addOnFailureListener(e -> {
                        if (loadingOverlay != null) {
                            loadingOverlay.setVisibility(View.GONE);
                        }
                        showSnackbar("Failed to create post");
                    });
        } catch (Exception e) {
            e.printStackTrace();
            if (loadingOverlay != null) {
                loadingOverlay.setVisibility(View.GONE);
            }
            showSnackbar("Error saving post");
        }
    }

    /**
     * Safe Snackbar method to display messages without system UI errors
     * Uses Snackbar which is more reliable than Toast
     */
    private void showSnackbar(final String message) {
        if (message == null || message.isEmpty()) {
            return;
        }

        try {
            runOnUiThread(() -> {
                try {
                    if (rootView != null) {
                        Snackbar snackbar = Snackbar.make(rootView, message, Snackbar.LENGTH_SHORT);
                        snackbar.setBackgroundTint(getResources().getColor(android.R.color.black, null));
                        snackbar.setTextColor(getResources().getColor(android.R.color.white, null));
                        snackbar.show();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    // Silent fail - don't crash the app
                }
            });
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (geminiVerifier != null) {
                geminiVerifier.shutdown();
            }
            if (mainHandler != null) {
                mainHandler.removeCallbacksAndMessages(null);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        super.onDestroy();
    }
}