package com.nexux.garuda_secure;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * GarudaAccessibilityService
 *
 * FIXES vs previous version:
 * 1. takeScreenshot() needs API 30 (Android 11), NOT 28. On API 28/29 it is
 *    declared but silently calls onFailure(). Guard updated to Build.VERSION_CODES.R.
 * 2. The settle delay is now applied INSIDE the service right before
 *    takeScreenshot() fires, so the QS panel is guaranteed to be gone.
 *    (Previously the 420 ms delay in GarudaQuickTileService was too short and
 *    happened before captureWithScreenshot() was even called.)
 * 3. All onFailure() error codes are logged with human-readable names so we
 *    can tell exactly why a screenshot capture failed.
 * 4. Added meta.screenshotUnsupported flag so VerificationResultActivity can
 *    show a clear "not supported on this Android version" message instead of
 *    the cryptic "No screenshot available for analysis".
 */
public class GarudaAccessibilityService extends AccessibilityService {

    private static final String TAG       = "GarudaAccService";
    private static final String PKG_SYSUI = "com.android.systemui";

    /**
     * Time (ms) to wait after captureWithScreenshot() is called before invoking
     * takeScreenshot(). The QS panel close animation takes ~300 ms on most
     * devices; 700 ms gives comfortable headroom on slower hardware.
     */
    private static final long SCREENSHOT_SETTLE_MS = 700;

    private static GarudaAccessibilityService sInstance;
    private String lastRealApp = "";

    public static GarudaAccessibilityService getInstance() { return sInstance; }

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;

