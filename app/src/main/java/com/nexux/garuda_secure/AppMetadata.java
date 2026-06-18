package com.nexux.garuda_secure;

import android.graphics.Bitmap;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * AppMetadata — data container for a single "verify" session.
 *
 * Fields captured by GarudaAccessibilityService are kept for logging only.
 * GeminiAnalyzer sends ONLY the screenshot bitmap to the AI.
 */
public class AppMetadata implements Serializable {

    private static final long serialVersionUID = 1L;

    // ── Captured at ──────────────────────────────────────────────────────────
    public String capturedAt  = "";

    // ── App context (logged only — NOT sent to Gemini) ───────────────────────
    public String packageName  = "";
    public String appName      = "";
    public String appCategory  = "";   // MESSAGES | BROWSER | BANKING | OTHER

    // ── Browser context (logged only) ────────────────────────────────────────
    public String browserUrl   = "";
    public String browserTitle = "";

    // ── Messaging context (logged only) ──────────────────────────────────────
    public String contactName   = "";
    public String contactNumber = "";
    public List<String> messages = new ArrayList<>();

    // ── Raw screen text (logged only) ────────────────────────────────────────
    public String rawScreenText = "";

    // ── Screenshot — THE ONLY FIELD SENT TO GEMINI ───────────────────────────
    /** The captured screenshot bitmap. Transient so it is not serialised. */
    public transient Bitmap screenshot;

    /**
     * True when the device runs Android < 11 (API < 30) and takeScreenshot()
     * is unavailable. Lets the result screen show a clear message.
     */
    public boolean screenshotUnsupported = false;

    // ── Gemini result fields (written by GeminiAnalyzer) ─────────────────────
    public boolean geminiAnalyzed       = false;
    public String  geminiVerdict        = "";   // SAFE | SUSPICIOUS | SCAM | UNKNOWN
    public String  geminiRiskLevel      = "";   // LOW | MEDIUM | HIGH | CRITICAL | UNKNOWN
    public String  geminiSummary        = "";
    public String  geminiAnalysis       = "";
    public String  geminiRecommendation = "";
    public String  geminiRedFlags       = "";   // bullet-list string
    public String  geminiScamType       = null; // nullable
    public String foregroundAppLabel;
    public String foregroundAppPackage;
    public boolean foregroundAppIsSystem;
    public String geminiUserSummary;
    // Correct:
    public List<String> extractedEmailsAndLinks;
    public String phishingFindings;
    public String geminiPhishingFindings;


    // ────────────────────────────────────────────────────────────────────────
    // Factory helpers
    // ────────────────────────────────────────────────────────────────────────

    /**
     * Returns a new AppMetadata that carries ONLY the screenshot from
     * {@code source}. All text / contact / package fields are left blank so
     * they cannot accidentally be included in any API payload.
     */
    public static AppMetadata screenshotOnly(AppMetadata source) {
        AppMetadata slim = new AppMetadata();
        slim.capturedAt  = source.capturedAt;
        slim.screenshot  = source.screenshot;  // ← only field that matters for Gemini
        // appCategory is kept for display-only inferences in VerificationResultActivity
        slim.appCategory = source.appCategory;
        slim.appName     = source.appName;
        return slim;
    }

    /** Returns a placeholder AppMetadata used when the service is unavailable. */
    public static AppMetadata unavailable() {
        AppMetadata m = new AppMetadata();
        m.geminiVerdict   = "UNKNOWN";
        m.geminiRiskLevel = "UNKNOWN";
        m.geminiSummary   = "Accessibility service is not running. Please enable it in Settings.";
        m.geminiAnalyzed  = true;
        return m;
    }

}