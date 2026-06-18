package com.nexux.garuda_secure;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * VerificationResultActivity
 *
 * Fix 1 — Loading shown inside the drawer, not as a full-screen overlay.
 *          layoutLoading sits at the top of the NestedScrollView; the scrim is
 *          always visible behind the sheet while the user waits.
 *
 * Fix 2 — Drawer is draggable via BottomSheetBehavior (set in XML).
 *          The sheet starts at peekHeight=420dp and expands to full screen when
 *          the user drags up. Dragging below peekHeight dismisses the activity.
 *
 * Fix 3 — API rate-limit (HTTP 429) surfaces a human-readable error inside the
 *          drawer's layoutError panel instead of leaving the sheet empty.
 *          GeminiAnalyzer must pass the error string; this activity detects the
 *          "rate" / "429" / "quota" keywords and shows the specific message.
 */
public class VerificationResultActivity extends AppCompatActivity {

    private static final String TAG = "VerifResultActivity";

    /** Key used by GarudaQuickTileService when launching this activity. */
    public static final String EXTRA_METADATA = "extra_metadata";

    // ── Bottom sheet ─────────────────────────────────────────────────────────
    private androidx.core.widget.NestedScrollView bottomSheet;
    private BottomSheetBehavior<androidx.core.widget.NestedScrollView> sheetBehavior;

    // ── State panels ─────────────────────────────────────────────────────────
    private LinearLayout layoutLoading;   // FIX 1 — in-drawer spinner
    private LinearLayout layoutError;     // FIX 3 — error / rate-limit panel
    private LinearLayout layoutContent;   // actual results

    // ── Error panel views ────────────────────────────────────────────────────
    private TextView       errorTitleText;
    private TextView       errorMessageText;
    private MaterialButton btnRetry;
    private MaterialButton btnDismissError;

    // ── Header ───────────────────────────────────────────────────────────────
    private View      headerSection;
    private ImageView statusIcon;
    private TextView  titleText;
    private TextView  verdictEmoji;
    private TextView  verdictText;

    // ── Info cards ───────────────────────────────────────────────────────────
    private TextView    contentTypeText;
    private TextView    threatLevelText;
    private CardView    threatLevelCard;
    private TextView    confidenceScoreText;
    private ProgressBar confidenceProgressBar;

    // ── Special cards ────────────────────────────────────────────────────────
    private CardView scamTypeCard;
    private TextView scamTypeText;
    private CardView forwardingInfoCard;
    private TextView forwardingInfoText;

    // ── Body ─────────────────────────────────────────────────────────────────
    private TextView     summaryText;
    private TextView     toggleAnalysis;
    private LinearLayout analysisSection;
    private TextView     analysisText;
    private LinearLayout redFlagsSection;
    private LinearLayout redFlagsContainer;
    private TextView     recommendationText;

    // ── Detail sections ──────────────────────────────────────────────────────
    private LinearLayout dateValidationSection;
    private LinearLayout factCheckSection;
    private LinearLayout contactVerificationSection;
    private LinearLayout upiValidationSection;

    // ── Buttons ──────────────────────────────────────────────────────────────
    private MaterialButton btnReportScam;
    private View           btnVerifyAnother;
    private MaterialButton btnDone;

    // ── Pending retry metadata ────────────────────────────────────────────────
    private AppMetadata pendingMeta;

    // ── Color constants ───────────────────────────────────────────────────────
    private static final String COLOR_GREEN    = "#4CAF50";
    private static final String COLOR_YELLOW   = "#FFC107";
    private static final String COLOR_ORANGE   = "#FF9800";
    private static final String COLOR_RED      = "#F44336";
    private static final String COLOR_DARK_RED = "#D32F2F";
    private static final String COLOR_GRAY     = "#9E9E9E";

    // ────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verification_result);

        bindViews();
        setupBottomSheet();       // FIX 2
        setupStaticListeners();

