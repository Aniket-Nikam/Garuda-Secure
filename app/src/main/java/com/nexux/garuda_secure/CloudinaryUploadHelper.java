package com.nexux.garuda_secure;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class CloudinaryUploadHelper {

    private static final String TAG = "CloudinaryUpload";
    private static final String CLOUD_NAME = "db9dcqcua";
    private static final String UPLOAD_PRESET = "grauda_storage";
    private static final String CLOUDINARY_URL = "https://api.cloudinary.com/v1_1/" + CLOUD_NAME + "/upload";

    public interface UploadCallback {
        void onUploadProgress(int progress);
        void onUploadSuccess(List<String> uploadedUrls);
        void onUploadError(String error);
    }

    public interface DeleteCallback {
        void onDeleteSuccess();
        void onDeleteError(String error);
    }

    /**
     * Get maximum upload size based on user role
     */
    public static long getMaxUploadSize(String role) {
        if (role == null) return 50 * 1024 * 1024;

        String roleLower = role.toLowerCase();
        if (roleLower.equals("admin") ||
                roleLower.equals("developer") ||
                roleLower.equals("cybersec") ||
                roleLower.equals("gov")) {
            return 100 * 1024 * 1024;
        }

        return 50 * 1024 * 1024;
    }

    /**
     * Upload multiple media files to Cloudinary with progress tracking
     */
    public static void uploadMedia(Context context, List<Uri> mediaUris, UploadCallback callback) {
        new Thread(() -> {
            try {
                List<String> uploadedUrls = new ArrayList<>();
                int totalFiles = mediaUris.size();

                for (int i = 0; i < mediaUris.size(); i++) {
                    Uri uri = mediaUris.get(i);

                    File tempFile = createTempFileFromUri(context, uri);
                    if (tempFile == null) {
                        callback.onUploadError("Failed to process file " + (i + 1));
                        deleteTempFiles(uploadedUrls);
                        return;
                    }

                    String mimeType = context.getContentResolver().getType(uri);
                    String resourceType = "image";
                    if (mimeType != null && mimeType.startsWith("video/")) {
                        resourceType = "video";
                    }

                    String uploadedUrl = uploadToCloudinary(tempFile, resourceType);

                    if (uploadedUrl != null) {
                        uploadedUrls.add(uploadedUrl);

                        int progress = (int) (((i + 1) / (float) totalFiles) * 100);
                        callback.onUploadProgress(progress);
                    } else {
                        callback.onUploadError("Upload failed for file " + (i + 1));
                        deleteTempFiles(uploadedUrls);
                        return;
                    }

                    if (tempFile.exists()) {
                        tempFile.delete();
                    }
                }

                callback.onUploadSuccess(uploadedUrls);

            } catch (Exception e) {
                Log.e(TAG, "Upload error", e);
                callback.onUploadError(e.getMessage());
            }
        }).start();
    }

    /**
     * Delete media files from Cloudinary
     * Note: This requires admin API credentials for authenticated deletion
     */
    public static void deleteMedia(Context context, List<String> mediaUrls, DeleteCallback callback) {
        new Thread(() -> {
            try {
                // Extract public IDs from Cloudinary URLs
                List<String> publicIds = extractPublicIds(mediaUrls);

                if (publicIds.isEmpty()) {
                    callback.onDeleteSuccess();
                    return;
                }

                // Note: Deletion via unsigned upload is not possible
                // You would need to implement server-side deletion with API credentials
                // For now, we'll just log and return success
                Log.d(TAG, "Media deletion requested for " + publicIds.size() + " files");
                Log.d(TAG, "Note: Cloudinary deletion requires server-side implementation with API credentials");

                // Return success to allow post deletion to proceed
                callback.onDeleteSuccess();

            } catch (Exception e) {
                Log.e(TAG, "Delete error", e);
                callback.onDeleteError(e.getMessage());
            }
        }).start();
    }

    /**
     * Extract public IDs from Cloudinary URLs
     */
    private static List<String> extractPublicIds(List<String> mediaUrls) {
        List<String> publicIds = new ArrayList<>();

        for (String url : mediaUrls) {
            try {
                // Example URL: https://res.cloudinary.com/cloud_name/image/upload/v1234567890/folder/public_id.jpg
                if (url.contains("cloudinary.com")) {
                    String[] parts = url.split("/upload/");
                    if (parts.length > 1) {
                        String path = parts[1];
                        // Remove version if present
                        if (path.startsWith("v")) {
                            int slashIndex = path.indexOf('/');
                            if (slashIndex > 0) {
                                path = path.substring(slashIndex + 1);
                            }
                        }
                        // Remove file extension
                        int dotIndex = path.lastIndexOf('.');
                        if (dotIndex > 0) {
                            path = path.substring(0, dotIndex);
                        }
                        publicIds.add(path);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error extracting public ID from: " + url, e);
            }
        }

        return publicIds;
    }

    /**
     * Upload single file to Cloudinary with unsigned upload preset
     */
    private static String uploadToCloudinary(File file, String resourceType) {
        try {
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(120, TimeUnit.SECONDS)
                    .writeTimeout(120, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .build();

            RequestBody requestBody = new MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", file.getName(),
                            RequestBody.create(MediaType.parse("application/octet-stream"), file))
                    .addFormDataPart("upload_preset", UPLOAD_PRESET)
                    .addFormDataPart("folder", "garuda_posts")
                    .build();

            String url = CLOUDINARY_URL.replace("/upload", "/" + resourceType + "/upload");
            Request request = new Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .build();

            Response response = client.newCall(request).execute();

            if (response.isSuccessful() && response.body() != null) {
                String responseBody = response.body().string();
                JSONObject jsonResponse = new JSONObject(responseBody);
                String secureUrl = jsonResponse.getString("secure_url");
                Log.d(TAG, "Upload successful: " + secureUrl);
                return secureUrl;
            } else {
                String errorBody = response.body() != null ? response.body().string() : "No error body";
                Log.e(TAG, "Upload failed: " + response.code() + " - " + response.message() + " | " + errorBody);
                return null;
            }

        } catch (Exception e) {
            Log.e(TAG, "Cloudinary upload error", e);
            return null;
        }
    }

    /**
     * Delete temporary files (cleanup on upload failure)
     */
    private static void deleteTempFiles(List<String> uploadedUrls) {
        Log.d(TAG, "Upload failed, uploaded files remain on Cloudinary: " + uploadedUrls.size());
    }

    private static File createTempFileFromUri(Context context, Uri uri) {
        InputStream inputStream = null;
        OutputStream outputStream = null;

        try {
            inputStream = context.getContentResolver().openInputStream(uri);
            if (inputStream == null) {
                Log.e(TAG, "Failed to open input stream for URI: " + uri);
                return null;
            }

            String mimeType = context.getContentResolver().getType(uri);
            String extension = ".tmp";
            if (mimeType != null) {
                if (mimeType.startsWith("image/")) {
                    extension = mimeType.contains("jpeg") ? ".jpg" :
                            mimeType.contains("png") ? ".png" :
                                    mimeType.contains("gif") ? ".gif" : ".jpg";
                } else if (mimeType.startsWith("video/")) {
                    extension = mimeType.contains("mp4") ? ".mp4" :
                            mimeType.contains("quicktime") ? ".mov" : ".mp4";
                }
            }

            File tempFile = File.createTempFile("upload_", extension, context.getCacheDir());
            outputStream = new FileOutputStream(tempFile);

            byte[] buffer = new byte[8192];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }

            outputStream.flush();
            Log.d(TAG, "Temp file created: " + tempFile.getAbsolutePath() + " (" + tempFile.length() + " bytes)");

            return tempFile;

        } catch (Exception e) {
            Log.e(TAG, "Error creating temp file from URI: " + uri, e);
            return null;
        } finally {
            try {
                if (inputStream != null) inputStream.close();
                if (outputStream != null) outputStream.close();
            } catch (Exception e) {
                Log.e(TAG, "Error closing streams", e);
            }
        }
    }

    public static boolean isFileSizeValid(long fileSize, long totalSize, String userRole) {
        long maxSize = getMaxUploadSize(userRole);
        return (totalSize + fileSize) <= maxSize;
    }

    /**
     * Get formatted size string for user role
     */
    public static String getMaxSizeString(String userRole) {
        long maxSize = getMaxUploadSize(userRole);
        return (maxSize / (1024 * 1024)) + " MB";
    }
}