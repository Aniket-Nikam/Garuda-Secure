package com.nexux.garuda_secure;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import org.json.JSONArray;
import org.json.JSONObject;

public class VerificationResultDialog extends Dialog {

    private ImageView statusIcon;
    private TextView titleText, verdictEmoji, verdictText;
    private TextView contentTypeText, threatLevelText, confidenceScoreText;
    private ProgressBar confidenceProgressBar;
    private CardView scamTypeCard, forwardingInfoCard, threatLevelCard;
    private TextView scamTypeText, forwardingInfoText;
    private TextView summaryText, analysisText, recommendationText, toggleAnalysis;
    private LinearLayout analysisSection, redFlagsSection, redFlagsContainer;
    private LinearLayout dateValidationSection, factCheckSection, contactVerificationSection, upiValidationSection;
    private MaterialButton btnReportScam, btnVerifyAnother, btnDone;
    private ImageView btnCloseDialog;
    private View headerSection;

    private OnActionListener actionListener;
    private Context context;
    private boolean isDarkTheme;

    // Color constants
    private static final String COLOR_GREEN = "#4CAF50";
    private static final String COLOR_YELLOW = "#FFC107";
    private static final String COLOR_ORANGE = "#FF9800";
    private static final String COLOR_RED = "#F44336";
    private static final String COLOR_DARK_RED = "#D32F2F";
    private static final String COLOR_GRAY = "#9E9E9E";

    public interface OnActionListener {
        void onReportScam();
        void onVerifyAnother();
        void onDone();
    }

    public VerificationResultDialog(@NonNull Context context) {
        super(context);
        this.context = context;
        this.isDarkTheme = isNightMode();
        setupDialog();
    }

