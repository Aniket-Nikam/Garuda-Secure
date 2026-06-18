package com.nexux.garuda_secure;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GarudaThreatAlertActivity
 *
 * Entry point tapped from any Garuda Protect notification.
 *
 * ── MODE A  (isThreat = true) ──────────────────────────────────────
 *   Forwards straight to ThreatDetailActivity with all extras intact.
 *
 * ── MODE B  (isThreat = false, URL found in body) ──────────────────
 *   Shows a BottomSheetDialog asking whether the user wants to verify
 *   the URL.
 *     "Verify URL"  → ThreatDetailActivity (verify-only mode)
 *     "Skip"        → MainActivity
 *
 * ── MODE C  (isThreat = false, no URL) ────────────────────────────
 *   Goes straight to MainActivity (unchanged behaviour).
 */
public class GarudaThreatAlertActivity extends Activity {

    /**
     * Boolean extra set by GarudaNotificationService when building the
     * PendingIntent for a threat notification.
     * true  = threat confirmed → MODE A
     * false / absent = normal message → check for URL → MODE B or C
     */
    public static final String EXTRA_IS_THREAT = "extra_is_threat";

    /**
     * Boolean extra forwarded to ThreatDetailActivity so it knows to
     * render in verify-only mode (no threat badge / score bar).
     */
    public static final String EXTRA_VERIFY_ONLY = "extra_verify_only";

    /** Broad pattern matching http/https URLs inside message text. */
    private static final Pattern URL_PATTERN = Pattern.compile(
            "(?i)\\bhttps?://[\\w\\-]+(\\.[\\w\\-]+)+(/[^\\s]*)?",
            Pattern.CASE_INSENSITIVE);

