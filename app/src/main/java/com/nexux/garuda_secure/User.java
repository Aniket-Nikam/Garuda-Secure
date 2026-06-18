package com.nexux.garuda_secure;

public class User {
    private String userId;
    private String name;
    private String email;
    private String profileImageUrl;
    private String role;
    private String bio;
    private String joiningDate;

    // Default constructor required for Firebase
    public User() {
    }

    // Constructor for new users (with bio and joining date)
    public User(String userId, String name, String email, String profileImageUrl,
                String role, String bio, String joiningDate) {
        this.userId = userId;
        this.name = name;
        this.email = email;
        this.profileImageUrl = profileImageUrl;
        this.role = role;
        this.bio = bio;
        this.joiningDate = joiningDate;
    }

    // Legacy constructor (for backward compatibility)
    public User(String userId, String name, String email, String profileImageUrl, String role) {
        this.userId = userId;
        this.name = name;
        this.email = email;
        this.profileImageUrl = profileImageUrl;
        this.role = role;
        this.bio = "";
        this.joiningDate = "";
    }

    // Getters
    public String getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public String getRole() {
        return role;
    }

    public String getBio() {
        return bio;
    }

    public String getJoiningDate() {
        return joiningDate;
    }

    // Setters
    public void setUserId(String userId) {
        this.userId = userId;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public void setProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public void setJoiningDate(String joiningDate) {
        this.joiningDate = joiningDate;
    }

    @Override
    public String toString() {
        return "User{" +
                "userId='" + userId + '\'' +
                ", name='" + name + '\'' +
                ", email='" + email + '\'' +
                ", role='" + role + '\'' +
                ", bio='" + bio + '\'' +
                ", joiningDate='" + joiningDate + '\'' +
                '}';
    }
}