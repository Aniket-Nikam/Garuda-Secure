package com.nexux.garuda_secure;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.List;

public class BadgeGridAdapter extends RecyclerView.Adapter<BadgeGridAdapter.BadgeGridViewHolder> {

    private final List<Badge> badgeList;
    private final Context context;

    public BadgeGridAdapter(List<Badge> badgeList, Context context) {
        this.badgeList = badgeList;
        this.context = context;
    }

    @NonNull
    @Override
    public BadgeGridViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_badge_grid, parent, false);
        return new BadgeGridViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BadgeGridViewHolder holder, int position) {
        Badge badge = badgeList.get(position);

        holder.textBadgeName.setText(badge.getName());
        holder.textBadgeInfo.setText(badge.getInfo());

        // Load badge image from Cloudinary
        Glide.with(context)
                .load(badge.getImageUrl())
                .placeholder(R.drawable.ic_profile)
                .error(R.drawable.ic_profile)
                .into(holder.badgeImage);
    }

    @Override
    public int getItemCount() {
        return badgeList.size();
    }

    public static class BadgeGridViewHolder extends RecyclerView.ViewHolder {
        ImageView badgeImage;
        TextView textBadgeName;
        TextView textBadgeInfo;

        public BadgeGridViewHolder(@NonNull View itemView) {
            super(itemView);
            badgeImage = itemView.findViewById(R.id.badgeImageGrid);
            textBadgeName = itemView.findViewById(R.id.textBadgeNameGrid);
            textBadgeInfo = itemView.findViewById(R.id.textBadgeInfoGrid);
        }
    }
}