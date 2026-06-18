package com.nexux.garuda_secure;

import android.graphics.Bitmap;

/**
 * ScreenshotHolder — singleton in-memory store for the captured screenshot.
 *
 * WHY THIS EXISTS:
 * AppMetadata is passed between GarudaQuickTileService → VerificationResultActivity
 * via Intent.putExtra(Serializable). The screenshot Bitmap field is marked
 * `transient` (correctly, since Bitmaps can't be serialised), so it is always
 * null after deserialisation on the receiving end.
 *
 * Instead of trying to pass the Bitmap through the Intent, we park it here
 * right after capture and retrieve it in VerificationResultActivity before
 * calling GeminiAnalyzer. clear() is called once the bitmap has been consumed
 * so we don't leak memory.
 */
public final class ScreenshotHolder {

    private static volatile Bitmap sPending = null;

    private ScreenshotHolder() {}

    /** Store the bitmap immediately after takeScreenshot() succeeds. */
    public static void set(Bitmap bmp) {
        // Recycle any previously unclaimed bitmap to avoid leaks
        Bitmap old = sPending;
        sPending = bmp;
        if (old != null && !old.isRecycled()) old.recycle();
    }

    /**
     * Retrieve and clear the stored bitmap.
     * Returns null if no screenshot is waiting.
     */
    public static Bitmap getAndClear() {
        Bitmap bmp = sPending;
        sPending = null;
        return bmp;
    }

    /** Discard any stored bitmap without using it (e.g. on error paths). */
    public static void clear() {
        Bitmap old = sPending;
        sPending = null;
        if (old != null && !old.isRecycled()) old.recycle();
    }
}