package com.nexux.garuda_secure;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

/**
 * Quick Settings tile — "Garuda Verify"
 *
 * Dialog is inflated from R.layout.dialog_verif_with_edge.
 *
 * IDs consumed from that layout:
 *   root_container   — the root FrameLayout
 *   edge_top         — top glow strip
 *   edge_bottom      — bottom glow strip
 *   edge_left        — left glow strip
 *   edge_right       — right glow strip
 *   dialog_background— semi-transparent scrim (tap to dismiss)
 *   dialog_card      — the white CardView (no listener needed)
 *   icon_gradient_bg — FrameLayout View behind the shield icon
 *   btn_cancel       — AppCompatButton "Cancel"
 *   btn_verify       — AppCompatButton "Verify Now"
 *
 * AppMetadata is written to Logcat only — never shown in the UI.
 */
public class GarudaQuickTileService extends TileService {

    private static final String TAG = "GarudaTile";

    /** Purple → violet colour palette for the animated edge glow. */


    private static final int[] GLOW_COLORS = {
            Color.parseColor("#D946EF"),
            Color.parseColor("#A855F7"),
            Color.parseColor("#9333EA"),
            Color.parseColor("#7C3AED"),
            Color.parseColor("#6B21E8"),
            Color.parseColor("#7C3AED"),
            Color.parseColor("#9333EA"),
            Color.parseColor("#A855F7")
    };

    /** Gradient colours for the icon circle background. */
    private static final int[] ICON_BG_COLORS = {
            Color.parseColor("#D946EF"),
            Color.parseColor("#7C3AED")
    };

    private Dialog        confirmDialog;
    private ValueAnimator glowAnimator;

    // ─────────────────────────────────────────────────────────────────────────
    // Tile click
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void onClick() {
        unlockAndRun(() -> {
            pulseTile();
            if (isAccessibilityEnabled()) {
                showConfirmDialog();
            } else {
                showAccessibilityGuide();
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Confirm dialog — wired to dialog_verif_with_edge.xml
    // ─────────────────────────────────────────────────────────────────────────

    private void showConfirmDialog() {
        confirmDialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);

        // Inflate the exact XML layout provided
        View root = LayoutInflater.from(this)
                .inflate(R.layout.dialog_verify_with_edges, null, false);

        // ── Icon gradient circle ─────────────────────────────────────────────
        // The XML has a plain <View id="icon_gradient_bg"> — we paint it here
        View iconBg = root.findViewById(R.id.icon_gradient_bg);
        if (iconBg != null) {
            GradientDrawable grad = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, ICON_BG_COLORS);
            grad.setCornerRadius(999f); // fully round
            iconBg.setBackground(grad);
        }

        // ── Scrim: tap outside card to dismiss ──────────────────────────────
        View scrim = root.findViewById(R.id.dialog_background);
        if (scrim != null) scrim.setOnClickListener(v -> dismissConfirm());

        // ── Cancel button ────────────────────────────────────────────────────
        View cancelBtn = root.findViewById(R.id.btn_cancel);
        if (cancelBtn != null) cancelBtn.setOnClickListener(v -> dismissConfirm());

        // ── Verify Now button ────────────────────────────────────────────────
        View verifyBtn = root.findViewById(R.id.btn_verify);
        if (verifyBtn != null) {
            verifyBtn.setOnClickListener(v -> {
                dismissConfirm();                               // instant — no delay in this block
                // 420 ms: lets Android collapse QS panel so
                // AccessibilityService sees the real foreground app
                new Handler(Looper.getMainLooper())
                        .postDelayed(this::startCapture, 420);
            });
        }

        // ── Dialog window setup ──────────────────────────────────────────────
        confirmDialog.setContentView(root);
        Window w = confirmDialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            // Prevents QS from stealing focus during show
            w.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }

        showDialog(confirmDialog);

        // Re-enable focus so buttons are tappable
        if (w != null) w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);

        // ── Start edge glow animation on the four strips ─────────────────────
        View eTop   = root.findViewById(R.id.edge_top);
        View eBot   = root.findViewById(R.id.edge_bottom);
        View eLeft  = root.findViewById(R.id.edge_left);
        View eRight = root.findViewById(R.id.edge_right);
        if (eTop != null && eBot != null && eLeft != null && eRight != null) {
            startGlowAnimation(eTop, eBot, eLeft, eRight);
        }
    }

