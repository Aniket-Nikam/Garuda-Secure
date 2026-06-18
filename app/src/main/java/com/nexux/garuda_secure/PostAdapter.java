package com.nexux.garuda_secure;

import android.content.Context;
import android.text.Layout;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.chip.Chip;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class PostAdapter extends RecyclerView.Adapter<PostAdapter.PostViewHolder> {

    private static final int MAX_LINES_COLLAPSED = 4;

    private List<Post> postList;
    private Context context;
    private OnPostDeleteListener deleteListener;
    private OnCommentClickListener commentClickListener;
    private OnPostClickListener postClickListener;
    private Map<String, String> userRoles;
    private Set<String> expandedPosts = new HashSet<>();

    public interface OnPostDeleteListener {
        void onDeletePost(Post post);
    }

    public interface OnCommentClickListener {
        void onCommentClick(Post post);
    }

    public interface OnPostClickListener {
        void onPostClick(Post post);
    }

    public PostAdapter(List<Post> postList, Context context,
                       OnPostDeleteListener deleteListener,
                       Map<String, String> userRoles) {
        this.postList = postList;
        this.context = context;
        this.deleteListener = deleteListener;
        this.userRoles = userRoles;
    }

    public void setCommentClickListener(OnCommentClickListener listener) {
        this.commentClickListener = listener;
    }

    public void setOnPostClickListener(OnPostClickListener listener) {
        this.postClickListener = listener;
    }

    @NonNull
    @Override
    public PostViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_post, parent, false);
        return new PostViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PostViewHolder holder, int position) {
        Post post = postList.get(position);

        // User info
        holder.textDisplayName.setText(post.getUserName());
        holder.textUsername.setText("@" + (post.getUserEmail() != null ?
                post.getUserEmail().split("@")[0] : "user"));
        holder.textTimestamp.setText(CommunityFragment.getTimeAgo(post.getTimestamp()));

        // Load avatar
        if (post.getUserProfileImage() != null && !post.getUserProfileImage().isEmpty()) {
            Glide.with(context)
                    .load(post.getUserProfileImage())
                    .placeholder(R.drawable.ic_profile)
                    .circleCrop()
                    .into(holder.userAvatar);
        } else {
            holder.userAvatar.setImageResource(R.drawable.ic_profile);
        }

        // Load verification badge
        loadVerificationBadge(holder, post.getUserId());

        // Category chip
        setupCategoryChip(holder, post.getCategory());

        // Post content with Read More functionality
        setupPostContent(holder, post);

        // Media preview
        setupMediaPreview(holder, post);

        // Engagement stats
        loadLikeCount(holder, post.getPostId());
        loadCommentCount(holder, post.getPostId());
        checkIfLiked(holder, post.getPostId());
        checkIfBookmarked(holder, post.getPostId());

        // Click listeners
        holder.itemView.setOnClickListener(v -> {
            if (postClickListener != null) {
                postClickListener.onPostClick(post);
            }
        });

        holder.btnComment.setOnClickListener(v -> {
            if (commentClickListener != null) {
                commentClickListener.onCommentClick(post);
            }
        });

        holder.btnLike.setOnClickListener(v -> toggleLike(post.getPostId()));
        holder.btnBookmark.setOnClickListener(v -> toggleBookmark(post.getPostId()));
        holder.btnShare.setOnClickListener(v -> sharePost(post));
        holder.btnMoreOptions.setOnClickListener(v -> {
            if (deleteListener != null) {
                deleteListener.onDeletePost(post);
            }
        });
    }

    private void setupPostContent(PostViewHolder holder, Post post) {
        String content = post.getContent();
        String postId = post.getPostId();
        boolean isExpanded = expandedPosts.contains(postId);

        holder.textContent.setText(content);

        // Post the runnable to ensure layout is complete
        holder.textContent.post(() -> {
            Layout layout = holder.textContent.getLayout();
            if (layout != null) {
                int lineCount = layout.getLineCount();

                if (lineCount > MAX_LINES_COLLAPSED) {
                    if (isExpanded) {
                        holder.textContent.setMaxLines(Integer.MAX_VALUE);
                        holder.btnReadMore.setText("Show less");
                        holder.btnReadMore.setVisibility(View.VISIBLE);
                    } else {
                        holder.textContent.setMaxLines(MAX_LINES_COLLAPSED);
                        holder.btnReadMore.setText("Read more");
                        holder.btnReadMore.setVisibility(View.VISIBLE);
                    }
                } else {
                    holder.btnReadMore.setVisibility(View.GONE);
                }
            }
        });

        holder.btnReadMore.setOnClickListener(v -> {
            if (expandedPosts.contains(postId)) {
                expandedPosts.remove(postId);
            } else {
                expandedPosts.add(postId);
            }
            notifyItemChanged(holder.getAdapterPosition());
        });
    }

    private void setupMediaPreview(PostViewHolder holder, Post post) {
        if (post.getMediaUrls() != null && !post.getMediaUrls().isEmpty()) {
            holder.recyclerPostMedia.setVisibility(View.VISIBLE);

            LinearLayoutManager layoutManager = new LinearLayoutManager(
                    context, LinearLayoutManager.HORIZONTAL, false);
            holder.recyclerPostMedia.setLayoutManager(layoutManager);

            PostMediaAdapter mediaAdapter = new PostMediaAdapter(
                    context,
                    post.getMediaUrls(),
                    url -> {
                        // Open post detail when media is clicked
                        if (postClickListener != null) {
                            postClickListener.onPostClick(post);
                        }
                    }
            );
            holder.recyclerPostMedia.setAdapter(mediaAdapter);
        } else {
            holder.recyclerPostMedia.setVisibility(View.GONE);
        }
    }

    private void setupCategoryChip(PostViewHolder holder, String category) {
        if (category == null || category.isEmpty()) {
            holder.categoryChip.setVisibility(View.GONE);
            return;
        }

        holder.categoryChip.setVisibility(View.VISIBLE);
        Map<String, String> categoryMap = getCategoryDisplayNames();
        String displayName = categoryMap.getOrDefault(category, category);
        holder.categoryChip.setText(displayName);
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

    private void loadVerificationBadge(PostViewHolder holder, String userId) {
        String role = userRoles.get(userId);
        if (role != null && !role.equalsIgnoreCase("user")) {
            DatabaseReference badgesRef = FirebaseDatabase.getInstance()
                    .getReference("badges").child(role.toLowerCase());

            badgesRef.addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(@NonNull DataSnapshot snapshot) {
                    if (snapshot.exists()) {
                        String imageUrl = snapshot.child("imageUrl").getValue(String.class);
                        if (imageUrl != null) {
                            holder.verificationBadge.setVisibility(View.VISIBLE);
                            Glide.with(context)
                                    .load(imageUrl)
                                    .into(holder.verificationBadge);
                        }
                    }
                }

                @Override
                public void onCancelled(@NonNull DatabaseError error) {}
            });
        } else {
            holder.verificationBadge.setVisibility(View.GONE);
        }
    }

    private void loadLikeCount(PostViewHolder holder, String postId) {
        DatabaseReference likesRef = FirebaseDatabase.getInstance()
                .getReference("post_likes").child(postId);

        likesRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                long count = snapshot.getChildrenCount();
                holder.textLikeCount.setText(String.valueOf(count));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void loadCommentCount(PostViewHolder holder, String postId) {
        DatabaseReference commentsRef = FirebaseDatabase.getInstance()
                .getReference("post_comments").child(postId);

        commentsRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                long count = snapshot.getChildrenCount();
                holder.textCommentCount.setText(String.valueOf(count));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void checkIfLiked(PostViewHolder holder, String postId) {
        String currentUserId = com.google.firebase.auth.FirebaseAuth.getInstance()
                .getCurrentUser() != null ?
                com.google.firebase.auth.FirebaseAuth.getInstance()
                        .getCurrentUser().getUid() : null;

        if (currentUserId == null) return;

        DatabaseReference likeRef = FirebaseDatabase.getInstance()
                .getReference("post_likes").child(postId).child(currentUserId);

        likeRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    holder.iconLike.setImageResource(R.drawable.ic_like_filled);
                    holder.iconLike.setColorFilter(context.getColor(R.color.ios_red));
                } else {
                    holder.iconLike.setImageResource(R.drawable.ic_like);
                    holder.iconLike.setColorFilter(context.getColor(R.color.grey));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void checkIfBookmarked(PostViewHolder holder, String postId) {
        String currentUserId = com.google.firebase.auth.FirebaseAuth.getInstance()
                .getCurrentUser() != null ?
                com.google.firebase.auth.FirebaseAuth.getInstance()
                        .getCurrentUser().getUid() : null;

        if (currentUserId == null) return;

        DatabaseReference bookmarkRef = FirebaseDatabase.getInstance()
                .getReference("user_bookmarks").child(currentUserId).child(postId);

        bookmarkRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    holder.btnBookmark.setImageResource(R.drawable.ic_bookmark_filled);
                    holder.btnBookmark.setColorFilter(context.getColor(R.color.purple_primary));
                } else {
                    holder.btnBookmark.setImageResource(R.drawable.ic_bookmark);
                    holder.btnBookmark.setColorFilter(context.getColor(R.color.grey));
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void toggleLike(String postId) {
        String currentUserId = com.google.firebase.auth.FirebaseAuth.getInstance()
                .getCurrentUser() != null ?
                com.google.firebase.auth.FirebaseAuth.getInstance()
                        .getCurrentUser().getUid() : null;

        if (currentUserId == null) return;

        DatabaseReference likeRef = FirebaseDatabase.getInstance()
                .getReference("post_likes").child(postId).child(currentUserId);

        likeRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    likeRef.removeValue();
                } else {
                    likeRef.setValue(true);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void toggleBookmark(String postId) {
        String currentUserId = com.google.firebase.auth.FirebaseAuth.getInstance()
                .getCurrentUser() != null ?
                com.google.firebase.auth.FirebaseAuth.getInstance()
                        .getCurrentUser().getUid() : null;

        if (currentUserId == null) return;

        DatabaseReference bookmarkRef = FirebaseDatabase.getInstance()
                .getReference("user_bookmarks").child(currentUserId).child(postId);

        bookmarkRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    bookmarkRef.removeValue();
                } else {
                    bookmarkRef.setValue(true);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void sharePost(Post post) {
        android.content.Intent shareIntent = new android.content.Intent(
                android.content.Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(android.content.Intent.EXTRA_TEXT,
                "Check out this post on Garuda Secure:\n\n" + post.getContent());
        context.startActivity(android.content.Intent.createChooser(
                shareIntent, "Share post via"));
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    static class PostViewHolder extends RecyclerView.ViewHolder {
        ShapeableImageView userAvatar;
        ImageView verificationBadge;
        TextView textDisplayName, textUsername, textTimestamp, textContent;
        TextView btnReadMore;
        TextView textLikeCount, textCommentCount;
        Chip categoryChip;
        RecyclerView recyclerPostMedia;
        View btnLike, btnComment, btnShare;
        ImageView btnBookmark, btnMoreOptions, iconLike;

        public PostViewHolder(@NonNull View itemView) {
            super(itemView);
            userAvatar = itemView.findViewById(R.id.userAvatar);
            verificationBadge = itemView.findViewById(R.id.verificationBadge);
            textDisplayName = itemView.findViewById(R.id.textDisplayName);
            textUsername = itemView.findViewById(R.id.textUsername);
            textTimestamp = itemView.findViewById(R.id.textTimestamp);
            textContent = itemView.findViewById(R.id.textContent);
            btnReadMore = itemView.findViewById(R.id.btnReadMore);
            textLikeCount = itemView.findViewById(R.id.textLikeCount);
            textCommentCount = itemView.findViewById(R.id.textCommentCount);
            categoryChip = itemView.findViewById(R.id.categoryChip);
            recyclerPostMedia = itemView.findViewById(R.id.recyclerPostMedia);
            btnLike = itemView.findViewById(R.id.btnLike);
            btnComment = itemView.findViewById(R.id.btnComment);
            btnShare = itemView.findViewById(R.id.btnShare);
            btnBookmark = itemView.findViewById(R.id.btnBookmark);
            btnMoreOptions = itemView.findViewById(R.id.btnMoreOptions);
            iconLike = itemView.findViewById(R.id.iconLike);
        }
    }
}