package com.nexux.garuda_secure;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;

public class BadgeAdapter extends RecyclerView.Adapter<BadgeAdapter.BadgeViewHolder> {

    private static final String TAG = "BadgeAdapter";
    private List<Badge> badges;
    private Context context;
    private boolean isSelectionMode; // true for dialog, false for profile display
    private String mandatoryBadgeId; // Badge that cannot be deselected
    private static final int MAX_OPTIONAL_SELECTION = 1; // Only 1 optional badge allowed
    private OnBadgeClickListener onBadgeClickListener;

    // Interface for badge click listener
    public interface OnBadgeClickListener {
        void onBadgeClick(Badge badge);
    }

    public BadgeAdapter(List<Badge> badges, Context context, boolean isSelectionMode, String mandatoryBadgeId) {
        this.badges = badges != null ? badges : new ArrayList<>();
        this.context = context;
        this.isSelectionMode = isSelectionMode;
        this.mandatoryBadgeId = mandatoryBadgeId;

        Log.d(TAG, "Created adapter - Selection mode: " + isSelectionMode + ", Mandatory: " + mandatoryBadgeId);
        Log.d(TAG, "Total badges: " + badges.size());
    }

    // Constructor with click listener for display mode
    public BadgeAdapter(List<Badge> badges, Context context, boolean isSelectionMode, String mandatoryBadgeId, OnBadgeClickListener listener) {
        this(badges, context, isSelectionMode, mandatoryBadgeId);
        this.onBadgeClickListener = listener;
    }

