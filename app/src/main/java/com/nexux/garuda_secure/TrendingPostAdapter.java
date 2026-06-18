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

import java.util.List;
import java.util.Map;

public class TrendingPostAdapter extends RecyclerView.Adapter<TrendingPostAdapter.ViewHolder> {

    private List<Post> postList;
    private Context context;
    private Map<String, String> userRoles;
    private OnPostClickListener onPostClickListener;

    public interface OnPostClickListener {
        void onPostClick(Post post);
    }

    public TrendingPostAdapter(List<Post> postList, Context context, Map<String, String> userRoles) {
        this.postList = postList;
        this.context = context;
        this.userRoles = userRoles;
    }

    public void setOnPostClickListener(OnPostClickListener listener) {
        this.onPostClickListener = listener;
    }

    /**
     * Update the post list — ordering is managed by HomeFragment, no re-sort here.
     */
    public void updatePosts(List<Post> newPostList) {
        this.postList = newPostList;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_trending_post, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Post post = postList.get(position);

        // Set category icon
        String categoryIcon = getCategoryIcon(post.getCategory());
        holder.tvCategoryIcon.setText(categoryIcon);

        // Set author name
        holder.tvAuthorName.setText(post.getUserName() != null ? post.getUserName() : "Unknown User");

        // Set timestamp
        String timeAgo = getTimeAgo(post.getTimestamp());
        holder.tvTimestamp.setText(timeAgo);

        // Set post title
        holder.tvPostTitle.setText(post.getTitle() != null ? post.getTitle() : "Untitled Post");

        // Calculate engagement (likes + comments)
        int engagement = post.getLikeCount() + post.getCommentCount();
        holder.tvEngagement.setText(String.valueOf(engagement));

        // Show verified badge for government, admin, or cybersec roles
        String role = userRoles.get(post.getUserId());
        if (role != null && (role.equals("government") || role.equals("admin") || role.equals("cybersec"))) {
            holder.ivVerifiedBadge.setVisibility(View.VISIBLE);
        } else {
            holder.ivVerifiedBadge.setVisibility(View.GONE);
        }

        // Click listener
        holder.itemView.setOnClickListener(v -> {
            if (onPostClickListener != null) {
                onPostClickListener.onPostClick(post);
            }
        });
    }

    @Override
    public int getItemCount() {
        return postList.size();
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

    private String getTimeAgo(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        if (diff < DateUtils.MINUTE_IN_MILLIS) {
            return "Just now";
        } else if (diff < DateUtils.HOUR_IN_MILLIS) {
            long minutes = diff / DateUtils.MINUTE_IN_MILLIS;
            return minutes + "m ago";
        } else if (diff < DateUtils.DAY_IN_MILLIS) {
            long hours = diff / DateUtils.HOUR_IN_MILLIS;
            return hours + "h ago";
        } else if (diff < DateUtils.WEEK_IN_MILLIS) {
            long days = diff / DateUtils.DAY_IN_MILLIS;
            return days + "d ago";
        } else {
            long weeks = diff / DateUtils.WEEK_IN_MILLIS;
            return weeks + "w ago";
        }
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvCategoryIcon;
        TextView tvAuthorName;
        ImageView ivVerifiedBadge;
        TextView tvTimestamp;
        TextView tvPostTitle;
        TextView tvEngagement;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvCategoryIcon = itemView.findViewById(R.id.tvCategoryIcon);
            tvAuthorName   = itemView.findViewById(R.id.tvAuthorName);
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            tvTimestamp    = itemView.findViewById(R.id.tvTimestamp);
            tvPostTitle    = itemView.findViewById(R.id.tvPostTitle);
            tvEngagement   = itemView.findViewById(R.id.tvEngagement);
        }
    }
}