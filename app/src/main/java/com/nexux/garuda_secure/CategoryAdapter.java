package com.nexux.garuda_secure;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;

import java.util.List;

public class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.CategoryViewHolder> {

    private List<Category> categories;
    private Context context;
    private OnCategoryClickListener listener;
    private int selectedPosition = 0;

    public interface OnCategoryClickListener {
        void onCategoryClick(String categoryKey, int position);
    }

    public CategoryAdapter(List<Category> categories, Context context, OnCategoryClickListener listener) {
        this.categories = categories;
        this.context = context;
        this.listener = listener;
    }

    @NonNull
    @Override
    public CategoryViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_category_chip, parent, false);
        return new CategoryViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CategoryViewHolder holder, int position) {
        Category category = categories.get(position);

        holder.categoryIcon.setText(category.getIcon());
        holder.categoryName.setText(category.getName());

        // Update selection state
        boolean isSelected = position == selectedPosition;
        if (isSelected) {
            holder.categoryCard.setStrokeWidth(3);
            holder.categoryCard.setStrokeColor(context.getColor(R.color.purple_primary));
            holder.categoryCard.setCardBackgroundColor(context.getColor(R.color.purple_primary));
            holder.categoryName.setTextColor(context.getColor(R.color.grey));
        } else {
            holder.categoryCard.setStrokeWidth((int) (1.5 * context.getResources().getDisplayMetrics().density));
            holder.categoryCard.setStrokeColor(context.getColor(R.color.grey));
            holder.categoryCard.setCardBackgroundColor(
                    context.getResources().getColor(android.R.color.transparent, context.getTheme()));
            holder.categoryName.setTextColor(context.getColor(R.color.grey));
        }

        holder.categoryCard.setOnClickListener(v -> {
            int previousPosition = selectedPosition;
            selectedPosition = holder.getAdapterPosition();

            notifyItemChanged(previousPosition);
            notifyItemChanged(selectedPosition);

            if (listener != null) {
                listener.onCategoryClick(category.getKey(), selectedPosition);
            }
        });
    }

    @Override
    public int getItemCount() {
        return categories.size();
    }

    public void setSelectedPosition(int position) {
        int previousPosition = selectedPosition;
        selectedPosition = position;
        notifyItemChanged(previousPosition);
        notifyItemChanged(selectedPosition);
    }

    static class CategoryViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView categoryCard;
        TextView categoryIcon;
        TextView categoryName;

        public CategoryViewHolder(@NonNull View itemView) {
            super(itemView);
            categoryCard = itemView.findViewById(R.id.categoryCard);
            categoryIcon = itemView.findViewById(R.id.categoryIcon);
            categoryName = itemView.findViewById(R.id.categoryName);
        }
    }
}

// Category model class
class Category {
    private String key;
    private String name;
    private String icon;

    public Category(String key, String name, String icon) {
        this.key = key;
        this.name = name;
        this.icon = icon;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }

    public String getIcon() {
        return icon;
    }
}