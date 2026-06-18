package com.nexux.garuda_secure;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.chip.Chip;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CreatePostDialogFragment extends DialogFragment {

    private static final long MAX_TOTAL_SIZE = 50 * 1024 * 1024; // 50 MB
    private static final int MAX_CHAR_COUNT = 5000;

    private EditText editPostContent;
    private TextView btnPost, textCharCount, textUserName, textSelectedCategory;
    private TextView textMediaSize, textLoadingStatus;
    private ImageView btnCloseDialog;
    private LinearLayout btnAddMedia, layoutMediaSize;
    private FrameLayout loadingOverlay;
    private ProgressBar progressMediaSize;
    private ShapeableImageView userAvatar;
    private RecyclerView recyclerMediaPreview;

    private Chip chipAwareness, chipScam, chipQuestion, chipOther;

    private FirebaseUser currentUser;
    private MediaPreviewAdapter mediaAdapter;
    private List<MediaPreviewAdapter.MediaItem> mediaItems = new ArrayList<>();
    private List<Uri> selectedMediaUris = new ArrayList<>();
    private long currentTotalSize = 0;
    private String selectedCategory = null;

    private ActivityResultLauncher<Intent> mediaPickerLauncher;

    public interface OnPostCreatedListener {
        void onPostCreated();
    }

    private OnPostCreatedListener postCreatedListener;

    public void setPostCreatedListener(OnPostCreatedListener listener) {
        this.postCreatedListener = listener;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NORMAL, R.style.FullScreenDialogStyle);

        // Media picker launcher
        mediaPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        handleMediaSelection(result.getData());
                    }
                });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_post_thread, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        currentUser = FirebaseAuth.getInstance().getCurrentUser();

        initViews(view);
        setupMediaRecyclerView();
        loadUserProfile();
        setupListeners();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            getDialog().getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    private void initViews(View view) {
        btnCloseDialog = view.findViewById(R.id.btnCloseDialog);
        btnPost = view.findViewById(R.id.btnPost);
        editPostContent = view.findViewById(R.id.editPostContent);
        textCharCount = view.findViewById(R.id.textCharCount);
        textUserName = view.findViewById(R.id.textUserName);
        textSelectedCategory = view.findViewById(R.id.textSelectedCategory);
        userAvatar = view.findViewById(R.id.userAvatar);
        btnAddMedia = view.findViewById(R.id.btnAddMedia);
        recyclerMediaPreview = view.findViewById(R.id.recyclerMediaPreview);
        layoutMediaSize = view.findViewById(R.id.layoutMediaSize);
        textMediaSize = view.findViewById(R.id.textMediaSize);
        progressMediaSize = view.findViewById(R.id.progressMediaSize);
        loadingOverlay = view.findViewById(R.id.loadingOverlay);
        textLoadingStatus = view.findViewById(R.id.textLoadingStatus);

        chipAwareness = view.findViewById(R.id.chipAwareness);
        chipScam = view.findViewById(R.id.chipScam);
        chipQuestion = view.findViewById(R.id.chipQuestion);
        chipOther = view.findViewById(R.id.chipOther);
    }

    private void setupMediaRecyclerView() {
        LinearLayoutManager layoutManager = new LinearLayoutManager(
                getContext(), LinearLayoutManager.HORIZONTAL, false);
        recyclerMediaPreview.setLayoutManager(layoutManager);

        mediaAdapter = new MediaPreviewAdapter(mediaItems, getContext(), position -> {
            removeMedia(position);
        });
        recyclerMediaPreview.setAdapter(mediaAdapter);
    }

    private void loadUserProfile() {
        if (currentUser != null) {
            textUserName.setText(currentUser.getDisplayName() != null ?
                    currentUser.getDisplayName() : "User");

            if (currentUser.getPhotoUrl() != null) {
                Glide.with(this)
                        .load(currentUser.getPhotoUrl())
                        .placeholder(R.drawable.ic_profile)
                        .circleCrop()
                        .into(userAvatar);
            }
        }
    }

    private void setupListeners() {
        btnCloseDialog.setOnClickListener(v -> dismiss());

        btnPost.setOnClickListener(v -> createPost());

        btnAddMedia.setOnClickListener(v -> openMediaPicker());

        // Character counter
        editPostContent.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateCharCount(s.length());
                updatePostButtonState();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        // Category chips
        chipAwareness.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectCategory("awareness", "🚨 Awareness");
                uncheckOtherChips(chipAwareness);
            }
        });

        chipScam.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectCategory("scam", "⚠️ Scam Alert");
                uncheckOtherChips(chipScam);
            }
        });

        chipQuestion.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectCategory("question", "❓ Question");
                uncheckOtherChips(chipQuestion);
            }
        });

        chipOther.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectCategory("other", "💬 Other");
                uncheckOtherChips(chipOther);
            }
        });
    }

    private void selectCategory(String category, String displayText) {
        selectedCategory = category;
        textSelectedCategory.setText(displayText);
        updatePostButtonState();
    }

    private void uncheckOtherChips(Chip selectedChip) {
        if (selectedChip != chipAwareness) chipAwareness.setChecked(false);
        if (selectedChip != chipScam) chipScam.setChecked(false);
        if (selectedChip != chipQuestion) chipQuestion.setChecked(false);
        if (selectedChip != chipOther) chipOther.setChecked(false);
    }

    private void updateCharCount(int count) {
        textCharCount.setText(count + "/" + MAX_CHAR_COUNT);
        if (count > MAX_CHAR_COUNT * 0.9) {
            textCharCount.setTextColor(getResources().getColor(R.color.ios_red));
        } else {
            textCharCount.setTextColor(getResources().getColor(android.R.color.darker_gray));
        }
    }

    private void updatePostButtonState() {
        boolean hasContent = editPostContent.getText().toString().trim().length() > 0;
        boolean hasCategory = selectedCategory != null;
        btnPost.setEnabled(hasContent && hasCategory);
        btnPost.setAlpha(hasContent && hasCategory ? 1.0f : 0.5f);
    }

    private void openMediaPicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        String[] mimeTypes = {"image/*", "video/*"};
        intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        mediaPickerLauncher.launch(Intent.createChooser(intent, "Select Media"));
    }

    private void handleMediaSelection(Intent data) {
        if (data.getClipData() != null) {
            // Multiple files selected
            int count = data.getClipData().getItemCount();
            for (int i = 0; i < count; i++) {
                Uri uri = data.getClipData().getItemAt(i).getUri();
                addMediaItem(uri);
            }
        } else if (data.getData() != null) {
            // Single file selected
            addMediaItem(data.getData());
        }
    }

    private void addMediaItem(Uri uri) {
        long fileSize = getFileSize(uri);

        if (currentTotalSize + fileSize > MAX_TOTAL_SIZE) {
            Toast.makeText(getContext(),
                    "Total size exceeds 50 MB limit",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        String mimeType = getContext().getContentResolver().getType(uri);
        boolean isVideo = mimeType != null && mimeType.startsWith("video/");

        MediaPreviewAdapter.MediaItem item = new MediaPreviewAdapter.MediaItem(uri, fileSize, isVideo);
        mediaItems.add(item);
        selectedMediaUris.add(uri);
        currentTotalSize += fileSize;

        updateMediaUI();
    }

    private void removeMedia(int position) {
        if (position >= 0 && position < mediaItems.size()) {
            MediaPreviewAdapter.MediaItem item = mediaItems.get(position);
            currentTotalSize -= item.getSize();
            mediaItems.remove(position);
            selectedMediaUris.remove(position);
            mediaAdapter.notifyItemRemoved(position);
            updateMediaUI();
        }
    }

    private void updateMediaUI() {
        if (mediaItems.isEmpty()) {
            recyclerMediaPreview.setVisibility(View.GONE);
            layoutMediaSize.setVisibility(View.GONE);
        } else {
            recyclerMediaPreview.setVisibility(View.VISIBLE);
            layoutMediaSize.setVisibility(View.VISIBLE);
            mediaAdapter.notifyDataSetChanged();

            // Update size indicator
            float sizeMB = currentTotalSize / (1024f * 1024f);
            textMediaSize.setText(String.format(Locale.US, "%.1f MB / 50 MB", sizeMB));

            int progress = (int) ((currentTotalSize / (float) MAX_TOTAL_SIZE) * 100);
            progressMediaSize.setProgress(progress);
        }
    }

    private long getFileSize(Uri uri) {
        try {
            Cursor cursor = getContext().getContentResolver().query(uri, null, null, null, null);
            if (cursor != null) {
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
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

    private void createPost() {
        String content = editPostContent.getText().toString().trim();

        if (content.isEmpty() || selectedCategory == null) {
            Toast.makeText(getContext(), "Please enter content and select category",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        if (currentUser == null) {
            Toast.makeText(getContext(), "Please login first", Toast.LENGTH_SHORT).show();
            return;
        }

        showLoading(true, "Creating post...");
        btnPost.setEnabled(false);

        if (!selectedMediaUris.isEmpty()) {
            // Upload media first
            textLoadingStatus.setText("Uploading media...");
            CloudinaryUploadHelper.uploadMedia(getContext(), selectedMediaUris,
                    new CloudinaryUploadHelper.UploadCallback() {
                        @Override
                        public void onUploadProgress(int progress) {
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() ->
                                        textLoadingStatus.setText("Uploading media... " + progress + "%"));
                            }
                        }

                        @Override
                        public void onUploadSuccess(List<String> uploadedUrls) {
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> {
                                    textLoadingStatus.setText("Saving post...");
                                    savePostToFirebase(content, uploadedUrls);
                                });
                            }
                        }

                        @Override
                        public void onUploadError(String error) {
                            if (getActivity() != null) {
                                getActivity().runOnUiThread(() -> {
                                    showLoading(false, null);
                                    btnPost.setEnabled(true);
                                    Toast.makeText(getContext(), "Upload failed: " + error,
                                            Toast.LENGTH_SHORT).show();
                                });
                            }
                        }
                    });
        } else {
            // No media, save directly
            savePostToFirebase(content, new ArrayList<>());
        }
    }

    private void savePostToFirebase(String content, List<String> mediaUrls) {
        DatabaseReference postsRef = FirebaseDatabase.getInstance().getReference("posts");
        String postId = postsRef.push().getKey();

        if (postId == null) {
            showLoading(false, null);
            Toast.makeText(getContext(), "Failed to create post", Toast.LENGTH_SHORT).show();
            return;
        }

        Post post = new Post(
                currentUser.getUid(),
                currentUser.getDisplayName() != null ? currentUser.getDisplayName() : "Anonymous",
                currentUser.getEmail(),
                currentUser.getPhotoUrl() != null ? currentUser.getPhotoUrl().toString() : null,
                content,
                System.currentTimeMillis(),
                mediaUrls,
                selectedCategory,
                currentTotalSize
        );
        post.setPostId(postId);

        postsRef.child(postId).setValue(post)
                .addOnSuccessListener(aVoid -> {
                    showLoading(false, null);
                    Toast.makeText(getContext(), "Post created successfully",
                            Toast.LENGTH_SHORT).show();

                    if (postCreatedListener != null) {
                        postCreatedListener.onPostCreated();
                    }
                    dismiss();
                })
                .addOnFailureListener(e -> {
                    showLoading(false, null);
                    btnPost.setEnabled(true);
                    Toast.makeText(getContext(), "Failed to create post: " + e.getMessage(),
                            Toast.LENGTH_SHORT).show();
                });
    }

    private void showLoading(boolean show, String message) {
        loadingOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        if (message != null) {
            textLoadingStatus.setText(message);
        }
    }
}