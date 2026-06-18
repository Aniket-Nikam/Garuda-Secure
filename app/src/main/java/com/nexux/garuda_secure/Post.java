package com.nexux.garuda_secure;

import java.util.ArrayList;
import java.util.List;

public class Post {
    private String postId;
    private String userId;
    private String userName;
    private String userEmail;
    private String userProfileImage;
    private String title; // Add title field for better display
    private String content;
    private long timestamp;
    private int likeCount;
    private int commentCount;
    private List<String> userBadges; // Badge IDs to display
    private List<String> mediaUrls; // URLs of uploaded images/videos
    private String category; // "awareness", "scam", "question", "other"
    private long totalMediaSize; // Total size of all media in bytes

    // Required empty constructor for Firebase
    public Post() {
        this.userBadges = new ArrayList<>();
        this.mediaUrls = new ArrayList<>();
        this.category = "other";
        this.totalMediaSize = 0;
    }

    public Post(String userId, String userName, String userEmail, String userProfileImage,
                String content, long timestamp, List<String> mediaUrls, String category, long totalMediaSize) {
        this.userId = userId;
        this.userName = userName;
        this.userEmail = userEmail;
        this.userProfileImage = userProfileImage;
        this.content = content;
        this.timestamp = timestamp;
        this.likeCount = 0;
        this.commentCount = 0;
        this.userBadges = new ArrayList<>();
        this.mediaUrls = mediaUrls != null ? mediaUrls : new ArrayList<>();
        this.category = category != null ? category : "other";
        this.totalMediaSize = totalMediaSize;

        // Auto-generate title from content if not provided
        this.title = generateTitleFromContent(content);
    }

    // Helper method to generate title from content
    private String generateTitleFromContent(String content) {
        if (content == null || content.isEmpty()) {
            return "Untitled Post";
        }

        // Take first 50 characters or first line as title
        String[] lines = content.split("\n");
        String firstLine = lines[0].trim();

        if (firstLine.length() > 50) {
            return firstLine.substring(0, 50) + "...";
        }
        return firstLine;
    }

    // Getters and Setters
    public String getPostId() {
        return postId;
    }

    public void setPostId(String postId) {
        this.postId = postId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public void setUserEmail(String userEmail) {
        this.userEmail = userEmail;
    }

    public String getUserProfileImage() {
        return userProfileImage;
    }

    public void setUserProfileImage(String userProfileImage) {
        this.userProfileImage = userProfileImage;
    }

    public String getTitle() {
        // If title is not set, generate it from content
        if (title == null || title.isEmpty()) {
            return generateTitleFromContent(content);
        }
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
        // Update title if it's auto-generated
        if (this.title == null || this.title.isEmpty()) {
            this.title = generateTitleFromContent(content);
        }
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public int getLikeCount() {
        return likeCount;
    }

    public void setLikeCount(int likeCount) {
        this.likeCount = likeCount;
    }

    public int getCommentCount() {
        return commentCount;
    }

    public void setCommentCount(int commentCount) {
        this.commentCount = commentCount;
    }

    public List<String> getUserBadges() {
        return userBadges != null ? userBadges : new ArrayList<>();
    }

    public void setUserBadges(List<String> userBadges) {
        this.userBadges = userBadges;
    }

    public List<String> getMediaUrls() {
        return mediaUrls != null ? mediaUrls : new ArrayList<>();
    }

    public void setMediaUrls(List<String> mediaUrls) {
        this.mediaUrls = mediaUrls;
    }

    public String getCategory() {
        return category != null ? category : "other";
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public long getTotalMediaSize() {
        return totalMediaSize;
    }

    public void setTotalMediaSize(long totalMediaSize) {
        this.totalMediaSize = totalMediaSize;
    }
}