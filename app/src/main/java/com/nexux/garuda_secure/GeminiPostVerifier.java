package com.nexux.garuda_secure;

import android.content.Context;
import android.util.Log;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GeminiPostVerifier {

    private static final String TAG = "GeminiPostVerifier";

    private final Context context;
    private final ExecutorService executor;

    private String apiKey;
    private String endpoint;           // Loaded from Firebase → postverifyEndPoint

    private boolean isConfigLoading = false;

    public interface VerificationCallback {
        void onVerificationComplete(VerificationResult result);
        void onVerificationError(String error);
    }

    public static class VerificationResult {
        private final boolean isApproved;
        private final String reason;
        private final double confidenceScore;
        private final String category;
        private final String recommendation;

        public VerificationResult(boolean isApproved, String reason, double confidenceScore,
                                  String category, String recommendation) {
            this.isApproved = isApproved;
            this.reason = reason;
            this.confidenceScore = confidenceScore;
            this.category = category;
            this.recommendation = recommendation;
        }

        public boolean isApproved() { return isApproved; }
        public String getReason() { return reason; }
        public double getConfidenceScore() { return confidenceScore; }
        public String getCategory() { return category; }
        public String getRecommendation() { return recommendation; }
    }

    public GeminiPostVerifier(Context context) {
        this.context = context;
        this.executor = Executors.newSingleThreadExecutor();
        loadConfigFromFirebase();
    }

    private void loadConfigFromFirebase() {
        if (isConfigLoading) return;
        isConfigLoading = true;

        com.google.firebase.database.FirebaseDatabase.getInstance()
                .getReference("api")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(DataSnapshot snapshot) {
                        isConfigLoading = false;

                        if (!snapshot.exists()) {
                            Log.e(TAG, "Firebase path 'api' does not exist");
                            return;
                        }

                        // Load API Key
                        DataSnapshot keySnapshot = snapshot.child("postverifyAPI");
                        if (keySnapshot.exists() && keySnapshot.getValue() != null) {
                            apiKey = keySnapshot.getValue(String.class).trim();
                            if (!apiKey.isEmpty()) {
                                Log.d(TAG, "Gemini API Key loaded successfully");
                            } else {
                                apiKey = null;
                                Log.w(TAG, "postverifyAPI value is empty");
                            }
                        } else {
                            Log.e(TAG, "postverifyAPI not found in Firebase");
                        }

                        // Load Endpoint
                        DataSnapshot endpointSnapshot = snapshot.child("postverifyEndPoint");
                        if (endpointSnapshot.exists() && endpointSnapshot.getValue() != null) {
                            endpoint = endpointSnapshot.getValue(String.class).trim();
                            if (!endpoint.isEmpty()) {
                                Log.d(TAG, "Gemini Endpoint loaded: " + endpoint);
                            } else {
                                endpoint = null;
                                Log.w(TAG, "postverifyEndPoint value is empty");
                            }
                        } else {
                            Log.e(TAG, "postverifyEndPoint not found in Firebase");
                        }
                    }

                    @Override
                    public void onCancelled(DatabaseError error) {
                        isConfigLoading = false;
                        Log.e(TAG, "Failed to load Gemini config from Firebase", error.toException());
                    }
                });
    }

    public void verifyPost(String content, String category, VerificationCallback callback) {
        if (isConfigLoading) {
            callback.onVerificationError("Configuration is still loading. Please try again soon.");
            return;
        }

        if (apiKey == null || apiKey.isEmpty()) {
            callback.onVerificationError("Gemini API key is missing or invalid");
            return;
        }

        if (endpoint == null || endpoint.isEmpty()) {
            callback.onVerificationError("Gemini API endpoint is missing");
            return;
        }

        executor.execute(() -> {
            try {
                String prompt = buildVerificationPrompt(content, category);
                String rawResponse = callGeminiAPI(prompt);
                VerificationResult result = parseGeminiResponse(rawResponse);

                // Deliver result on main thread if possible
                if (context instanceof android.app.Activity) {
                    ((android.app.Activity) context).runOnUiThread(() ->
                            callback.onVerificationComplete(result));
                } else {
                    callback.onVerificationComplete(result);
                }

            } catch (Exception e) {
                Log.e(TAG, "Post verification failed", e);
                String errorMsg = "Verification failed: " + e.getMessage();
                if (context instanceof android.app.Activity) {
                    ((android.app.Activity) context).runOnUiThread(() ->
                            callback.onVerificationError(errorMsg));
                } else {
                    callback.onVerificationError(errorMsg);
                }
            }
        });
    }

    private String buildVerificationPrompt(String content, String category) {
        return "You are a strict content moderation AI for a cybersecurity community focused exclusively on cyber attacks and cyber awareness.\n\n" +
                "Post Content:\n" + content + "\n\n" +
                "Selected Category: " + category + "\n\n" +
                "Evaluate strictly using these criteria:\n" +
                "1. Content MUST be directly related to cyber attacks (e.g., malware, phishing, ransomware, DDoS, exploits, breaches) OR cyber awareness (e.g., security tips, threat warnings, vulnerability disclosures, safe practices)\n" +
                "2. General scam talk, fraud, privacy tips, or digital safety posts NOT tied to a specific cyber attack or awareness topic must be REJECTED\n" +
                "3. Matches the selected category well\n" +
                "4. No spam, ads, promotion, affiliate links, or malicious intent\n" +
                "5. Provides real value: incident reports, attack analysis, awareness warnings, technical discussions, or firsthand cyber attack experiences\n" +
                "6. No hate speech, harassment, personal attacks, NSFW, politics, religion\n" +
                "7. No off-topic posts — general tech help, opinions, or unrelated security topics must be REJECTED\n\n" +
                "Approved content examples: phishing attack breakdowns, malware analysis, breach reports, CVE discussions, ransomware warnings, social engineering tactics awareness\n" +
                "Rejected content examples: general fraud stories, unrelated privacy rants, product reviews, political commentary, generic life advice\n\n" +
                "Auto-detect the most suitable category for the post from ONLY these 4 options:\n" +
                "- Awareness: Educational content, security tips, how attacks work, general cyber knowledge\n" +
                "- Scam Alert: Active scam reports, phishing attempts, fraud warnings, real incident reports\n" +
                "- Question: Asking for help, advice, or information about a cyber topic\n" +
                "- Other: Cyber-related but does not fit the above three\n\n" +
                "Instructions for recommendation field:\n" +
                "- If the post is APPROVED and selected category matches detected category: say 'Your post is correctly categorized under [detected_category].'\n" +
                "- If the post is APPROVED but selected category does not match: say 'Your post is approved but would be better placed under the [detected_category] category instead.'\n" +
                "- If the post is REJECTED but content is cyber-relevant and fixable: say 'This post could be submitted under the [detected_category] category if reframed to focus on [specific suggestion].'\n" +
                "- If the post is REJECTED and completely off-topic with zero cyber relevance: say 'This post does not belong to any category in this community. Please submit cyber attack or awareness related content only.' and set detected_category to 'Not Applicable'\n\n" +
                "Respond **ONLY** with valid JSON (no extra text, no markdown):\n" +
                "{\n" +
                "  \"approved\": true/false,\n" +
                "  \"reason\": \"Short clear explanation\",\n" +
                "  \"confidence\": 0.0 to 1.0,\n" +
                "  \"detected_category\": \"One of: Awareness, Scam Alert, Question, Other, Not Applicable\",\n" +
                "  \"recommendation\": \"Category suggestion and improvement advice\"\n" +
                "}";
    }

    private String callGeminiAPI(String prompt) throws Exception {
        String fullUrl = endpoint + "?key=" + apiKey;
        URL url = new URL(fullUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();

        try {
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            conn.setConnectTimeout(25000);
            conn.setReadTimeout(60000);

            // Build request body
            JSONObject request = new JSONObject();
            JSONArray contents = new JSONArray();
            JSONObject message = new JSONObject();
            JSONArray parts = new JSONArray();
            JSONObject textPart = new JSONObject();

            textPart.put("text", prompt);
            parts.put(textPart);
            message.put("parts", parts);
            contents.put(message);
            request.put("contents", contents);

            // Send request
            try (OutputStream os = conn.getOutputStream()) {
                byte[] input = request.toString().getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }

            int responseCode = conn.getResponseCode();

            if (responseCode != HttpURLConnection.HTTP_OK) {
                String errorBody = readErrorStream(conn);
                throw new Exception("Gemini API failed - " + responseCode + " → " + errorBody);
            }

            return readResponseStream(conn);

        } finally {
            conn.disconnect();
        }
    }

    private String readResponseStream(HttpURLConnection conn) throws Exception {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder response = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            response.append(line);
        }
        reader.close();
        return response.toString();
    }

    private String readErrorStream(HttpURLConnection conn) throws Exception {
        if (conn.getErrorStream() == null) return "";
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getErrorStream(), StandardCharsets.UTF_8));
        StringBuilder error = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            error.append(line);
        }
        reader.close();
        return error.toString();
    }

    private VerificationResult parseGeminiResponse(String rawJson) throws Exception {
        JSONObject root = new JSONObject(rawJson);
        JSONArray candidates = root.getJSONArray("candidates");
        if (candidates.length() == 0) {
            throw new Exception("No candidates returned from Gemini");
        }

        JSONObject candidate = candidates.getJSONObject(0);
        JSONObject content = candidate.getJSONObject("content");
        JSONArray parts = content.getJSONArray("parts");
        String generatedText = parts.getJSONObject(0).getString("text");

        // Clean possible markdown/code fences
        generatedText = generatedText.trim();
        if (generatedText.startsWith("```json")) generatedText = generatedText.substring(7);
        if (generatedText.startsWith("```")) generatedText = generatedText.substring(3);
        if (generatedText.endsWith("```")) generatedText = generatedText.substring(0, generatedText.length() - 3);
        generatedText = generatedText.trim();

        JSONObject resultJson = new JSONObject(generatedText);

        boolean approved = resultJson.optBoolean("approved", false);
        String reason = resultJson.optString("reason", "No explanation provided");
        double confidence = resultJson.optDouble("confidence", 0.5);
        String detectedCategory = resultJson.optString("detected_category", "unknown");
        String recommendation = resultJson.optString("recommendation", "");

        return new VerificationResult(approved, reason, confidence, detectedCategory, recommendation);
    }

    public void shutdown() {
        if (executor != null && !executor.isShutdown()) {
            executor.shutdown();
        }
    }

    public void reloadConfig() {
        loadConfigFromFirebase();
    }
}