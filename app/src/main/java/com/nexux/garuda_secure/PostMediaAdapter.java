package com.nexux.garuda_secure;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

public class PostMediaAdapter extends RecyclerView.Adapter<PostMediaAdapter.MediaViewHolder> {

    private Context context;
    private List<String> mediaUrls;
    private OnMediaClickListener clickListener;

    public interface OnMediaClickListener {
        void onMediaClick(String url);
    }

    public PostMediaAdapter(Context context, List<String> mediaUrls, OnMediaClickListener clickListener) {
        this.context = context;
        this.mediaUrls = mediaUrls;
        this.clickListener = clickListener;
    }

    @NonNull
    @Override
    public MediaViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_post_media, parent, false);
        return new MediaViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MediaViewHolder holder, int position) {
        String mediaUrl = mediaUrls.get(position);

        // Check if it's a video
        boolean isVideo = mediaUrl.contains("/video/") ||
                mediaUrl.contains(".mp4") ||
                mediaUrl.contains(".mov");

        if (isVideo) {
            holder.playIcon.setVisibility(View.VISIBLE);
        } else {
            holder.playIcon.setVisibility(View.GONE);
        }

        // Load media with Glide
        RequestOptions options = new RequestOptions()
                .centerCrop()
                .transform(new RoundedCorners(24));

        Glide.with(context)
                .load(mediaUrl)
                .apply(options)
                .placeholder(R.drawable.ic_image)
                .error(R.drawable.ic_image)
                .into(holder.mediaImage);

        // Handle single vs multiple media
        if (mediaUrls.size() == 1) {
            // Single media - larger size
            holder.cardView.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
            holder.cardView.getLayoutParams().height = dpToPx(300);
        } else {
            // Multiple media - smaller size
            holder.cardView.getLayoutParams().width = dpToPx(280);
            holder.cardView.getLayoutParams().height = dpToPx(200);
        }

        holder.cardView.setOnClickListener(v -> {
            if (clickListener != null) {
                clickListener.onMediaClick(mediaUrl);
            }
        });
    }

    @Override
    public int getItemCount() {
        return mediaUrls.size();
    }

    private int dpToPx(int dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return (int) (dp * density);
    }

    static class MediaViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardView;
        ImageView mediaImage, playIcon;

        public MediaViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = (MaterialCardView) itemView;
            mediaImage = itemView.findViewById(R.id.mediaImage);
            playIcon = itemView.findViewById(R.id.playIcon);
        }
    }
}