    // ──────────────────────────────────────────────────────────────────
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Transparent window — only the bottom sheet is visible in MODE B
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);

        Intent incoming = getIntent();
        boolean isThreat = incoming.getBooleanExtra(EXTRA_IS_THREAT, false);

        if (isThreat) {
            // ── MODE A ─────────────────────────────────────────────────
            Intent detail = new Intent(this, ThreatDetailActivity.class);
            detail.putExtras(incoming);
            detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(detail);
            finish();

        } else {
            // ── MODE B / C ─────────────────────────────────────────────
            String body   = incoming.getStringExtra(GarudaNotificationService.EXTRA_MSG_BODY);
            String sender = incoming.getStringExtra(GarudaNotificationService.EXTRA_MSG_SENDER);
            String url    = extractFirstUrl(body);

            if (!TextUtils.isEmpty(url)) {
                showVerifyPopup(url, sender, body);   // MODE B
            } else {
                goToMain();                            // MODE C
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  BOTTOM-SHEET POPUP  — MODE B
    //  Ask the user whether to verify the detected URL.
    // ══════════════════════════════════════════════════════════════════
    private void showVerifyPopup(String detectedUrl, String sender, String body) {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        sheet.setCancelable(false); // require an explicit choice

        // ── Root container ────────────────────────────────────────────
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(24), dp(24), dp(36));
        root.setBackgroundColor(Color.WHITE);

        // ── Drag handle ───────────────────────────────────────────────
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(Color.parseColor("#DDDDDD"));
        handleBg.setCornerRadius(dp(4));
        View handle = new View(this);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(40), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(20);
        handle.setLayoutParams(handleLp);
        root.addView(handle);

        // ── Shield / link icon ────────────────────────────────────────
        TextView tvIcon = new TextView(this);
        tvIcon.setText("🔗");
        tvIcon.setTextSize(40);
        tvIcon.setGravity(Gravity.CENTER);
        tvIcon.setLayoutParams(fullWidthLp(0, 0, 0, dp(6)));
        root.addView(tvIcon);

        // ── Title ─────────────────────────────────────────────────────
        TextView tvTitle = new TextView(this);
        tvTitle.setText("Link Found in Message");
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(Color.parseColor("#212121"));
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setLayoutParams(fullWidthLp(0, 0, 0, dp(8)));
        root.addView(tvTitle);

        // ── Subtitle ──────────────────────────────────────────────────
        TextView tvSub = new TextView(this);
        tvSub.setText(
                "This message contains a URL. Some links may be phishing attempts "
                        + "even when they look legitimate. Would you like Garuda to verify it?");
        tvSub.setTextSize(13);
        tvSub.setTextColor(Color.parseColor("#555555"));
        tvSub.setGravity(Gravity.CENTER);
        tvSub.setLineSpacing(dp(3), 1f);
        tvSub.setLayoutParams(fullWidthLp(0, 0, 0, dp(16)));
        root.addView(tvSub);

        // ── Sender chip (shown only when sender is available) ─────────
        if (!TextUtils.isEmpty(sender)) {
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(Color.parseColor("#E3F2FD"));
            chipBg.setCornerRadius(dp(20));

            TextView tvSenderChip = new TextView(this);
            tvSenderChip.setText("From: " + sender);
            tvSenderChip.setTextSize(12);
            tvSenderChip.setTypeface(null, Typeface.BOLD);
            tvSenderChip.setTextColor(Color.parseColor("#1565C0"));
            tvSenderChip.setGravity(Gravity.CENTER);
            tvSenderChip.setBackground(chipBg);
            tvSenderChip.setPadding(dp(16), dp(6), dp(16), dp(6));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            chipLp.gravity = Gravity.CENTER_HORIZONTAL;
            chipLp.bottomMargin = dp(14);
            tvSenderChip.setLayoutParams(chipLp);
            root.addView(tvSenderChip);
        }

        // ── URL preview box ───────────────────────────────────────────
        GradientDrawable urlBg = new GradientDrawable();
        urlBg.setColor(Color.parseColor("#FFF3E0"));
        urlBg.setCornerRadius(dp(10));
        urlBg.setStroke(dp(1), Color.parseColor("#FFB74D"));

        TextView tvUrl = new TextView(this);
        tvUrl.setText(detectedUrl);
        tvUrl.setTextSize(11);
        tvUrl.setTypeface(Typeface.MONOSPACE);
        tvUrl.setTextColor(Color.parseColor("#BF360C"));
        tvUrl.setBackground(urlBg);
        tvUrl.setPadding(dp(12), dp(10), dp(12), dp(10));
        tvUrl.setMaxLines(3);
        tvUrl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvUrl.setLayoutParams(fullWidthLp(0, 0, 0, dp(20)));
        root.addView(tvUrl);

        // ── Primary: Verify button ────────────────────────────────────
        MaterialButton btnVerify = new MaterialButton(this);
        btnVerify.setText("🔍  Verify This URL");
        btnVerify.setTextSize(14);
        btnVerify.setTypeface(null, Typeface.BOLD);
        btnVerify.setTextColor(Color.WHITE);
        btnVerify.setCornerRadius(dp(12));
        LinearLayout.LayoutParams verifyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        verifyLp.bottomMargin = dp(10);
        btnVerify.setLayoutParams(verifyLp);
        // setBackgroundTintList is the correct way with MaterialButton
        btnVerify.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.parseColor("#E65100")));
        root.addView(btnVerify);

        // ── Secondary: Skip button ────────────────────────────────────
        MaterialButton btnSkip = new MaterialButton(
                this, null,
                com.google.android.material.R.attr.borderlessButtonStyle);
        btnSkip.setText("Skip — I trust this link");
        btnSkip.setTextSize(13);
        btnSkip.setTextColor(Color.parseColor("#888888"));
        btnSkip.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        root.addView(btnSkip);

        // ── Click listeners ───────────────────────────────────────────
        btnVerify.setOnClickListener(v -> {
            sheet.dismiss();
            Intent detail = new Intent(this, ThreatDetailActivity.class);
            detail.putExtra(EXTRA_VERIFY_ONLY, true);
            detail.putExtra(GarudaNotificationService.EXTRA_DETECTED_URL, detectedUrl);
            detail.putExtra(GarudaNotificationService.EXTRA_MSG_SENDER, sender);
            detail.putExtra(GarudaNotificationService.EXTRA_MSG_BODY, body);
            detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(detail);
            finish();
        });

        btnSkip.setOnClickListener(v -> {
            sheet.dismiss();
            goToMain();
        });

        // Safety net: if sheet is dismissed some other way, go to main
        sheet.setOnDismissListener(d -> {
            if (!isFinishing()) goToMain();
        });

        sheet.setContentView(root);
        sheet.show();
    }

    // ──────────────────────────────────────────────────────────────────
    private void goToMain() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
        finish();
    }

    /** Returns the first http/https URL found in {@code text}, or null. */
    private String extractFirstUrl(String text) {
        if (TextUtils.isEmpty(text)) return null;
        Matcher m = URL_PATTERN.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** MATCH_PARENT / WRAP_CONTENT LayoutParams with bottom margin. */
    private LinearLayout.LayoutParams fullWidthLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}