    @NonNull
    @Override
    public BadgeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layoutId = isSelectionMode ? R.layout.item_badge : R.layout.item_badge_grid;
        View view = LayoutInflater.from(context).inflate(layoutId, parent, false);
        return new BadgeViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull BadgeViewHolder holder, int position) {
        Badge badge = badges.get(position);

        Log.d(TAG, "Binding badge: " + badge.getId() + ", Owned: " + badge.isOwned() + ", Selected: " + badge.isSelected());

        // Load badge image
        if (holder.badgeImage != null) {
            Glide.with(context)
                    .load(badge.getImageUrl())
                    .placeholder(R.drawable.ic_profile)
                    .error(R.drawable.ic_profile)
                    .into(holder.badgeImage);
        }

        // Set badge name and info
        if (holder.badgeName != null) {
            holder.badgeName.setText(badge.getName());
        }
        if (holder.badgeInfo != null) {
            holder.badgeInfo.setText(badge.getInfo());
        }

        if (isSelectionMode) {
            // Selection mode (dialog)
            if (holder.checkIcon != null) {
                holder.checkIcon.setVisibility(View.VISIBLE);
                holder.checkIcon.setChecked(badge.isSelected());
            }

            // Check if this is the mandatory badge (shouldn't be in this list, but safety check)
            boolean isMandatory = mandatoryBadgeId != null && badge.getId().equals(mandatoryBadgeId);

            // Show locked indicator if not owned
            if (!badge.isOwned()) {
                if (holder.cardView != null) {
                    holder.cardView.setAlpha(0.6f);
                }
                if (holder.badgeInfo != null) {
                    holder.badgeInfo.setText(badge.getInfo() + " • Locked");
                }
            } else {
                if (holder.cardView != null) {
                    holder.cardView.setAlpha(1.0f);
                }
            }

            // Click listener for the entire card
            if (holder.cardView != null && !isMandatory) {
                holder.cardView.setOnClickListener(v -> {
                    if (!badge.isOwned()) {
                        // Don't allow selection of unowned badges
                        Log.d(TAG, "Cannot select unowned badge: " + badge.getId());
                        return;
                    }

                    boolean isCurrentlySelected = badge.isSelected();

                    if (!isCurrentlySelected) {
                        // Check if we can select more (only 1 optional badge allowed)
                        int currentSelectionCount = getSelectedCount();
                        if (currentSelectionCount >= MAX_OPTIONAL_SELECTION) {
                            // Already at max, deselect all others first
                            for (Badge b : badges) {
                                if (b.isSelected() && b.isOwned()) {
                                    b.setSelected(false);
                                }
                            }
                            notifyDataSetChanged();
                        }
                    }

                    // Toggle selection
                    badge.setSelected(!isCurrentlySelected);
                    Log.d(TAG, "Toggled badge: " + badge.getId() + " to " + badge.isSelected());

                    if (holder.checkIcon != null) {
                        holder.checkIcon.setChecked(badge.isSelected());
                    }

                    // Update card appearance
                    updateCardAppearance(holder, badge);
                });

                // Also allow checkbox to be clicked directly
                if (holder.checkIcon != null) {
                    holder.checkIcon.setOnClickListener(v -> {
                        if (!badge.isOwned()) {
                            holder.checkIcon.setChecked(false);
                            return;
                        }

                        boolean isChecked = holder.checkIcon.isChecked();

                        if (isChecked) {
                            // Check if we can select more
                            int currentSelectionCount = getSelectedCount();
                            if (currentSelectionCount >= MAX_OPTIONAL_SELECTION) {
                                // Deselect all others
                                for (Badge b : badges) {
                                    if (b.isSelected() && b.isOwned()) {
                                        b.setSelected(false);
                                    }
                                }
                                notifyDataSetChanged();
                            }
                        }

                        badge.setSelected(isChecked);
                        Log.d(TAG, "Checkbox clicked for badge: " + badge.getId() + " -> " + isChecked);
                        updateCardAppearance(holder, badge);
                    });
                }

                updateCardAppearance(holder, badge);
            }
        } else {
            // Display mode (profile)
            if (holder.checkIcon != null) {
                holder.checkIcon.setVisibility(View.GONE);
            }

            // Add click listener to show badge details
            if (holder.cardView != null) {
                holder.cardView.setClickable(true);
                holder.cardView.setFocusable(true);
                holder.cardView.setOnClickListener(v -> {
                    if (onBadgeClickListener != null) {
                        onBadgeClickListener.onBadgeClick(badge);
                    }
                });
            }

            // Add visual indicator for mandatory badge in display mode
            boolean isMandatory = mandatoryBadgeId != null && badge.getId().equals(mandatoryBadgeId);
            if (isMandatory && holder.badgeInfo != null) {
                holder.badgeInfo.setText(badge.getInfo() + " • Required");
                if (context != null) {
                    holder.badgeInfo.setTextColor(context.getResources().getColor(R.color.purple_primary, null));
                }
            }
        }
    }

    private void updateCardAppearance(BadgeViewHolder holder, Badge badge) {
        if (holder.cardView == null || context == null) return;

        if (badge.isSelected()) {
            holder.cardView.setStrokeWidth(dpToPx(3));
            holder.cardView.setStrokeColor(context.getResources().getColor(R.color.purple_primary, null));
            holder.cardView.setCardBackgroundColor(context.getResources().getColor(R.color.app_surface, null));
            holder.cardView.setCardElevation(dpToPx(6));
        } else {
            holder.cardView.setStrokeWidth(dpToPx(1));
            holder.cardView.setStrokeColor(context.getResources().getColor(R.color.purple_primary, null));
            holder.cardView.setCardBackgroundColor(context.getResources().getColor(R.color.app_surface, null));
            holder.cardView.setCardElevation(dpToPx(2));
        }
    }

    private int getSelectedCount() {
        int count = 0;
        for (Badge badge : badges) {
            if (badge.isSelected() && badge.isOwned()) {
                count++;
            }
        }
        Log.d(TAG, "Current selected count: " + count);
        return count;
    }

    public List<Badge> getSelectedBadges() {
        List<Badge> selected = new ArrayList<>();
        for (Badge badge : badges) {
            if (badge.isSelected() && badge.isOwned()) {
                selected.add(badge);
            }
        }
        Log.d(TAG, "Getting selected badges: " + selected.size());
        return selected;
    }

    public void updateBadges(List<Badge> newBadges) {
        this.badges = newBadges != null ? newBadges : new ArrayList<>();
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return badges.size();
    }

    private int dpToPx(int dp) {
        if (context == null) return dp;
        float density = context.getResources().getDisplayMetrics().density;
        return (int) (dp * density);
    }

    static class BadgeViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardView;
        ImageView badgeImage;
        TextView badgeName;
        TextView badgeInfo;
        CheckBox checkIcon;

        public BadgeViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = itemView.findViewById(R.id.cardView);

            // Try both badge image IDs for different layouts
            badgeImage = itemView.findViewById(R.id.badgeImage);
            if (badgeImage == null) {
                badgeImage = itemView.findViewById(R.id.badgeImageGrid);
            }

            // Try both IDs for different layouts
            badgeName = itemView.findViewById(R.id.textBadgeName);
            if (badgeName == null) {
                badgeName = itemView.findViewById(R.id.textBadgeNameGrid);
            }

            badgeInfo = itemView.findViewById(R.id.textBadgeInfo);
            if (badgeInfo == null) {
                badgeInfo = itemView.findViewById(R.id.textBadgeInfoGrid);
            }

            // Only try to find checkIcon if it exists and is a CheckBox
            View checkView = itemView.findViewById(R.id.checkIcon);
            if (checkView instanceof CheckBox) {
                checkIcon = (CheckBox) checkView;
            }
        }
    }
}