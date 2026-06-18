package com.nexux.garuda_secure;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;

import java.util.List;
import java.util.Map;

public class PostCompactAdapter extends RecyclerView.Adapter<PostCompactAdapter.ViewHolder> {

    private List<Post> postList;
    private Context context;
    private Map<String, String> userRoles;
    private Map<String, String> badgeImageUrls; // userId → badge imageUrl
    private OnPostClickListener onPostClickListener;

    public interface OnPostClickListener {
        void onPostClick(Post post);
    }

    public PostCompactAdapter(List<Post> postList, Context context,
                              Map<String, String> userRoles,
                              Map<String, String> badgeImageUrls) {
        this.postList = postList;
        this.context = context;
        this.userRoles = userRoles;
        this.badgeImageUrls = badgeImageUrls;
    }

    public void setOnPostClickListener(OnPostClickListener listener) {
        this.onPostClickListener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_post_compact, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Post post = postList.get(position);

        // Category icon
        holder.tvCategoryIcon.setText(getCategoryIcon(post.getCategory()));

        // Author name
        holder.tvAuthorName.setText(post.getUserName() != null ? post.getUserName() : "Unknown User");

        // Timestamp
        holder.tvTimestamp.setText(getTimeAgo(post.getTimestamp()));

        // Title
        holder.tvPostTitle.setText(post.getTitle() != null ? post.getTitle() : "Untitled Post");

        // Preview
        holder.tvPostPreview.setText(getPostPreview(post.getContent()));

        // Category name
        holder.tvCategoryName.setText(getCategoryName(post.getCategory()));

        // Engagement
        holder.tvLikesCount.setText(String.valueOf(post.getLikeCount()));
        holder.tvCommentsCount.setText(String.valueOf(post.getCommentCount()));

        // ── Badge logic ──
        String role = userRoles.get(post.getUserId());
        String badgeUrl = badgeImageUrls != null ? badgeImageUrls.get(post.getUserId()) : null;

        boolean isTrustedRole = "government".equals(role)
                || "admin".equals(role)
                || "cybersec".equals(role);

        if (isTrustedRole && badgeUrl != null) {
            // Show the actual badge image fetched from Firebase
            holder.ivVerifiedBadge.setVisibility(View.VISIBLE);
            Glide.with(context)
                    .load(badgeUrl)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .placeholder(R.drawable.ic_verified)
                    .error(R.drawable.ic_verified)
                    .into(holder.ivVerifiedBadge);

            // Show role label: Government / Admin / Cyber Security
            holder.tvRoleBadge.setVisibility(View.VISIBLE);
            holder.tvRoleBadge.setText(getRoleLabel(role));
        } else {
            holder.ivVerifiedBadge.setVisibility(View.GONE);
            holder.tvRoleBadge.setVisibility(View.GONE);
        }

        // Priority badge
        if (isHighPriority(post.getCategory())) {
            holder.tvPriorityBadge.setVisibility(View.VISIBLE);
            holder.tvPriorityBadge.setText("HIGH");
        } else {
            holder.tvPriorityBadge.setVisibility(View.GONE);
        }

        // Click
        holder.itemView.setOnClickListener(v -> {
            if (onPostClickListener != null) onPostClickListener.onPostClick(post);
        });
    }

    @Override
    public int getItemCount() {
        return postList.size();
    }

    private String getRoleLabel(String role) {
        if (role == null) return "";
        switch (role) {
            case "government": return "GOVERNMENT";
            case "admin":      return "ADMIN";
            case "cybersec":   return "CYBER SEC";
            default:           return role.toUpperCase();
        }
    }

    private String getCategoryIcon(String category) {
        if (category == null) return "💬";
        switch (category) {
            case "notice":        return "📢";
            case "advisory":      return "📋";
            case "awareness":     return "🚨";
            case "scam":          return "⚠️";
            case "security_risk": return "🛡️";
            case "new_fraud":     return "🔥";
            case "question":      return "❓";
            default:              return "💬";
        }
    }

    private String getCategoryName(String category) {
        if (category == null) return "General";
        switch (category) {
            case "notice":        return "Notice";
            case "advisory":      return "Advisory";
            case "awareness":     return "Awareness";
            case "scam":          return "Scam Alert";
            case "security_risk": return "Security";
            case "new_fraud":     return "New Fraud";
            case "question":      return "Question";
            default:              return "General";
        }
    }

    private String getPostPreview(String content) {
        if (content == null || content.isEmpty()) return "No preview available";
        String cleaned = content.trim().replaceAll("\\s+", " ");
        return cleaned.length() > 100 ? cleaned.substring(0, 100) + "..." : cleaned;
    }

    private String getTimeAgo(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;
        if (diff < DateUtils.MINUTE_IN_MILLIS) return "Just now";
        if (diff < DateUtils.HOUR_IN_MILLIS)   return (diff / DateUtils.MINUTE_IN_MILLIS) + "m ago";
        if (diff < DateUtils.DAY_IN_MILLIS)    return (diff / DateUtils.HOUR_IN_MILLIS)   + "h ago";
        if (diff < DateUtils.WEEK_IN_MILLIS)   return (diff / DateUtils.DAY_IN_MILLIS)    + "d ago";
        return (diff / DateUtils.WEEK_IN_MILLIS) + "w ago";
    }

    private boolean isHighPriority(String category) {
        return category != null && (
                category.equals("scam") ||
                        category.equals("security_risk") ||
                        category.equals("new_fraud"));
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvCategoryIcon;
        TextView tvPriorityBadge;
        TextView tvAuthorName;
        ImageView ivVerifiedBadge;  // Now loads actual badge image from Cloudinary
        TextView tvRoleBadge;
        TextView tvTimestamp;
        TextView tvPostTitle;
        TextView tvPostPreview;
        TextView tvCategoryName;
        TextView tvLikesCount;
        TextView tvCommentsCount;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCategoryIcon  = itemView.findViewById(R.id.tvCategoryIcon);
            tvPriorityBadge = itemView.findViewById(R.id.tvPriorityBadge);
            tvAuthorName    = itemView.findViewById(R.id.tvAuthorName);
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            tvRoleBadge     = itemView.findViewById(R.id.tvRoleBadge);
            tvTimestamp     = itemView.findViewById(R.id.tvTimestamp);
            tvPostTitle     = itemView.findViewById(R.id.tvPostTitle);
            tvPostPreview   = itemView.findViewById(R.id.tvPostPreview);
            tvCategoryName  = itemView.findViewById(R.id.tvCategoryName);
            tvLikesCount    = itemView.findViewById(R.id.tvLikesCount);
            tvCommentsCount = itemView.findViewById(R.id.tvCommentsCount);
        }
    }
}