        // Start from the XML-declared info so we don't lose canTakeScreenshot
        // (set in accessibility_service_config.xml for API 31+).
        // For API 30 we must add FLAG_RETRIEVE_INTERACTIVE_WINDOWS programmatically
        // because canTakeScreenshot is ignored on API 30 by some OEMs.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            info = new AccessibilityServiceInfo();
        }

        info.eventTypes          = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
        info.feedbackType        = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.notificationTimeout = 100;

        // FLAG_REPORT_VIEW_IDS — needed for node ID lookup
        // FLAG_RETRIEVE_INTERACTIVE_WINDOWS — required for takeScreenshot() on API 30
        info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;

        setServiceInfo(info);

        Log.d(TAG, "Service connected — SDK " + Build.VERSION.SDK_INT
                + " flags=0x" + Integer.toHexString(info.flags));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString();
        if (!pkg.equals(getPackageName()) && !pkg.equals(PKG_SYSUI)) {
            lastRealApp = pkg;
        }
    }

    @Override public void onInterrupt() {}

    @Override
    public void onDestroy() {
        super.onDestroy();
        sInstance = null;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────────

    public interface CaptureCallback {
        void onCaptured(AppMetadata meta);
    }

    /**
     * Builds accessibility metadata immediately, then waits SCREENSHOT_SETTLE_MS
     * before calling takeScreenshot() (API 30+) so the QS panel is fully gone.
     * Delivers the filled AppMetadata on the main thread via callback.
     */
    public void captureWithScreenshot(CaptureCallback callback) {

        // Collect text / app context now (fast, synchronous on calling thread)
        AppMetadata meta = captureCurrentContext();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Wait for QS panel to fully collapse BEFORE taking the screenshot
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                Log.d(TAG, "Taking screenshot after " + SCREENSHOT_SETTLE_MS + " ms settle");

                takeScreenshot(
                        android.view.Display.DEFAULT_DISPLAY,
                        getMainExecutor(),
                        new TakeScreenshotCallback() {

                            @Override
                            public void onSuccess(ScreenshotResult result) {
                                try {
                                    Bitmap hw = Bitmap.wrapHardwareBuffer(
                                            result.getHardwareBuffer(),
                                            result.getColorSpace());
                                    if (hw != null) {
                                        // Copy to software bitmap — needed for JPEG compression
                                        Bitmap soft = hw.copy(Bitmap.Config.ARGB_8888, false);
                                        hw.recycle();
                                        // Store in BOTH places:
                                        // meta.screenshot — used if caller is in the same process
                                        // ScreenshotHolder — survives Intent serialisation
                                        //   (transient fields are wiped when AppMetadata is
                                        //    parcelled through Intent.putExtra)
                                        meta.screenshot = soft;
                                        ScreenshotHolder.set(soft);
                                        Log.d(TAG, "Screenshot captured "
                                                + soft.getWidth() + "x" + soft.getHeight()
                                                + " — stored in ScreenshotHolder");
                                    } else {
                                        Log.e(TAG, "wrapHardwareBuffer returned null");
                                    }
                                } catch (Exception e) {
                                    Log.e(TAG, "Bitmap copy failed", e);
                                } finally {
                                    result.getHardwareBuffer().close();
                                }
                                callback.onCaptured(meta);
                            }

                            @Override
                            public void onFailure(int errorCode) {
                                Log.e(TAG, "takeScreenshot onFailure: code=" + errorCode
                                        + " — " + describeError(errorCode));
                                // Deliver without screenshot; GeminiAnalyzer shows a clear error
                                callback.onCaptured(meta);
                            }
                        });

            }, SCREENSHOT_SETTLE_MS);

        } else {
            // API < 30 — takeScreenshot not available
            Log.w(TAG, "takeScreenshot() requires API 30+. Device is API " + Build.VERSION.SDK_INT);
            meta.screenshotUnsupported = true;
            new Handler(Looper.getMainLooper()).post(() -> callback.onCaptured(meta));
        }
    }

    private static String describeError(int code) {
        switch (code) {
            case 1: return "INTERVAL_TIME_SHORT (called too quickly, wait ~1s)";
            case 2: return "NO_ACCESSIBILITY_ACCESS (canTakeScreenshot not set in XML?)";
            case 3: return "HARDWAREBUFFER_FAILED";
            default: return "UNKNOWN_" + code;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Context capture (text / metadata only)
    // ─────────────────────────────────────────────────────────────────────────

    public AppMetadata captureCurrentContext() {
        AppMetadata meta = new AppMetadata();
        meta.capturedAt  = String.valueOf(System.currentTimeMillis());
        meta.packageName = lastRealApp;
        meta.appName     = resolveAppName(lastRealApp);
        meta.appCategory = categorize(lastRealApp);

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            meta.rawScreenText = "(No content)";
            return meta;
        }

        switch (meta.appCategory) {
            case "BROWSER":  extractBrowserData(root, meta);  break;
            case "MESSAGES": extractMessageData(root, meta);  break;
            default:
                meta.rawScreenText =
                        collectAllText(root, new StringBuilder(), 0).toString().trim();
        }
        root.recycle();
        return meta;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // App categorisation
    // ─────────────────────────────────────────────────────────────────────────

    public static String categorize(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "OTHER";
        switch (pkg) {
            case "com.google.android.apps.messaging":
            case "com.samsung.android.messaging":
            case "com.android.mms":
            case "com.android.messaging":
            case "com.whatsapp":
            case "com.whatsapp.w4b":
            case "org.telegram.messenger":
            case "org.telegram.messenger.web":
            case "org.thoughtcrime.securesms":
            case "com.textra":
            case "com.pulse.truemessenger":
            case "com.p1.chompsms":
                return "MESSAGES";
            case "com.android.chrome":
            case "com.chrome.beta":
            case "com.chrome.dev":
            case "com.chrome.canary":
            case "org.mozilla.firefox":
            case "org.mozilla.firefox_beta":
            case "org.mozilla.focus":
            case "com.microsoft.emmx":
            case "com.brave.browser":
            case "com.opera.browser":
            case "com.opera.mini.native":
            case "com.sec.android.app.sbrowser":
            case "com.duckduckgo.mobile.android":
            case "com.vivaldi.browser":
            case "com.kiwibrowser.browser":
                return "BROWSER";
            case "com.google.android.gm":
            case "com.microsoft.office.outlook":
            case "com.yahoo.mobile.client.android.mail":
            case "com.samsung.android.email.provider":
                return "EMAIL";
            default:
                return "OTHER";
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Browser extraction
    // ─────────────────────────────────────────────────────────────────────────

    private void extractBrowserData(AccessibilityNodeInfo root, AppMetadata meta) {
        String[][] urlBarIds = {
                { "com.android.chrome",            "url_bar" },
                { "com.chrome.beta",               "url_bar" },
                { "com.chrome.dev",                "url_bar" },
                { "com.chrome.canary",             "url_bar" },
                { "com.brave.browser",             "url_bar" },
                { "com.microsoft.emmx",            "url_bar" },
                { "com.kiwibrowser.browser",       "url_bar" },
                { "com.vivaldi.browser",           "url_bar" },
                { "org.mozilla.firefox",           "mozac_browser_toolbar_url_view" },
                { "org.mozilla.firefox_beta",      "mozac_browser_toolbar_url_view" },
                { "org.mozilla.focus",             "mozac_browser_toolbar_url_view" },
                { "com.sec.android.app.sbrowser",  "location_bar_edit_text" },
                { "com.duckduckgo.mobile.android", "omnibarTextInput" },
                { "com.opera.browser",             "url_field" },
        };
        for (String[] pair : urlBarIds) {
            if (!meta.packageName.equals(pair[0])) continue;
            List<AccessibilityNodeInfo> nodes =
                    root.findAccessibilityNodeInfosByViewId(meta.packageName + ":id/" + pair[1]);
            if (nodes != null && !nodes.isEmpty()) {
                AccessibilityNodeInfo n = nodes.get(0);
                if (n.getText() != null) meta.browserUrl = n.getText().toString();
                if (n.getContentDescription() != null && meta.browserTitle.isEmpty())
                    meta.browserTitle = n.getContentDescription().toString();
                for (AccessibilityNodeInfo node : nodes) node.recycle();
                break;
            }
        }
        if (meta.browserUrl.isEmpty()) {
            String all = collectAllText(root, new StringBuilder(), 0).toString();
            for (String t : all.split("\\s+"))
                if (t.startsWith("http://") || t.startsWith("https://")) {
                    meta.browserUrl = t; break;
                }
            meta.rawScreenText = all.trim();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Message extraction
    // ─────────────────────────────────────────────────────────────────────────

    private void extractMessageData(AccessibilityNodeInfo root, AppMetadata meta) {
        switch (meta.packageName) {
            case "com.google.android.apps.messaging": extractGoogleMessages(root, meta); break;
            case "com.samsung.android.messaging":     extractSamsungMessages(root, meta); break;
            case "com.whatsapp":
            case "com.whatsapp.w4b":                  extractWhatsApp(root, meta); break;
            case "org.telegram.messenger":
            case "org.telegram.messenger.web":         extractTelegram(root, meta); break;
            case "org.thoughtcrime.securesms":         extractSignal(root, meta); break;
            default:                                    extractGenericMessages(root, meta);
        }
        if (meta.contactName.isEmpty() && meta.messages.isEmpty())
            meta.rawScreenText = collectAllText(root, new StringBuilder(), 0).toString().trim();
    }

    private void extractGoogleMessages(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"conversation_title","title","contact_name","toolbar_title","name"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        tryIds(root, p, new String[]{"conversation_phone_number","secondary_text","subtitle",
                        "phone_number","contact_number","header_sub_title"},
                t -> { if (meta.contactNumber.isEmpty()) meta.contactNumber = t; });
        for (String id : new String[]{"message_text","text_message_view","sms_body",
                "message_content","bubble_text","body"}) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(p+":id/"+id);
            if (nodes != null && !nodes.isEmpty()) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n.getText() != null && n.getText().toString().trim().length() > 0)
                        meta.messages.add(n.getText().toString().trim());
                    n.recycle();
                }
                if (!meta.messages.isEmpty()) break;
            }
        }
        if (meta.messages.isEmpty()) collectMsgNodes(root, meta);
    }

    private void extractSamsungMessages(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"contact_name","title","name_text_view"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        tryIds(root, p, new String[]{"phone_number","number","secondary"},
                t -> { if (meta.contactNumber.isEmpty()) meta.contactNumber = t; });
        for (String id : new String[]{"msg_txt","text","message_text"}) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(p+":id/"+id);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n.getText() != null && !n.getText().toString().isEmpty())
                        meta.messages.add(n.getText().toString());
                    n.recycle();
                }
                if (!meta.messages.isEmpty()) break;
            }
        }
        if (meta.messages.isEmpty()) collectMsgNodes(root, meta);
    }

    private void extractWhatsApp(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"conversation_contact_name","contact_name","toolbar_title"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        tryIds(root, p, new String[]{"subtitle","phone_number"},
                t -> { if (meta.contactNumber.isEmpty()) meta.contactNumber = t; });
        for (String id : new String[]{"message_text","caption_text"}) {
            List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(p+":id/"+id);
            if (nodes != null) {
                for (AccessibilityNodeInfo n : nodes) {
                    if (n.getText() != null && !n.getText().toString().isEmpty())
                        meta.messages.add(n.getText().toString());
                    n.recycle();
                }
            }
        }
        if (meta.messages.isEmpty()) collectMsgNodes(root, meta);
    }

    private void extractTelegram(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"name_text","title","chat_name"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        tryIds(root, p, new String[]{"phone","subtitle"},
                t -> { if (meta.contactNumber.isEmpty()) meta.contactNumber = t; });
        collectMsgNodes(root, meta);
    }

    private void extractSignal(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"conversation_title","contact_name"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        collectMsgNodes(root, meta);
    }

    private void extractGenericMessages(AccessibilityNodeInfo root, AppMetadata meta) {
        String p = meta.packageName;
        tryIds(root, p, new String[]{"title","contact_name","conversation_title","toolbar_title","name"},
                t -> { if (meta.contactName.isEmpty()) meta.contactName = t; });
        tryIds(root, p, new String[]{"subtitle","phone_number","number","secondary"},
                t -> { if (meta.contactNumber.isEmpty()) meta.contactNumber = t; });
        collectMsgNodes(root, meta);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Tree helpers
    // ─────────────────────────────────────────────────────────────────────────

    private interface Sink     { void accept(String t); }
    private interface NodeSink { void accept(AccessibilityNodeInfo n); }

    private void tryIds(AccessibilityNodeInfo root, String pkg, String[] ids, Sink sink) {
        for (String id : ids) {
            List<AccessibilityNodeInfo> nodes =
                    root.findAccessibilityNodeInfosByViewId(pkg + ":id/" + id);
            if (nodes != null && !nodes.isEmpty()) {
                AccessibilityNodeInfo n = nodes.get(0);
                String text = n.getText() != null ? n.getText().toString().trim() : "";
                if (text.isEmpty() && n.getContentDescription() != null)
                    text = n.getContentDescription().toString().trim();
                for (AccessibilityNodeInfo node : nodes) node.recycle();
                if (!text.isEmpty()) { sink.accept(text); return; }
            }
        }
    }

    private void collectMsgNodes(AccessibilityNodeInfo root, AppMetadata meta) {
        walkTree(root, n -> {
            String t = n.getText() != null ? n.getText().toString().trim() : "";
            if (t.length() > 2 && !t.matches("^[0-9]{1,2}:[0-9]{2}.*") && !t.matches("^[0-9]+$"))
                meta.messages.add(t);
        }, 0);
    }

    private void walkTree(AccessibilityNodeInfo n, NodeSink sink, int depth) {
        if (n == null || depth > 25) return;
        sink.accept(n);
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child != null) { walkTree(child, sink, depth + 1); child.recycle(); }
        }
    }

    private StringBuilder collectAllText(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 30) return sb;
        CharSequence txt  = n.getText();
        CharSequence desc = n.getContentDescription();
        if (txt  != null && txt.length()  > 0) sb.append(txt.toString().trim()).append("\n");
        else if (desc != null && desc.length() > 0) sb.append(desc.toString().trim()).append("\n");
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c != null) { collectAllText(c, sb, depth + 1); c.recycle(); }
        }
        return sb;
    }

    private String resolveAppName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "Unknown";
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            return getPackageManager().getApplicationLabel(ai).toString();
        } catch (PackageManager.NameNotFoundException e) { return pkg; }
    }
}