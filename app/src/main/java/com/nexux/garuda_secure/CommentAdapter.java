package com.nexux.garuda_secure;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.List;

public class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.CommentViewHolder> {

    private static final String TAG = "CommentAdapter";
    private final List<Comment> commentList;
    private final Context context;

    public CommentAdapter(List<Comment> commentList, Context context) {
        this.commentList = commentList;
        this.context = context;
    }

    @NonNull
    @Override
    public CommentViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_comment, parent, false);
        return new CommentViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CommentViewHolder holder, int position) {
        Comment comment = commentList.get(position);

        holder.textUserName.setText(comment.getUserName());
        holder.textCommentText.setText(comment.getCommentText());
        holder.textTimestamp.setText(CommunityFragment.getTimeAgo(comment.getTimestamp()));

        Glide.with(context)
                .load(comment.getUserProfileImage())
                .placeholder(R.drawable.ic_profile)
                .error(R.drawable.ic_profile)
                .circleCrop()
                .into(holder.userAvatar);

        displayCommentBadges(comment, holder.badgeContainer);
    }

    private void displayCommentBadges(Comment comment, LinearLayout badgeContainer) {
        badgeContainer.removeAllViews();
        badgeContainer.setVisibility(View.GONE);

        List<String> badgeIds = comment.getUserBadges();
        if (badgeIds == null || badgeIds.isEmpty()) {
            Log.d(TAG, "No badges for comment from: " + comment.getUserName());
            return;
        }

        Log.d(TAG, "Loading badges for comment. Badge count: " + badgeIds.size());
        badgeContainer.setVisibility(View.VISIBLE);

        Badge.getAllBadges(context, new Badge.BadgeCallback() {
            @Override
            public void onBadgesLoaded(Badge[] allBadges) {
                // Use HashSet to prevent duplicates
                java.util.Set<String> displayedBadges = new java.util.HashSet<>();

                for (int i = 0; i < badgeIds.size() && displayedBadges.size() < 2; i++) {
                    String badgeId = badgeIds.get(i);

                    // Skip if already displayed
                    if (displayedBadges.contains(badgeId)) {
                        Log.d(TAG, "Skipping duplicate badge: " + badgeId);
                        continue;
                    }

                    Badge badge = findBadgeById(allBadges, badgeId);

                    if (badge != null) {
                        ImageView badgeView = new ImageView(context);
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                                dpToPx(16), dpToPx(16));
                        params.setMargins(dpToPx(3), 0, 0, 0);
                        badgeView.setLayoutParams(params);
                        badgeView.setScaleType(ImageView.ScaleType.CENTER_CROP);

                        Glide.with(context)
                                .load(badge.getImageUrl())
                                .placeholder(R.drawable.ic_profile)
                                .error(R.drawable.ic_profile)
                                .circleCrop()
                                .into(badgeView);

                        badgeContainer.addView(badgeView);
                        displayedBadges.add(badgeId); // Mark as displayed
                        Log.d(TAG, "Badge displayed: " + badge.getName());
                    }
                }
            }

            @Override
            public void onError(String error) {
                Log.e(TAG, "Failed to load badges: " + error);
                badgeContainer.setVisibility(View.GONE);
            }
        });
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
        float density = context.getResources().getDisplayMetrics().density;
        return (int) (dp * density);
    }

    @Override
    public int getItemCount() {
        return commentList.size();
    }

    public static class CommentViewHolder extends RecyclerView.ViewHolder {
        ShapeableImageView userAvatar;
        TextView textUserName;
        TextView textCommentText;
        TextView textTimestamp;
        LinearLayout badgeContainer;

        public CommentViewHolder(@NonNull View itemView) {
            super(itemView);
            userAvatar = itemView.findViewById(R.id.userAvatar);
            textUserName = itemView.findViewById(R.id.textUserName);
            textCommentText = itemView.findViewById(R.id.textCommentText);
            textTimestamp = itemView.findViewById(R.id.textTimestamp);
            badgeContainer = itemView.findViewById(R.id.badgeContainer);
        }
    }
}