    private void dismissConfirm() {
        if (glowAnimator != null) {
            glowAnimator.cancel();
            glowAnimator = null;
        }
        if (confirmDialog != null) {
            confirmDialog.dismiss();
            confirmDialog = null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Capture + launch result activity
    // ─────────────────────────────────────────────────────────────────────────

    private void startCapture() {
        setTileScanning();

        GarudaAccessibilityService acc = GarudaAccessibilityService.getInstance();
        if (acc == null) {
            Log.w(TAG, "Accessibility service is not running — returning unavailable meta");
            launchResult(AppMetadata.unavailable());
            resetTileDelayed();
            return;
        }

        acc.captureWithScreenshot(meta -> {
            logMetadata(meta);   // ← metadata visible in Logcat, never in the UI
            launchResult(meta);
            resetTileDelayed();
        });
    }

    private void launchResult(AppMetadata meta) {
        Intent intent = new Intent(this, VerificationResultActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(VerificationResultActivity.EXTRA_METADATA, meta);
        startActivity(intent);
    }

    /** Dumps all AppMetadata fields to Logcat. Never touches any View. */
    private void logMetadata(AppMetadata meta) {
        Log.d(TAG, "=== Captured AppMetadata ===");
        Log.d(TAG, "  capturedAt  : " + meta.capturedAt);
        Log.d(TAG, "  packageName : " + meta.packageName);
        Log.d(TAG, "  appName     : " + meta.appName);
        Log.d(TAG, "  category    : " + meta.appCategory);
        Log.d(TAG, "  browserUrl  : " + (meta.browserUrl.isEmpty() ? "(none)" : meta.browserUrl));
        Log.d(TAG, "  contact     : " + meta.contactName + " / " + meta.contactNumber);
        Log.d(TAG, "  msgCount    : " + meta.messages.size());
        for (int i = 0; i < Math.min(meta.messages.size(), 5); i++)
            Log.d(TAG, "    msg[" + i + "]: " + meta.messages.get(i));
        Log.d(TAG, "  rawTextLen  : " + meta.rawScreenText.length());
        Log.d(TAG, "============================");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Accessibility guide dialog (service not yet enabled)
    // ─────────────────────────────────────────────────────────────────────────

    private void showAccessibilityGuide() {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);

        View root = LayoutInflater.from(this)
                .inflate(R.layout.dialog_accessibility_guide, null, false);

        // ── Icon gradient circle ─────────────────────────────────────────────
        View iconBg = root.findViewById(R.id.icon_gradient_bg);
        if (iconBg != null) {
            GradientDrawable grad = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, ICON_BG_COLORS);
            grad.setCornerRadius(999f);
            iconBg.setBackground(grad);
        }

        // ── Scrim ────────────────────────────────────────────────────────────
        View scrim = root.findViewById(R.id.dialog_background);
        if (scrim != null) scrim.setOnClickListener(v -> {
            cancelGuideGlow();
            dialog.dismiss();
        });

        // ── Not Now ──────────────────────────────────────────────────────────
        View notNow = root.findViewById(R.id.btn_not_now);
        if (notNow != null) notNow.setOnClickListener(v -> {
            cancelGuideGlow();
            dialog.dismiss();
        });

        // ── Open Settings ────────────────────────────────────────────────────
        View openSettings = root.findViewById(R.id.btn_open_settings);
        if (openSettings != null) {
            openSettings.setOnClickListener(v -> {
                cancelGuideGlow();
                dialog.dismiss();
                Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            });
        }

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            w.setFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        showDialog(dialog);
        if (w != null) w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);

        // ── Edge glow (same animation as verify dialog) ──────────────────────
        View eTop   = root.findViewById(R.id.edge_top);
        View eBot   = root.findViewById(R.id.edge_bottom);
        View eLeft  = root.findViewById(R.id.edge_left);
        View eRight = root.findViewById(R.id.edge_right);
        if (eTop != null && eBot != null && eLeft != null && eRight != null) {
            startGuideGlowAnimation(eTop, eBot, eLeft, eRight);
        }
    }

    // Separate animator reference so it doesn't collide with confirmDialog's glow
    private ValueAnimator guideGlowAnimator;

    private void startGuideGlowAnimation(View top, View bot, View left, View right) {
        applyEdgeGradients(top, bot, left, right, GLOW_COLORS);
        ArgbEvaluator evaluator = new ArgbEvaluator();
        guideGlowAnimator = ValueAnimator.ofFloat(0f, 1f);
        guideGlowAnimator.setDuration(3_500);
        guideGlowAnimator.setRepeatCount(ValueAnimator.INFINITE);
        guideGlowAnimator.setRepeatMode(ValueAnimator.RESTART);
        guideGlowAnimator.addUpdateListener(anim -> {
            float f = anim.getAnimatedFraction();
            int[] rotated = new int[GLOW_COLORS.length];
            for (int i = 0; i < GLOW_COLORS.length; i++) {
                rotated[i] = (int) evaluator.evaluate(
                        f, GLOW_COLORS[i], GLOW_COLORS[(i + 1) % GLOW_COLORS.length]);
            }
            applyEdgeGradients(top, bot, left, right, rotated);
            float alpha = 0.6f + (float) Math.abs(Math.sin(f * Math.PI * 4)) * 0.4f;
            top.setAlpha(alpha); bot.setAlpha(alpha);
            left.setAlpha(alpha); right.setAlpha(alpha);
        });
        guideGlowAnimator.start();
    }

    private void cancelGuideGlow() {
        if (guideGlowAnimator != null) {
            guideGlowAnimator.cancel();
            guideGlowAnimator = null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Edge glow animation
    // ─────────────────────────────────────────────────────────────────────────

    private void startGlowAnimation(View top, View bot, View left, View right) {
        applyEdgeGradients(top, bot, left, right, GLOW_COLORS);

        ArgbEvaluator evaluator = new ArgbEvaluator();
        glowAnimator = ValueAnimator.ofFloat(0f, 1f);
        glowAnimator.setDuration(3_500);
        glowAnimator.setRepeatCount(ValueAnimator.INFINITE);
        glowAnimator.setRepeatMode(ValueAnimator.RESTART);

        glowAnimator.addUpdateListener(anim -> {
            float f = anim.getAnimatedFraction();

            // Rotate the palette one step each frame → flowing colour river
            int[] rotated = new int[GLOW_COLORS.length];
            for (int i = 0; i < GLOW_COLORS.length; i++) {
                rotated[i] = (int) evaluator.evaluate(
                        f,
                        GLOW_COLORS[i],
                        GLOW_COLORS[(i + 1) % GLOW_COLORS.length]);
            }
            applyEdgeGradients(top, bot, left, right, rotated);

            // Pulse alpha 0.6 ↔ 1.0
            float alpha = 0.6f + (float) Math.abs(Math.sin(f * Math.PI * 4)) * 0.4f;
            top.setAlpha(alpha);
            bot.setAlpha(alpha);
            left.setAlpha(alpha);
            right.setAlpha(alpha);
        });

        glowAnimator.start();
    }

    private void applyEdgeGradients(View top, View bot, View left, View right, int[] colors) {
        top.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,  colors));
        bot.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,  colors));
        left.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,  colors));
        right.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,  colors));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tile state helpers
    // ─────────────────────────────────────────────────────────────────────────

    private void pulseTile() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(Tile.STATE_ACTIVE);
        t.updateTile();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Tile t2 = getQsTile();
            if (t2 != null) { t2.setState(Tile.STATE_INACTIVE); t2.updateTile(); }
        }, 250);
    }

    private void setTileScanning() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(Tile.STATE_ACTIVE);
        t.setLabel("Scanning…");
        t.updateTile();
    }

    private void resetTileDelayed() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Tile t = getQsTile();
            if (t == null) return;
            t.setState(Tile.STATE_INACTIVE);
            t.setLabel("Garuda Verify");
            t.updateTile();
        }, 3_500);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Override public void onStartListening() { super.onStartListening(); resetTileDelayed(); }
    @Override public void onTileAdded()      { super.onTileAdded();      resetTileDelayed(); }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (glowAnimator != null)      { glowAnimator.cancel();      glowAnimator      = null; }
        if (guideGlowAnimator != null) { guideGlowAnimator.cancel(); guideGlowAnimator = null; }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Accessibility service enabled check
    // ─────────────────────────────────────────────────────────────────────────

    private boolean isAccessibilityEnabled() {
        String target = getPackageName() + "/" + GarudaAccessibilityService.class.getName();
        try {
            if (Settings.Secure.getInt(getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 0) return false;
            String svcs = Settings.Secure.getString(
                    getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(svcs)) return false;
            TextUtils.SimpleStringSplitter sp = new TextUtils.SimpleStringSplitter(':');
            sp.setString(svcs);
            while (sp.hasNext())
                if (sp.next().equalsIgnoreCase(target)) return true;
        } catch (Exception e) {
            Log.e(TAG, "Accessibility check failed", e);
        }
        return false;
    }
}