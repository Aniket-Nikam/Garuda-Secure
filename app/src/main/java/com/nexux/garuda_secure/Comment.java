package com.nexux.garuda_secure;

import java.util.List;

public class Comment {
    private String commentId;
    private String userId;
    private String userName;
    private String userProfileImage;
    private String commentText;
    private long timestamp;
    private String userRole;
    private List<String> userBadges;

    public Comment() {
    }

    public Comment(String userId, String userName, String userProfileImage,
                   String userRole, String commentText, long timestamp) {
        this.userId = userId;
        this.userName = userName;
        this.userProfileImage = userProfileImage;
        this.userRole = userRole;
        this.commentText = commentText;
        this.timestamp = timestamp;
    }

    public String getCommentId() {
        return commentId;
    }

    public void setCommentId(String commentId) {
        this.commentId = commentId;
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

    public String getUserProfileImage() {
        return userProfileImage;
    }

    public void setUserProfileImage(String userProfileImage) {
        this.userProfileImage = userProfileImage;
    }

    public String getCommentText() {
        return commentText;
    }

    public void setCommentText(String commentText) {
        this.commentText = commentText;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public String getUserRole() {
        return userRole;
    }

    public void setUserRole(String userRole) {
        this.userRole = userRole;
    }

    public List<String> getUserBadges() {
        return userBadges;
    }

    public void setUserBadges(List<String> userBadges) {
        this.userBadges = userBadges;
    }
}