    private boolean isNightMode() {
        int nightModeFlags = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    private void setupDialog() {
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        View view = LayoutInflater.from(getContext()).inflate(
                R.layout.dialog_verification_result, null);
        setContentView(view);

        Window window = getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        initializeViews(view);
        setupClickListeners();
    }

    private void initializeViews(View view) {
        // Header
        headerSection = view.findViewById(R.id.headerSection);
        statusIcon = view.findViewById(R.id.statusIcon);
        titleText = view.findViewById(R.id.titleText);
        verdictEmoji = view.findViewById(R.id.verdictEmoji);
        verdictText = view.findViewById(R.id.verdictText);
        btnCloseDialog = view.findViewById(R.id.btnCloseDialog);

        // Info cards
        contentTypeText = view.findViewById(R.id.contentTypeText);
        threatLevelText = view.findViewById(R.id.threatLevelText);
        threatLevelCard = view.findViewById(R.id.threatLevelCard);
        confidenceScoreText = view.findViewById(R.id.confidenceScoreText);
        confidenceProgressBar = view.findViewById(R.id.confidenceProgressBar);

        // Special cards
        scamTypeCard = view.findViewById(R.id.scamTypeCard);
        scamTypeText = view.findViewById(R.id.scamTypeText);
        forwardingInfoCard = view.findViewById(R.id.forwardingInfoCard);
        forwardingInfoText = view.findViewById(R.id.forwardingInfoText);

        // Content sections
        summaryText = view.findViewById(R.id.summaryText);
        analysisSection = view.findViewById(R.id.analysisSection);
        analysisText = view.findViewById(R.id.analysisText);
        toggleAnalysis = view.findViewById(R.id.toggleAnalysis);
        redFlagsSection = view.findViewById(R.id.redFlagsSection);
        redFlagsContainer = view.findViewById(R.id.redFlagsContainer);
        recommendationText = view.findViewById(R.id.recommendationText);

        // New enhanced sections
        dateValidationSection = view.findViewById(R.id.dateValidationSection);
        factCheckSection = view.findViewById(R.id.factCheckSection);
        contactVerificationSection = view.findViewById(R.id.contactVerificationSection);
        upiValidationSection = view.findViewById(R.id.upiValidationSection);

        // Buttons
        btnReportScam = view.findViewById(R.id.btnReportScam);
        btnVerifyAnother = view.findViewById(R.id.btnVerifyAnother);
        btnDone = view.findViewById(R.id.btnDone);
    }

    private void setupClickListeners() {
        btnCloseDialog.setOnClickListener(v -> dismiss());

        toggleAnalysis.setOnClickListener(v -> {
            if (analysisSection.getVisibility() == View.GONE) {
                analysisSection.setVisibility(View.VISIBLE);
                toggleAnalysis.setText("▲ Hide Detailed Analysis");
            } else {
                analysisSection.setVisibility(View.GONE);
                toggleAnalysis.setText("▼ Show Detailed Analysis");
            }
        });

        btnReportScam.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onReportScam();
            }
            dismiss();
        });

        btnVerifyAnother.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onVerifyAnother();
            }
            dismiss();
        });

        btnDone.setOnClickListener(v -> {
            if (actionListener != null) {
                actionListener.onDone();
            }
            dismiss();
        });
    }

    public void setResult(JSONObject result) {
        try {
            // Extract data
            String contentType = result.optString("contentType", "Unknown");
            boolean isAuthentic = result.optBoolean("isAuthentic", false);
            int confidenceScore = result.optInt("confidenceScore", 0);
            String verdict = result.optString("verdict", "UNKNOWN");
            String threatLevel = result.optString("threatLevel", "UNKNOWN");
            String statusColor = result.optString("statusColor", "GRAY");
            String statusIconType = result.optString("statusIcon", "info");
            String summary = result.optString("summary", "");
            String analysis = result.optString("analysis", "");
            String recommendation = result.optString("recommendation", "");
            String scamType = result.optString("scamType", null);
            Boolean isForwarded = result.has("isForwarded") && !result.isNull("isForwarded")
                    ? result.optBoolean("isForwarded") : null;
            String forwardedTimes = result.optString("forwardedTimes", null);

            // Set header with color-coded gradient
            setupHeaderWithColorCoding(verdict, threatLevel, statusColor, statusIconType, confidenceScore);

            // Set verdict badge
            verdictEmoji.setText(getVerdictEmoji(verdict));
            verdictText.setText(verdict);

            // Set content type
            contentTypeText.setText(getContentTypeIcon(contentType) + " " + contentType);

            // Set threat level with background color
            threatLevelText.setText(getThreatEmoji(threatLevel) + " " + threatLevel);
            setThreatLevelCardColor(threatLevel, statusColor);

            // Set confidence score with color-coded progress
            confidenceScoreText.setText(confidenceScore + "%");
            confidenceProgressBar.setProgress(confidenceScore);
            setProgressBarColor(confidenceScore, statusColor);

            // Handle scam type
            if (scamType != null && !scamType.equals("null") && !scamType.isEmpty()) {
                scamTypeCard.setVisibility(View.VISIBLE);
                scamTypeText.setText(scamType);
            }

            // Handle forwarding info
            if (isForwarded != null && isForwarded) {
                forwardingInfoCard.setVisibility(View.VISIBLE);
                String forwardText = "This message has been forwarded";
                if (forwardedTimes != null && !forwardedTimes.equals("null")) {
                    forwardText += " " + forwardedTimes;
                }
                forwardText += ".\n⚠️ Be extra cautious with forwarded messages!";
                forwardingInfoText.setText(forwardText);
            }

            // Set summary
            summaryText.setText(summary);

            // Set analysis
            if (!analysis.isEmpty()) {
                analysisText.setText(analysis);
            } else {
                toggleAnalysis.setVisibility(View.GONE);
            }

            // Display date validation (NEW)
            displayDateValidation(result);

            // Display fact-check results (NEW)
            displayFactCheckResults(result);

            // Display contact verification (NEW)
            displayContactVerification(result);

            // Display UPI validation (NEW)
            displayUpiValidation(result);

            // Handle red flags
            if (result.has("redFlags")) {
                JSONArray redFlags = result.getJSONArray("redFlags");
                if (redFlags.length() > 0) {
                    redFlagsSection.setVisibility(View.VISIBLE);
                    redFlagsContainer.removeAllViews();

                    for (int i = 0; i < redFlags.length(); i++) {
                        addRedFlag(redFlags.getString(i));
                    }
                }
            }

            // Set recommendation
            recommendationText.setText(recommendation);

            // Show report button for threats
            if (!isAuthentic || confidenceScore < 70 ||
                    threatLevel.equals("HIGH") || threatLevel.equals("CRITICAL") ||
                    verdict.contains("SCAM") || verdict.contains("FAKE")) {
                btnReportScam.setVisibility(View.VISIBLE);
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void setupHeaderWithColorCoding(String verdict, String threatLevel, String statusColor,
                                            String statusIconType, int confidence) {
        // Determine color and icon
        int color = Color.parseColor(getColorForStatus(statusColor));
        int iconRes = getIconResourceForStatus(statusIconType, statusColor);
        String title = getTitleForStatus(verdict, threatLevel);

        // Set status icon with color tint
        statusIcon.setImageResource(iconRes);
        statusIcon.setColorFilter(Color.WHITE);

        // Set title
        titleText.setText(title);
        titleText.setTextColor(Color.WHITE);

        // Create gradient drawable for header
        GradientDrawable gradientDrawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{color, adjustColorBrightness(color, 0.8f)}
        );
        headerSection.setBackground(gradientDrawable);
    }

    private String getColorForStatus(String statusColor) {
        switch (statusColor) {
            case "GREEN": return COLOR_GREEN;
            case "YELLOW": return COLOR_YELLOW;
            case "ORANGE": return COLOR_ORANGE;
            case "RED": return COLOR_RED;
            case "DARK_RED": return COLOR_DARK_RED;
            case "GRAY":
            default: return COLOR_GRAY;
        }
    }

    private int getIconResourceForStatus(String statusIconType, String statusColor) {
        // First check explicit icon type
        switch (statusIconType) {
            case "shield_check": return R.drawable.ic_shield_check;
            case "warning": return R.drawable.ic_warning;
            case "alert": return R.drawable.ic_shield_alert;
            case "error": return R.drawable.ic_error;
            case "info": return R.drawable.ic_info;
        }

        // Fallback to color-based icon
        switch (statusColor) {
            case "GREEN": return R.drawable.ic_shield_check;
            case "YELLOW": return R.drawable.ic_warning;
            case "ORANGE": return R.drawable.ic_shield_alert;
            case "RED":
            case "DARK_RED": return R.drawable.ic_error;
            case "GRAY":
            default: return R.drawable.ic_info;
        }
    }

    private String getTitleForStatus(String verdict, String threatLevel) {
        if (verdict.contains("SCAM") || threatLevel.equals("CRITICAL")) {
            return "⚠️ SCAM DETECTED!";
        } else if (verdict.contains("FAKE") || threatLevel.equals("HIGH")) {
            return "🚨 Likely Fraudulent";
        } else if (verdict.contains("SUSPICIOUS") || threatLevel.equals("MEDIUM")) {
            return "⚠️ Suspicious Content";
        } else if (verdict.contains("GENUINE")) {
            return "✓ Verification Complete";
        } else if (verdict.contains("NOT APPLICABLE")) {
            return "ℹ️ Content Not Applicable";
        } else {
            return "📊 Analysis Complete";
        }
    }

    private void setThreatLevelCardColor(String threatLevel, String statusColor) {
        int backgroundColor;
        String colorHex = getColorForStatus(statusColor);

        // Create lighter version for card background
        int baseColor = Color.parseColor(colorHex);
        backgroundColor = adjustColorAlpha(baseColor, 0.15f);

        threatLevelCard.setCardBackgroundColor(backgroundColor);

        // Set text color
        int textColor = Color.parseColor(colorHex);
        threatLevelText.setTextColor(textColor);
    }

    private void setProgressBarColor(int score, String statusColor) {
        String colorHex = getColorForStatus(statusColor);
        int color = Color.parseColor(colorHex);

        // Create gradient for progress bar
        GradientDrawable gradientDrawable = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{color, adjustColorBrightness(color, 1.2f)}
        );
        gradientDrawable.setCornerRadius(8f);

        confidenceProgressBar.setProgressDrawable(gradientDrawable);
    }

    private void displayDateValidation(JSONObject result) {
        try {
            if (result.has("dateValidation")) {
                JSONObject dateValidation = result.getJSONObject("dateValidation");
                dateValidationSection.setVisibility(View.VISIBLE);
                dateValidationSection.removeAllViews();

                // Add section header
                addSectionHeader(dateValidationSection, "📅 Date & Time Validation");

                // Date in screenshot
                String dateInScreenshot = dateValidation.optString("dateInScreenshot", "Not found");
                addInfoRow(dateValidationSection, "Screenshot Date:", dateInScreenshot);

                // Time in screenshot
                String timeInScreenshot = dateValidation.optString("timeInScreenshot", "Not found");
                addInfoRow(dateValidationSection, "Screenshot Time:", timeInScreenshot);

                // Date verdict with color coding
                String dateVerdict = dateValidation.optString("dateVerdict", "Unknown");
                addColorCodedRow(dateValidationSection, "Validation Result:", dateVerdict,
                        getColorForDateVerdict(dateVerdict));

                // Age of content
                String ageOfContent = dateValidation.optString("ageOfContent", "unknown");
                addInfoRow(dateValidationSection, "Content Age:", ageOfContent);

                // Future date warning
                boolean isFutureDate = dateValidation.optBoolean("isFutureDate", false);
                if (isFutureDate) {
                    addWarningRow(dateValidationSection, "⚠️ WARNING: Date is in the future!");
                }
            } else {
                dateValidationSection.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            e.printStackTrace();
            dateValidationSection.setVisibility(View.GONE);
        }
    }

    private void displayFactCheckResults(JSONObject result) {
        try {
            if (result.has("factCheckResults")) {
                JSONObject factCheck = result.getJSONObject("factCheckResults");
                factCheckSection.setVisibility(View.VISIBLE);
                factCheckSection.removeAllViews();

                // Add section header
                addSectionHeader(factCheckSection, "🔍 Fact-Check Results");

                // Fact check verdict
                String verdict = factCheck.optString("factCheckVerdict", "Not checked");
                addColorCodedRow(factCheckSection, "Verdict:", verdict,
                        getColorForFactCheckVerdict(verdict));

                // Claims found
                if (factCheck.has("claimsFound")) {
                    JSONArray claims = factCheck.getJSONArray("claimsFound");
                    if (claims.length() > 0) {
                        addSubHeader(factCheckSection, "Claims Found:");
                        for (int i = 0; i < claims.length(); i++) {
                            addBulletPoint(factCheckSection, claims.getString(i));
                        }
                    }
                }

                // Verification source
                String source = factCheck.optString("verificationSource", "");
                if (!source.isEmpty()) {
                    addInfoRow(factCheckSection, "Verification Method:", source);
                }

                // Misinformation type
                String misInfoType = factCheck.optString("misinformationType", "None");
                if (!misInfoType.equals("None")) {
                    addWarningRow(factCheckSection, "⚠️ Type: " + misInfoType);
                }
            } else {
                factCheckSection.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            e.printStackTrace();
            factCheckSection.setVisibility(View.GONE);
        }
    }

    private void displayContactVerification(JSONObject result) {
        try {
            if (result.has("contactVerification")) {
                JSONObject contactVerif = result.getJSONObject("contactVerification");
                contactVerificationSection.setVisibility(View.VISIBLE);
                contactVerificationSection.removeAllViews();

                // Add section header
                addSectionHeader(contactVerificationSection, "📞 Contact Verification");

                // Sender ID
                String senderID = contactVerif.optString("senderID", "Not found");
                addInfoRow(contactVerificationSection, "Sender ID/Number:", senderID);

                // Contact verdict
                String contactVerdict = contactVerif.optString("contactVerdict", "Unknown");
                addColorCodedRow(contactVerificationSection, "Verification:", contactVerdict,
                        getColorForContactVerdict(contactVerdict));

                // Bank name
                String bankName = contactVerif.optString("bankName", "");
                if (!bankName.isEmpty() && !bankName.equals("null")) {
                    addInfoRow(contactVerificationSection, "Bank:", bankName);
                }

                // Official contact if fake detected
                String officialContact = contactVerif.optString("officialContact", "");
                if (!officialContact.isEmpty() && !officialContact.equals("null")) {
                    addSuccessRow(contactVerificationSection, "✓ Official Contact: " + officialContact);
                }

                // URLs found
                if (contactVerif.has("urlsFound")) {
                    JSONArray urls = contactVerif.getJSONArray("urlsFound");
                    if (urls.length() > 0) {
                        addSubHeader(contactVerificationSection, "URLs Found:");
                        boolean urlsLegit = contactVerif.optBoolean("urlsLegitimate", false);

                        for (int i = 0; i < urls.length(); i++) {
                            if (urlsLegit) {
                                addBulletPoint(contactVerificationSection, urls.getString(i));
                            } else {
                                addWarningBulletPoint(contactVerificationSection, urls.getString(i));
                            }
                        }
                    }
                }
            } else {
                contactVerificationSection.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            e.printStackTrace();
            contactVerificationSection.setVisibility(View.GONE);
        }
    }

    private void displayUpiValidation(JSONObject result) {
        try {
            if (result.has("upiValidation")) {
                JSONObject upiValid = result.getJSONObject("upiValidation");
                boolean hasUPI = upiValid.optBoolean("hasUPI", false);

                if (!hasUPI) {
                    upiValidationSection.setVisibility(View.GONE);
                    return;
                }

                upiValidationSection.setVisibility(View.VISIBLE);
                upiValidationSection.removeAllViews();

                // Add section header
                addSectionHeader(upiValidationSection, "💳 UPI Payment Validation");

                // UPI ID
                String upiID = upiValid.optString("upiID", "Not found");
                addInfoRow(upiValidationSection, "UPI ID:", upiID);

                // UPI Handle
                String upiHandle = upiValid.optString("upiHandle", "Not found");
                addInfoRow(upiValidationSection, "UPI Handle:", upiHandle);

                // Transaction ID
                String transactionID = upiValid.optString("transactionID", "Not found");
                addInfoRow(upiValidationSection, "Transaction ID:", transactionID);

                // Amount
                String amount = upiValid.optString("amount", "Not found");
                addInfoRow(upiValidationSection, "Amount:", amount);

                // UPI verdict
                String upiVerdict = upiValid.optString("upiVerdict", "Unknown");
                addColorCodedRow(upiValidationSection, "Validation:", upiVerdict,
                        getColorForUpiVerdict(upiVerdict));
            } else {
                upiValidationSection.setVisibility(View.GONE);
            }
        } catch (Exception e) {
            e.printStackTrace();
            upiValidationSection.setVisibility(View.GONE);
        }
    }

    // Helper methods for adding UI elements
    private void addSectionHeader(LinearLayout parent, String text) {
        TextView header = new TextView(context);
        header.setText(text);
        header.setTextSize(14);
        header.setTypeface(null, android.graphics.Typeface.BOLD);
        header.setTextColor(isDarkTheme ? Color.WHITE : Color.parseColor("#212121"));
        header.setPadding(0, 24, 0, 12);
        parent.addView(header);
    }

    private void addSubHeader(LinearLayout parent, String text) {
        TextView header = new TextView(context);
        header.setText(text);
        header.setTextSize(12);
        header.setTypeface(null, android.graphics.Typeface.BOLD);
        header.setTextColor(Color.parseColor("#757575"));
        header.setPadding(0, 12, 0, 4);
        parent.addView(header);
    }

    private void addInfoRow(LinearLayout parent, String label, String value) {
        TextView textView = new TextView(context);
        textView.setText(label + " " + value);
        textView.setTextSize(13);
        textView.setTextColor(isDarkTheme ? Color.LTGRAY : Color.DKGRAY);
        textView.setPadding(0, 6, 0, 6);
        parent.addView(textView);
    }

    private void addColorCodedRow(LinearLayout parent, String label, String value, String colorHex) {
        TextView textView = new TextView(context);
        textView.setText(label + " " + value);
        textView.setTextSize(13);
        textView.setTypeface(null, android.graphics.Typeface.BOLD);
        textView.setTextColor(Color.parseColor(colorHex));
        textView.setPadding(0, 6, 0, 6);
        parent.addView(textView);
    }

    private void addWarningRow(LinearLayout parent, String text) {
        TextView textView = new TextView(context);
        textView.setText(text);
        textView.setTextSize(13);
        textView.setTypeface(null, android.graphics.Typeface.BOLD);
        textView.setTextColor(Color.parseColor(COLOR_RED));
        textView.setPadding(0, 8, 0, 8);
        parent.addView(textView);
    }

    private void addSuccessRow(LinearLayout parent, String text) {
        TextView textView = new TextView(context);
        textView.setText(text);
        textView.setTextSize(13);
        textView.setTypeface(null, android.graphics.Typeface.BOLD);
        textView.setTextColor(Color.parseColor(COLOR_GREEN));
        textView.setPadding(0, 8, 0, 8);
        parent.addView(textView);
    }

    private void addBulletPoint(LinearLayout parent, String text) {
        TextView textView = new TextView(context);
        textView.setText("• " + text);
        textView.setTextSize(12);
        textView.setTextColor(isDarkTheme ? Color.LTGRAY : Color.DKGRAY);
        textView.setPadding(16, 4, 0, 4);
        parent.addView(textView);
    }

    private void addWarningBulletPoint(LinearLayout parent, String text) {
        TextView textView = new TextView(context);
        textView.setText("• " + text);
        textView.setTextSize(12);
        textView.setTextColor(Color.parseColor(COLOR_RED));
        textView.setPadding(16, 4, 0, 4);
        parent.addView(textView);
    }

    // Color determination methods
    private String getColorForDateVerdict(String verdict) {
        if (verdict.contains("Invalid") || verdict.contains("Future") || verdict.contains("Suspicious")) {
            return COLOR_RED;
        } else if (verdict.contains("Valid")) {
            return COLOR_GREEN;
        }
        return COLOR_GRAY;
    }

    private String getColorForFactCheckVerdict(String verdict) {
        if (verdict.contains("FALSE") || verdict.contains("Hoax")) {
            return COLOR_DARK_RED;
        } else if (verdict.contains("True")) {
            return COLOR_GREEN;
        } else if (verdict.contains("Partially")) {
            return COLOR_YELLOW;
        }
        return COLOR_GRAY;
    }

    private String getColorForContactVerdict(String verdict) {
        if (verdict.contains("FAKE") || verdict.contains("Spoofed")) {
            return COLOR_RED;
        } else if (verdict.contains("Official")) {
            return COLOR_GREEN;
        } else if (verdict.contains("Suspicious")) {
            return COLOR_ORANGE;
        }
        return COLOR_GRAY;
    }

    private String getColorForUpiVerdict(String verdict) {
        if (verdict.contains("FAKE") || verdict.contains("Invalid")) {
            return COLOR_RED;
        } else if (verdict.contains("Genuine")) {
            return COLOR_GREEN;
        } else if (verdict.contains("Suspicious")) {
            return COLOR_ORANGE;
        }
        return COLOR_GRAY;
    }

    private void addRedFlag(String flag) {
        TextView textView = new TextView(context);
        textView.setText("• " + flag);
        textView.setTextSize(13);
        textView.setTextColor(Color.parseColor(COLOR_RED));
        textView.setPadding(0, 8, 0, 8);
        redFlagsContainer.addView(textView);
    }

    private String getVerdictEmoji(String verdict) {
        switch (verdict.toUpperCase()) {
            case "GENUINE": return "✓";
            case "SUSPICIOUS": return "⚠️";
            case "LIKELY FAKE": return "⚠️";
            case "SCAM":
            case "CONFIRMED SCAM": return "🚨";
            default: return "ℹ️";
        }
    }

    private String getThreatEmoji(String threatLevel) {
        switch (threatLevel.toUpperCase()) {
            case "NONE": return "✓";
            case "LOW": return "🟢";
            case "MEDIUM": return "🟡";
            case "HIGH": return "🟠";
            case "CRITICAL": return "🔴";
            default: return "⚪";
        }
    }

    private String getContentTypeIcon(String contentType) {
        if (contentType.toLowerCase().contains("whatsapp")) return "💬";
        if (contentType.toLowerCase().contains("sms")) return "📱";
        if (contentType.toLowerCase().contains("bank")) return "🏦";
        if (contentType.toLowerCase().contains("payment") || contentType.toLowerCase().contains("upi")) return "💳";
        if (contentType.toLowerCase().contains("email")) return "📧";
        return "📄";
    }

    // Color utility methods
    private int adjustColorBrightness(int color, float factor) {
        int red = (int) (Color.red(color) * factor);
        int green = (int) (Color.green(color) * factor);
        int blue = (int) (Color.blue(color) * factor);

        red = Math.min(255, Math.max(0, red));
        green = Math.min(255, Math.max(0, green));
        blue = Math.min(255, Math.max(0, blue));

        return Color.rgb(red, green, blue);
    }

    private int adjustColorAlpha(int color, float alpha) {
        int alphaValue = (int) (255 * alpha);
        return Color.argb(alphaValue, Color.red(color), Color.green(color), Color.blue(color));
    }

    public void setOnActionListener(OnActionListener listener) {
        this.actionListener = listener;
    }
}