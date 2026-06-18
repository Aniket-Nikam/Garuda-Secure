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

public class RecentActivityAdapter extends RecyclerView.Adapter<RecentActivityAdapter.ViewHolder> {

    private List<Post> postList;
    private Context context;
    private Map<String, String> userRoles;
    private OnPostClickListener onPostClickListener;

    public interface OnPostClickListener {
        void onPostClick(Post post);
    }

    public RecentActivityAdapter(List<Post> postList, Context context, Map<String, String> userRoles) {
        this.postList = postList;
        this.context = context;
        this.userRoles = userRoles;
    }

    public void setOnPostClickListener(OnPostClickListener listener) {
        this.onPostClickListener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_recent_activity, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Post post = postList.get(position);

        // Set category icon
        String categoryIcon = getCategoryIcon(post.getCategory());
        holder.tvActivityIcon.setText(categoryIcon);

        // Set author name
        holder.tvAuthorName.setText(post.getUserName() != null ? post.getUserName() : "Unknown User");

        // Set timestamp
        String timeAgo = getTimeAgo(post.getTimestamp());
        holder.tvTimestamp.setText(timeAgo);

        // Set activity description
        String activityText = getActivityDescription(post);
        holder.tvActivityText.setText(activityText);

        // Set category name
        String categoryName = getCategoryName(post.getCategory());
        holder.tvCategoryName.setText(categoryName);

        // Show verified badge for admins/moderators
        String role = userRoles.get(post.getUserId());
        if (role != null && (role.equals("admin") || role.equals("moderator"))) {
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
            case "notice": return "📢";
            case "advisory": return "📋";
            case "awareness": return "🚨";
            case "scam": return "⚠️";
            case "security_risk": return "🛡️";
            case "new_fraud": return "🔥";
            case "question": return "❓";
            default: return "💬";
        }
    }

    private String getCategoryName(String category) {
        if (category == null) return "General";

        switch (category) {
            case "notice": return "Notice";
            case "advisory": return "Advisory";
            case "awareness": return "Awareness";
            case "scam": return "Scam Alert";
            case "security_risk": return "Security";
            case "new_fraud": return "New Fraud";
            case "question": return "Question";
            default: return "General";
        }
    }

    private String getActivityDescription(Post post) {
        String title = post.getTitle() != null ? post.getTitle() : "a post";

        // Truncate title if too long
        if (title.length() > 50) {
            title = title.substring(0, 50) + "...";
        }

        String categoryName = getCategoryName(post.getCategory());
        return "Posted in " + categoryName + ": " + title;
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
        TextView tvActivityIcon;
        TextView tvAuthorName;
        ImageView ivVerifiedBadge;
        TextView tvTimestamp;
        TextView tvActivityText;
        TextView tvCategoryName;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvActivityIcon = itemView.findViewById(R.id.tvActivityIcon);
            tvAuthorName = itemView.findViewById(R.id.tvAuthorName);
            ivVerifiedBadge = itemView.findViewById(R.id.ivVerifiedBadge);
            tvTimestamp = itemView.findViewById(R.id.tvTimestamp);
            tvActivityText = itemView.findViewById(R.id.tvActivityText);
            tvCategoryName = itemView.findViewById(R.id.tvCategoryName);
        }
    }
}