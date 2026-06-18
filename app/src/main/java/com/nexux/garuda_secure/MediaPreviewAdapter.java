package com.nexux.garuda_secure;

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class MediaPreviewAdapter extends RecyclerView.Adapter<MediaPreviewAdapter.MediaViewHolder> {

    private List<MediaItem> mediaItems;
    private Context context;
    private OnItemRemovedListener removeListener;
    private ItemTouchHelper itemTouchHelper;

    public interface OnItemRemovedListener {
        void onItemRemoved(int position);
    }

    public MediaPreviewAdapter(List<MediaItem> mediaItems, Context context, OnItemRemovedListener removeListener) {
        this.mediaItems = mediaItems;
        this.context = context;
        this.removeListener = removeListener;
    }

    public void setItemTouchHelper(ItemTouchHelper itemTouchHelper) {
        this.itemTouchHelper = itemTouchHelper;
    }

    @NonNull
    @Override
    public MediaViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_media_preview, parent, false);
        return new MediaViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MediaViewHolder holder, int position) {
        MediaItem item = mediaItems.get(position);

        // Load media preview
        if (item.isVideo()) {
            // Show video thumbnail with play icon
            holder.videoPlayIcon.setVisibility(View.VISIBLE);
            Glide.with(context)
                    .load(item.getUri())
                    .centerCrop()
                    .placeholder(R.drawable.ic_video)
                    .error(R.drawable.ic_image)
                    .into(holder.mediaPreview);
        } else {
            // Show image
            holder.videoPlayIcon.setVisibility(View.GONE);
            Glide.with(context)
                    .load(item.getUri())
                    .centerCrop()
                    .placeholder(R.drawable.ic_image)
                    .error(R.drawable.ic_image)
                    .into(holder.mediaPreview);
        }

        // Show file size
        holder.textFileSize.setText(formatFileSize(item.getSize()));

        // Remove button click listener
        holder.btnRemove.setOnClickListener(v -> {
            int currentPosition = holder.getAdapterPosition();
            if (currentPosition != RecyclerView.NO_POSITION && removeListener != null) {
                removeListener.onItemRemoved(currentPosition);
            }
        });

        // Enable drag and drop on long press of the entire card
        holder.cardView.setOnLongClickListener(v -> {
            if (itemTouchHelper != null) {
                itemTouchHelper.startDrag(holder);
            }
            return true;
        });

        // Also enable drag on touch for better UX
        holder.cardView.setOnTouchListener(new View.OnTouchListener() {
            private boolean isDragging = false;
            private float startX = 0;
            private float startY = 0;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = event.getX();
                        startY = event.getY();
                        isDragging = false;
                        break;

                    case MotionEvent.ACTION_MOVE:
                        float deltaX = Math.abs(event.getX() - startX);
                        float deltaY = Math.abs(event.getY() - startY);

                        // If moved more than 10dp, consider it a drag gesture
                        if ((deltaX > 30 || deltaY > 30) && !isDragging) {
                            isDragging = true;
                            if (itemTouchHelper != null) {
                                itemTouchHelper.startDrag(holder);
                            }
                        }
                        break;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        isDragging = false;
                        break;
                }
                return false;
            }
        });
    }

    @Override
    public int getItemCount() {
        return mediaItems.size();
    }

    /**
     * Move item for drag and drop
     */
    public void onItemMove(int fromPosition, int toPosition) {
        if (fromPosition < toPosition) {
            for (int i = fromPosition; i < toPosition; i++) {
                Collections.swap(mediaItems, i, i + 1);
            }
        } else {
            for (int i = fromPosition; i > toPosition; i--) {
                Collections.swap(mediaItems, i, i - 1);
            }
        }
        notifyItemMoved(fromPosition, toPosition);
    }

    /**
     * Format file size to human readable format
     */
    private String formatFileSize(long size) {
        if (size < 1024) {
            return size + " B";
        } else if (size < 1024 * 1024) {
            return String.format(Locale.US, "%.1f KB", size / 1024.0);
        } else {
            return String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0));
        }
    }

    static class MediaViewHolder extends RecyclerView.ViewHolder {
        MaterialCardView cardView;
        ImageView mediaPreview, btnRemove, videoPlayIcon;
        TextView textFileSize;

        public MediaViewHolder(@NonNull View itemView) {
            super(itemView);
            cardView = itemView.findViewById(R.id.cardMediaPreview);
            mediaPreview = itemView.findViewById(R.id.imageMediaPreview);
            btnRemove = itemView.findViewById(R.id.btnRemoveMedia);
            videoPlayIcon = itemView.findViewById(R.id.iconVideoPlay);
            textFileSize = itemView.findViewById(R.id.textFileSize);
        }
    }

    /**
     * Data class for media items
     */
    public static class MediaItem {
        private Uri uri;
        private long size;
        private boolean isVideo;

        public MediaItem(Uri uri, long size, boolean isVideo) {
            this.uri = uri;
            this.size = size;
            this.isVideo = isVideo;
        }

        public Uri getUri() {
            return uri;
        }

        public long getSize() {
            return size;
        }

        public boolean isVideo() {
            return isVideo;
        }
    }

    /**
     * ItemTouchHelper callback for drag and drop
     */
    public static class MediaItemTouchHelperCallback extends ItemTouchHelper.Callback {
        private final MediaPreviewAdapter adapter;

        public MediaItemTouchHelperCallback(MediaPreviewAdapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return true; // Enable long press to drag
        }

        @Override
        public boolean isItemViewSwipeEnabled() {
            return false; // Disable swipe to delete
        }

        @Override
        public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            int dragFlags = ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT;
            return makeMovementFlags(dragFlags, 0);
        }

        @Override
        public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
            adapter.onItemMove(viewHolder.getAdapterPosition(), target.getAdapterPosition());
            return true;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            // Not used since swipe is disabled
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
            if (actionState != ItemTouchHelper.ACTION_STATE_IDLE) {
                if (viewHolder instanceof MediaViewHolder) {
                    MediaViewHolder mediaViewHolder = (MediaViewHolder) viewHolder;
                    // Elevate and scale the card when dragging
                    mediaViewHolder.cardView.setCardElevation(16f);
                    mediaViewHolder.cardView.setScaleX(1.1f);
                    mediaViewHolder.cardView.setScaleY(1.1f);
                    mediaViewHolder.cardView.setAlpha(0.8f);
                }
            }
            super.onSelectedChanged(viewHolder, actionState);
        }

        @Override
        public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            if (viewHolder instanceof MediaViewHolder) {
                MediaViewHolder mediaViewHolder = (MediaViewHolder) viewHolder;
                // Restore original state
                mediaViewHolder.cardView.setCardElevation(3f);
                mediaViewHolder.cardView.setScaleX(1.0f);
                mediaViewHolder.cardView.setScaleY(1.0f);
                mediaViewHolder.cardView.setAlpha(1.0f);
            }
        }
    }
}