        if (getWindow() != null) {
            getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            );
        }

        AppMetadata meta = (AppMetadata) getIntent()
                .getSerializableExtra(EXTRA_METADATA);

        if (meta == null) {
            Log.e(TAG, "No AppMetadata received — finishing");
            Toast.makeText(this, "Verification data not found.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        pendingMeta = meta;

        if (meta.geminiAnalyzed) {
            showContent();
            renderFromMeta(meta);
        } else {
            showLoading();           // FIX 1
            analyzeScreenshotOnly(meta);
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // View binding
    // ────────────────────────────────────────────────────────────────────────

    private void bindViews() {
        bottomSheet                 = findViewById(R.id.bottomSheet);
        layoutLoading               = findViewById(R.id.layoutLoading);
        layoutError                 = findViewById(R.id.layoutError);
        layoutContent               = findViewById(R.id.layoutContent);
        errorTitleText              = findViewById(R.id.errorTitleText);
        errorMessageText            = findViewById(R.id.errorMessageText);
        btnRetry                    = findViewById(R.id.btnRetry);
        btnDismissError             = findViewById(R.id.btnDismissError);
        headerSection               = findViewById(R.id.headerSection);
        statusIcon                  = findViewById(R.id.statusIcon);
        titleText                   = findViewById(R.id.titleText);
        verdictEmoji                = findViewById(R.id.verdictEmoji);
        verdictText                 = findViewById(R.id.verdictText);
        contentTypeText             = findViewById(R.id.contentTypeText);
        threatLevelText             = findViewById(R.id.threatLevelText);
        threatLevelCard             = findViewById(R.id.threatLevelCard);
        confidenceScoreText         = findViewById(R.id.confidenceScoreText);
        confidenceProgressBar       = findViewById(R.id.confidenceProgressBar);
        scamTypeCard                = findViewById(R.id.scamTypeCard);
        scamTypeText                = findViewById(R.id.scamTypeText);
        forwardingInfoCard          = findViewById(R.id.forwardingInfoCard);
        forwardingInfoText          = findViewById(R.id.forwardingInfoText);
        summaryText                 = findViewById(R.id.summaryText);
        toggleAnalysis              = findViewById(R.id.toggleAnalysis);
        analysisSection             = findViewById(R.id.analysisSection);
        analysisText                = findViewById(R.id.analysisText);
        redFlagsSection             = findViewById(R.id.redFlagsSection);
        redFlagsContainer           = findViewById(R.id.redFlagsContainer);
        dateValidationSection       = findViewById(R.id.dateValidationSection);
        factCheckSection            = findViewById(R.id.factCheckSection);
        contactVerificationSection  = findViewById(R.id.contactVerificationSection);
        upiValidationSection        = findViewById(R.id.upiValidationSection);
        recommendationText          = findViewById(R.id.recommendationText);
        btnReportScam               = findViewById(R.id.btnReportScam);
        btnVerifyAnother            = findViewById(R.id.btnVerifyAnother);
        btnDone                     = findViewById(R.id.btnDone);
    }

    // ────────────────────────────────────────────────────────────────────────
    // FIX 2 — Draggable bottom sheet setup
    // ────────────────────────────────────────────────────────────────────────

    private void setupBottomSheet() {
        sheetBehavior = BottomSheetBehavior.from(bottomSheet);

        // Sheet starts half-open at peekHeight; drag up to go full-screen.
        sheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);

        // Dismiss activity when the user swipes the sheet all the way down.
        sheetBehavior.addBottomSheetCallback(new BottomSheetBehavior.BottomSheetCallback() {
            @Override
            public void onStateChanged(@androidx.annotation.NonNull View sheet, int newState) {
                if (newState == BottomSheetBehavior.STATE_HIDDEN) {
                    finish();
                }
            }

            @Override
            public void onSlide(@androidx.annotation.NonNull View sheet, float slideOffset) {
                // Fade the scrim as the sheet rises to full-screen.
                View scrim = findViewById(R.id.scrimView);
                if (scrim != null) {
                    float alpha = 0.4f + (slideOffset * 0.4f); // 0.4 → 0.8
                    scrim.setAlpha(Math.max(0f, Math.min(1f, alpha)));
                }
            }
        });
    }

    // ────────────────────────────────────────────────────────────────────────
    // Static listeners
    // ────────────────────────────────────────────────────────────────────────

    private void setupStaticListeners() {
        if (toggleAnalysis != null) {
            toggleAnalysis.setOnClickListener(v -> {
                if (analysisSection.getVisibility() == View.GONE) {
                    analysisSection.setVisibility(View.VISIBLE);
                    toggleAnalysis.setText("▲  Hide Detailed Analysis");
                    // Expand the sheet so the user can read the newly revealed text.
                    sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                } else {
                    analysisSection.setVisibility(View.GONE);
                    toggleAnalysis.setText("▼  Show Detailed Analysis");
                }
            });
        }

        if (btnDone != null)         btnDone.setOnClickListener(v -> finish());
        if (btnVerifyAnother != null) btnVerifyAnother.setOnClickListener(v -> finish());
        if (btnReportScam != null)   btnReportScam.setOnClickListener(v -> showReportOptions());

        // FIX 3 — error panel buttons
        if (btnRetry != null) {
            btnRetry.setOnClickListener(v -> {
                if (pendingMeta != null) {
                    pendingMeta.geminiAnalyzed = false;
                    showLoading();
                    analyzeScreenshotOnly(pendingMeta);
                }
            });
        }
        if (btnDismissError != null) {
            btnDismissError.setOnClickListener(v -> finish());
        }

        // Scrim tap → dismiss
        View scrim = findViewById(R.id.scrimView);
        if (scrim != null) {
            scrim.setOnClickListener(v -> {
                // Only dismiss if not loading
                if (layoutLoading.getVisibility() != View.VISIBLE) {
                    sheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
                }
            });
        }

        // Close button inside results header
        View closeBtn = findViewById(R.id.btnCloseDialog);
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v ->
                    sheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN));
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Panel visibility helpers — FIX 1 + FIX 3
    // ────────────────────────────────────────────────────────────────────────

    /** Shows the in-drawer spinner; hides everything else. */
    private void showLoading() {
        layoutLoading.setVisibility(View.VISIBLE);
        layoutError.setVisibility(View.GONE);
        layoutContent.setVisibility(View.GONE);
        // Keep sheet at collapsed state while loading so scrim + handle are visible.
        sheetBehavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
    }

    /** Shows result content; hides loading and error panels. */
    private void showContent() {
        layoutLoading.setVisibility(View.GONE);
        layoutError.setVisibility(View.GONE);
        layoutContent.setVisibility(View.VISIBLE);
    }

    /**
     * FIX 3 — Shows the error panel with an appropriate title and message.
     * Detects rate-limit errors by inspecting the error string for "429",
     * "rate", or "quota" keywords and displays a specific user-friendly message.
     */
    private void showError(String rawError) {
        layoutLoading.setVisibility(View.GONE);
        layoutContent.setVisibility(View.GONE);
        layoutError.setVisibility(View.VISIBLE);

        String lowerError = rawError != null ? rawError.toLowerCase() : "";

        if (lowerError.contains("429")
                || lowerError.contains("rate")
                || lowerError.contains("quota")
                || lowerError.contains("exhausted")
                || lowerError.contains("resource_exhausted")) {
            // Rate-limit / quota exceeded
            errorTitleText.setText("Rate Limit Reached");
            errorMessageText.setText(
                    "Garuda AI has hit its request limit for now.\n\n" +
                            "Please wait a minute and try again. " +
                            "If this keeps happening, your daily quota may be exhausted.");
        } else if (lowerError.contains("network")
                || lowerError.contains("timeout")
                || lowerError.contains("unable to resolve")
                || lowerError.contains("connect")) {
            // Network failure
            errorTitleText.setText("No Internet Connection");
            errorMessageText.setText(
                    "Could not reach Garuda AI servers.\n\n" +
                            "Please check your internet connection and try again.");
        } else if (lowerError.contains("401")
                || lowerError.contains("403")
                || lowerError.contains("api key")
                || lowerError.contains("unauthorized")) {
            // Auth failure
            errorTitleText.setText("Authentication Error");
            errorMessageText.setText(
                    "The API key is invalid or has expired.\n\n" +
                            "Please check your Garuda Secure settings.");
            // Hide retry — won't help without a valid key
            btnRetry.setVisibility(View.GONE);
        } else {
            // Generic failure
            errorTitleText.setText("Analysis Failed");
            errorMessageText.setText(
                    "Something went wrong while analysing the screenshot.\n\n" +
                            "Details: " + (rawError != null ? rawError : "unknown error"));
        }

        // Expand the sheet so the error message is fully visible.
        sheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Screenshot-only analysis
    // ────────────────────────────────────────────────────────────────────────

    private void analyzeScreenshotOnly(AppMetadata original) {
        if (original.screenshot == null) {
            original.screenshot = ScreenshotHolder.getAndClear();
            if (original.screenshot != null) {
                Log.d(TAG, "Recovered screenshot from ScreenshotHolder: "
                        + original.screenshot.getWidth() + "x" + original.screenshot.getHeight());
            } else {
                Log.e(TAG, "ScreenshotHolder is also empty — no screenshot available");
            }
        }

        AppMetadata screenshotMeta = AppMetadata.screenshotOnly(original);

        GeminiAnalyzer.analyze(this, screenshotMeta, new GeminiAnalyzer.Callback() {
            @Override
            public void onResult(AppMetadata meta) {
                original.geminiVerdict        = meta.geminiVerdict;
                original.geminiRiskLevel      = meta.geminiRiskLevel;
                original.geminiSummary        = meta.geminiSummary;
                original.geminiRecommendation = meta.geminiRecommendation;
                original.geminiRedFlags       = meta.geminiRedFlags;
                original.geminiAnalyzed       = true;
                showContent();
                renderFromMeta(original);
            }

            @Override
            public void onError(String message) {
                // FIX 3 — show the proper error panel instead of an empty drawer
                showError(message);
            }
        });
    }

    // ────────────────────────────────────────────────────────────────────────
    // Render helpers
    // ────────────────────────────────────────────────────────────────────────

    private void renderFromMeta(AppMetadata meta) {
        try {
            JSONObject result = buildResultJson(meta);
            populateLayout(result);
        } catch (Exception e) {
            Log.e(TAG, "Error rendering result", e);
            showError("Could not display result: " + e.getMessage());
        }
    }

    private JSONObject buildResultJson(AppMetadata m) throws Exception {
        JSONObject r = new JSONObject();

        String verdict   = coalesce(m.geminiVerdict, "UNKNOWN");
        String riskLevel = coalesce(m.geminiRiskLevel, "UNKNOWN");

        String mappedVerdict = mapVerdict(verdict);
        String mappedThreat  = mapThreatLevel(riskLevel);
        String statusColor   = colorForVerdict(mappedVerdict);
        String statusIcon    = iconForVerdict(mappedVerdict);

        r.put("contentType",     inferContentType(m));
        r.put("isAuthentic",     "GENUINE".equals(mappedVerdict));
        r.put("confidenceScore", confidenceFromRisk(riskLevel));
        r.put("verdict",         mappedVerdict);
        r.put("threatLevel",     mappedThreat);
        r.put("statusColor",     statusColor);
        r.put("statusIcon",      statusIcon);
        r.put("summary",         coalesce(m.geminiSummary, "No summary available."));
        r.put("analysis",        coalesce(m.geminiAnalysis, ""));
        r.put("recommendation",  coalesce(m.geminiRecommendation, ""));

        if (m.geminiRedFlags != null && !m.geminiRedFlags.isEmpty()) {
            JSONArray flags = new JSONArray();
            for (String line : m.geminiRedFlags.split("\n")) {
                String cleaned = line.replaceFirst("^•\\s*", "").trim();
                if (!cleaned.isEmpty()) flags.put(cleaned);
            }
            r.put("redFlags", flags);
        } else {
            r.put("redFlags", new JSONArray());
        }

        if (m.geminiScamType != null && !m.geminiScamType.isEmpty()) {
            r.put("scamType", m.geminiScamType);
        }

        return r;
    }

    // ────────────────────────────────────────────────────────────────────────
    // Layout population
    // ────────────────────────────────────────────────────────────────────────

    private void populateLayout(JSONObject result) throws Exception {
        String  contentType    = result.optString("contentType", "Unknown");
        boolean isAuthentic    = result.optBoolean("isAuthentic", false);
        int     confidenceScore= result.optInt("confidenceScore", 0);
        String  verdict        = result.optString("verdict", "UNKNOWN");
        String  threatLevel    = result.optString("threatLevel", "UNKNOWN");
        String  statusColor    = result.optString("statusColor", "GRAY");
        String  statusIconType = result.optString("statusIcon", "info");
        String  summary        = result.optString("summary", "");
        String  analysis       = result.optString("analysis", "");
        String  recommendation = result.optString("recommendation", "");
        String  scamType       = result.optString("scamType", null);

        setupHeader(verdict, threatLevel, statusColor, statusIconType, confidenceScore);

        verdictEmoji.setText(getVerdictEmoji(verdict));
        verdictText.setText(verdict);

        contentTypeText.setText(getContentTypeIcon(contentType) + " " + contentType);
        threatLevelText.setText(getThreatEmoji(threatLevel) + " " + threatLevel);
        setThreatCardColor(threatLevel, statusColor);

        confidenceScoreText.setText(confidenceScore + "%");
        confidenceProgressBar.setProgress(confidenceScore);

        if (scamType != null && !scamType.equals("null") && !scamType.isEmpty()) {
            scamTypeCard.setVisibility(View.VISIBLE);
            scamTypeText.setText(scamType);
        } else {
            scamTypeCard.setVisibility(View.GONE);
        }

        forwardingInfoCard.setVisibility(View.GONE);
        summaryText.setText(summary);

        if (!analysis.isEmpty()) {
            analysisText.setText(analysis);
        } else {
            toggleAnalysis.setVisibility(View.GONE);
            analysisSection.setVisibility(View.GONE);
        }

        if (dateValidationSection != null)      dateValidationSection.setVisibility(View.GONE);
        if (factCheckSection != null)           factCheckSection.setVisibility(View.GONE);
        if (contactVerificationSection != null) contactVerificationSection.setVisibility(View.GONE);
        if (upiValidationSection != null)       upiValidationSection.setVisibility(View.GONE);

        JSONArray redFlags = result.optJSONArray("redFlags");
        if (redFlags != null && redFlags.length() > 0) {
            redFlagsSection.setVisibility(View.VISIBLE);
            redFlagsContainer.removeAllViews();
            for (int i = 0; i < redFlags.length(); i++) {
                addRedFlagView(redFlags.getString(i));
            }
        } else {
            redFlagsSection.setVisibility(View.GONE);
        }

        recommendationText.setText(recommendation);

        boolean showReport = !isAuthentic
                || confidenceScore < 70
                || threatLevel.equals("HIGH")
                || threatLevel.equals("CRITICAL")
                || verdict.contains("SCAM")
                || verdict.contains("FAKE");

        btnReportScam.setVisibility(showReport ? View.VISIBLE : View.GONE);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Header colouring
    // ────────────────────────────────────────────────────────────────────────

    private void setupHeader(String verdict, String threatLevel, String statusColor,
                             String statusIconType, int confidence) {
        int color  = android.graphics.Color.parseColor(colorHex(statusColor));
        int darker = adjustBrightness(color, 0.75f);

        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{color, darker});
        headerSection.setBackground(bg);

        statusIcon.setImageResource(iconRes(statusIconType));
        statusIcon.setColorFilter(android.graphics.Color.WHITE);

        titleText.setText(titleFor(verdict, threatLevel));
        titleText.setTextColor(android.graphics.Color.WHITE);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Mapping helpers
    // ────────────────────────────────────────────────────────────────────────

    private String mapVerdict(String v) {
        if (v == null) return "UNKNOWN";
        switch (v.toUpperCase()) {
            case "SAFE":       return "GENUINE";
            case "SUSPICIOUS": return "SUSPICIOUS";
            case "SCAM":       return "CONFIRMED SCAM";
            default:           return v.toUpperCase();
        }
    }

    private String mapThreatLevel(String r) {
        if (r == null) return "UNKNOWN";
        switch (r.toUpperCase()) {
            case "LOW":      return "LOW";
            case "MEDIUM":   return "MEDIUM";
            case "HIGH":     return "HIGH";
            case "CRITICAL": return "CRITICAL";
            default:         return "UNKNOWN";
        }
    }

    private String colorForVerdict(String v) {
        switch (v) {
            case "GENUINE":        return "GREEN";
            case "LIKELY GENUINE": return "GREEN";
            case "SUSPICIOUS":     return "YELLOW";
            case "LIKELY FAKE":    return "ORANGE";
            case "CONFIRMED SCAM": return "RED";
            default:               return "GRAY";
        }
    }

    private String iconForVerdict(String v) {
        switch (v) {
            case "GENUINE":        return "shield_check";
            case "SUSPICIOUS":     return "warning";
            case "LIKELY FAKE":    return "alert";
            case "CONFIRMED SCAM": return "error";
            default:               return "info";
        }
    }

    private int confidenceFromRisk(String risk) {
        if (risk == null) return 50;
        switch (risk.toUpperCase()) {
            case "CRITICAL": return 95;
            case "HIGH":     return 80;
            case "MEDIUM":   return 60;
            case "LOW":      return 85;
            default:         return 50;
        }
    }

    private String inferContentType(AppMetadata m) {
        if (m.appCategory == null) return "Screen Content";
        switch (m.appCategory) {
            case "MESSAGES": return "WhatsApp / Messaging";
            case "BROWSER":  return "Browser";
            case "BANKING":  return "Banking / UPI";
            default:         return m.appName != null ? m.appName : "Screen Content";
        }
    }

    // ────────────────────────────────────────────────────────────────────────
    // Small UI utilities
    // ────────────────────────────────────────────────────────────────────────

    private void setThreatCardColor(String threatLevel, String statusColor) {
        int base = android.graphics.Color.parseColor(colorHex(statusColor));
        int bg   = adjustAlpha(base, 0.15f);
        int text = android.graphics.Color.parseColor(colorHex(statusColor));
        threatLevelCard.setCardBackgroundColor(bg);
        threatLevelText.setTextColor(text);
    }

    private void addRedFlagView(String flag) {
        TextView tv = new TextView(this);
        tv.setText("• " + flag);
        tv.setTextSize(13);
        tv.setTextColor(android.graphics.Color.parseColor(COLOR_RED));
        tv.setPadding(0, 8, 0, 8);
        redFlagsContainer.addView(tv);
    }

    private void showReportOptions() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🚨 Report Scam")
                .setMessage("Choose how you want to report this scam:")
                .setPositiveButton("National Cybercrime Portal", (d, w) ->
                        Toast.makeText(this,
                                "Visit: https://cybercrime.gov.in\nOr call: 1930",
                                Toast.LENGTH_LONG).show())
                .setNeutralButton("Report to Bank", (d, w) ->
                        Toast.makeText(this,
                                "Call your bank immediately, block card if needed, then report to cybercrime.gov.in",
                                Toast.LENGTH_LONG).show())
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ────────────────────────────────────────────────────────────────────────
    // Display string helpers
    // ────────────────────────────────────────────────────────────────────────

    private String getVerdictEmoji(String v) {
        switch (v.toUpperCase()) {
            case "GENUINE":        return "✓";
            case "SUSPICIOUS":     return "⚠️";
            case "LIKELY FAKE":    return "⚠️";
            case "CONFIRMED SCAM": return "🚨";
            default:               return "ℹ️";
        }
    }

    private String getThreatEmoji(String t) {
        switch (t.toUpperCase()) {
            case "NONE":     return "✓";
            case "LOW":      return "🟢";
            case "MEDIUM":   return "🟡";
            case "HIGH":     return "🟠";
            case "CRITICAL": return "🔴";
            default:         return "⚪";
        }
    }

    private String getContentTypeIcon(String ct) {
        String lower = ct.toLowerCase();
        if (lower.contains("whatsapp") || lower.contains("message")) return "💬";
        if (lower.contains("sms"))                                    return "📱";
        if (lower.contains("bank"))                                   return "🏦";
        if (lower.contains("upi") || lower.contains("payment"))      return "💳";
        if (lower.contains("browser"))                                return "🌐";
        if (lower.contains("email"))                                  return "📧";
        return "📄";
    }

    private String titleFor(String verdict, String threat) {
        if (verdict.contains("SCAM") || "CRITICAL".equals(threat)) return "⚠️ SCAM DETECTED!";
        if (verdict.contains("FAKE") || "HIGH".equals(threat))     return "🚨 Likely Fraudulent";
        if (verdict.contains("SUSPICIOUS"))                         return "⚠️ Suspicious Content";
        if (verdict.contains("GENUINE"))                            return "✓ Verification Complete";
        return "📊 Analysis Complete";
    }

    // ────────────────────────────────────────────────────────────────────────
    // Color / icon utilities
    // ────────────────────────────────────────────────────────────────────────

    private String colorHex(String statusColor) {
        switch (statusColor) {
            case "GREEN":    return COLOR_GREEN;
            case "YELLOW":   return COLOR_YELLOW;
            case "ORANGE":   return COLOR_ORANGE;
            case "RED":      return COLOR_RED;
            case "DARK_RED": return COLOR_DARK_RED;
            default:         return COLOR_GRAY;
        }
    }

    private int iconRes(String type) {
        switch (type) {
            case "shield_check": return R.drawable.ic_shield_check;
            case "warning":      return R.drawable.ic_warning;
            case "alert":        return R.drawable.ic_shield_alert;
            case "error":        return R.drawable.ic_error;
            default:             return R.drawable.ic_info;
        }
    }

    private int adjustBrightness(int color, float factor) {
        return android.graphics.Color.rgb(
                clamp((int)(android.graphics.Color.red(color)   * factor)),
                clamp((int)(android.graphics.Color.green(color) * factor)),
                clamp((int)(android.graphics.Color.blue(color)  * factor)));
    }

    private int adjustAlpha(int color, float alpha) {
        return android.graphics.Color.argb(
                (int)(255 * alpha),
                android.graphics.Color.red(color),
                android.graphics.Color.green(color),
                android.graphics.Color.blue(color));
    }

    private int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    private String coalesce(String a, String b) {
        return (a != null && !a.isEmpty()) ? a : b;
    }
}