package com.nexux.garuda_secure;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.google.android.material.imageview.ShapeableImageView;

import java.util.ArrayList;
import java.util.List;

public class MediaViewerActivity extends AppCompatActivity {

    private ViewPager2 viewPager;
    private ImageView btnClose;
    private TextView textMediaCounter;
    private List<String> mediaUrls;
    private int initialPosition;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_media_viewer);

        // Get data from intent
        mediaUrls = getIntent().getStringArrayListExtra("MEDIA_URLS");
        initialPosition = getIntent().getIntExtra("POSITION", 0);

        if (mediaUrls == null || mediaUrls.isEmpty()) {
            finish();
            return;
        }

        initializeViews();
        setupViewPager();
    }

    private void initializeViews() {
        viewPager = findViewById(R.id.viewPager);
        btnClose = findViewById(R.id.btnClose);
        textMediaCounter = findViewById(R.id.textMediaCounter);

        btnClose.setOnClickListener(v -> finish());

        // Update counter
        updateCounter(initialPosition);
    }

    private void setupViewPager() {
        MediaViewerAdapter adapter = new MediaViewerAdapter(mediaUrls);
        viewPager.setAdapter(adapter);
        viewPager.setCurrentItem(initialPosition, false);

        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                updateCounter(position);
            }
        });
    }

    private void updateCounter(int position) {
        if (mediaUrls.size() > 1) {
            textMediaCounter.setVisibility(View.VISIBLE);
            textMediaCounter.setText((position + 1) + " / " + mediaUrls.size());
        } else {
            textMediaCounter.setVisibility(View.GONE);
        }
    }

    // ViewPager Adapter
    private class MediaViewerAdapter extends androidx.recyclerview.widget.RecyclerView.Adapter<MediaViewerAdapter.MediaViewHolder> {

        private List<String> urls;

        public MediaViewerAdapter(List<String> urls) {
            this.urls = urls;
        }

        @NonNull
        @Override
        public MediaViewHolder onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            View view = getLayoutInflater().inflate(R.layout.item_media_viewer, parent, false);
            return new MediaViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull MediaViewHolder holder, int position) {
            String mediaUrl = urls.get(position);
            holder.bind(mediaUrl);
        }

        @Override
        public int getItemCount() {
            return urls.size();
        }

        class MediaViewHolder extends androidx.recyclerview.widget.RecyclerView.ViewHolder {
            ShapeableImageView imageView;
            VideoView videoView;
            ProgressBar progressBar;
            ImageView playIcon;

            public MediaViewHolder(@NonNull View itemView) {
                super(itemView);
                imageView = itemView.findViewById(R.id.imageView);
                videoView = itemView.findViewById(R.id.videoView);
                progressBar = itemView.findViewById(R.id.progressBar);
                playIcon = itemView.findViewById(R.id.playIcon);
            }

            public void bind(String mediaUrl) {
                // Check if it's a video
                boolean isVideo = mediaUrl.contains("/video/") ||
                        mediaUrl.contains(".mp4") ||
                        mediaUrl.contains(".mov");

                if (isVideo) {
                    // Show video view
                    imageView.setVisibility(View.GONE);
                    videoView.setVisibility(View.VISIBLE);
                    playIcon.setVisibility(View.VISIBLE);
                    progressBar.setVisibility(View.VISIBLE);

                    // Setup video
                    Uri videoUri = Uri.parse(mediaUrl);
                    videoView.setVideoURI(videoUri);

                    // Add media controller
                    MediaController mediaController = new MediaController(MediaViewerActivity.this);
                    mediaController.setAnchorView(videoView);
                    videoView.setMediaController(mediaController);

                    // Play icon click
                    playIcon.setOnClickListener(v -> {
                        videoView.start();
                        playIcon.setVisibility(View.GONE);
                    });

                    // Video prepared listener
                    videoView.setOnPreparedListener(mp -> {
                        progressBar.setVisibility(View.GONE);
                    });

                    // Video error listener
                    videoView.setOnErrorListener((mp, what, extra) -> {
                        progressBar.setVisibility(View.GONE);
                        playIcon.setVisibility(View.GONE);
                        return false;
                    });

                    // Video completion listener
                    videoView.setOnCompletionListener(mp -> {
                        playIcon.setVisibility(View.VISIBLE);
                    });

                } else {
                    // Show image view
                    videoView.setVisibility(View.GONE);
                    playIcon.setVisibility(View.GONE);
                    imageView.setVisibility(View.VISIBLE);
                    progressBar.setVisibility(View.VISIBLE);

                    // Load image with Glide
                    Glide.with(MediaViewerActivity.this)
                            .load(mediaUrl)
                            .placeholder(R.drawable.ic_image)
                            .error(R.drawable.ic_image)
                            .listener(new com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable>() {
                                @Override
                                public boolean onLoadFailed(@androidx.annotation.Nullable com.bumptech.glide.load.engine.GlideException e,
                                                            Object model,
                                                            com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                                                            boolean isFirstResource) {
                                    progressBar.setVisibility(View.GONE);
                                    return false;
                                }

                                @Override
                                public boolean onResourceReady(android.graphics.drawable.Drawable resource,
                                                               Object model,
                                                               com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable> target,
                                                               com.bumptech.glide.load.DataSource dataSource,
                                                               boolean isFirstResource) {
                                    progressBar.setVisibility(View.GONE);
                                    return false;
                                }
                            })
                            .into(imageView);

                    // Enable zoom on click (optional)
                    imageView.setOnClickListener(v -> {
                        // You can add zoom functionality here if needed
                    });
                }
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Pause any playing videos when activity is paused
        if (viewPager != null) {
            pauseCurrentVideo();
        }
    }

    private void pauseCurrentVideo() {
        // Find the current video view and pause it
        View currentView = viewPager.findViewWithTag("viewpager_" + viewPager.getCurrentItem());
        if (currentView != null) {
            VideoView videoView = currentView.findViewById(R.id.videoView);
            if (videoView != null && videoView.isPlaying()) {
                videoView.pause();
            }
        }
    }
}