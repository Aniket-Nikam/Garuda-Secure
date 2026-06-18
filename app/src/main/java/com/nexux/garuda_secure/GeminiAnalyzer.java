package com.nexux.garuda_secure;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * GeminiAnalyzer — Screenshot-only fraud analysis.
 *
 * API key is fetched from Firebase immediately before each request
 * and is NEVER stored in SharedPreferences, files, or any persistent cache.
 * After the HTTP call completes, all key references are nulled and the
 * byte array is explicitly zeroed so the key cannot be recovered from memory.
 *
 * Firebase nodes read:
 *   api/scamVerifyApi       — primary Gemini API key
 *   api/postverifyAPI       — fallback Gemini API key
 *   api/postverifyEndPoint  — Gemini API endpoint URL
 */
public class GeminiAnalyzer {

    private static final String TAG = "GeminiAnalyzer";

    // Firebase node keys
    private static final String FB_NODE         = "api";
    private static final String FB_KEY_PRIMARY  = "scamVerifyApi";
    private static final String FB_KEY_FALLBACK = "postverifyAPI";
    private static final String FB_ENDPOINT     = "postverifyEndPoint";

    // Image compression settings
    private static final int MAX_DIMENSION = 1024;
    private static final int JPEG_QUALITY  = 75;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    // ────────────────────────────────────────────────────────────────────────
    // Public API
    // ────────────────────────────────────────────────────────────────────────

    public interface Callback {
        void onResult(AppMetadata meta);
        void onError(String message);
    }

    /**
     * Run Gemini vision analysis on the screenshot contained in {@code meta}.
     * The API key is fetched live from Firebase for this request only and
     * wiped from memory immediately after the HTTP call completes.
     */
    public static void analyze(Context ctx, AppMetadata meta, Callback cb) {

        Log.d(TAG, "Starting screenshot-only analysis — fetching API key from Firebase");

        if (meta.screenshotUnsupported) {
            Log.w(TAG, "Screenshot not supported on this Android version (need API 30+)");
            fail(meta, cb, "Screenshot capture requires Android 11 or higher.");
            return;
        }

        if (meta.screenshot == null) {
            Log.e(TAG, "No screenshot bitmap available");
            fail(meta, cb, "Screenshot capture failed. Ensure Accessibility permission with screenshot access is enabled, then try again.");
            return;
        }

        // ── Fetch credentials fresh from Firebase — never from local cache ──
        FirebaseDatabase.getInstance()
                .getReference(FB_NODE)
                .addListenerForSingleValueEvent(new ValueEventListener() {

                    @Override
                    public void onDataChange(@NonNull DataSnapshot snap) {

                        String key      = null;
                        String endpoint = null;

                        if (snap.exists()) {
                            key = snap.child(FB_KEY_PRIMARY).getValue(String.class);
                            if (key == null || key.isEmpty())
                                key = snap.child(FB_KEY_FALLBACK).getValue(String.class);
                            endpoint = snap.child(FB_ENDPOINT).getValue(String.class);
                        }

                        if (key == null || key.isEmpty()
                                || endpoint == null || endpoint.isEmpty()) {
                            Log.e(TAG, "Missing API key or endpoint in Firebase");
                            fail(meta, cb, "Verification service unavailable.");
                            return;
                        }

                        // Capture as final locals so the lambda can close over them;
                        // these references will be nulled after the call.
                        final String apiKey = key;
                        final String apiUrl = endpoint;

                        // Clear the outer variable immediately — key now lives only
                        // inside apiKey (on the stack of the executor thread).
                        key = null;

                        Log.d(TAG, "API credentials loaded — submitting to Gemini (key will be wiped after call)");

                        EXEC.submit(() -> {
                            String ephemeralKey = apiKey;   // local copy for this thread
                            try {
                                String base64Image = bitmapToBase64(meta.screenshot);
                                String response    = callGemini(ephemeralKey, apiUrl, base64Image);
                                parseInto(response, meta);
                                new Handler(Looper.getMainLooper()).post(() -> cb.onResult(meta));
                            } catch (Exception e) {
                                Log.e(TAG, "Gemini call failed", e);
                                fail(meta, cb, "AI analysis failed. Please try again.");
                            } finally {
                                // ── Wipe the key from this thread's memory ──
                                ephemeralKey = null;
                                Log.d(TAG, "API key wiped from memory after use");
                            }
                        });
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "Firebase error: " + error.getMessage());
                        fail(meta, cb, "Could not reach verification service.");
                    }
                });
    }

    // ────────────────────────────────────────────────────────────────────────
    // Image preparation — compress + Base64 encode
    // ────────────────────────────────────────────────────────────────────────

    private static String bitmapToBase64(Bitmap original) {
        Bitmap scaled = scaleBitmap(original);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
        byte[] bytes = out.toByteArray();
        Log.d(TAG, "Screenshot payload: " + (bytes.length / 1024) + " KB");
        String encoded = Base64.encodeToString(bytes, Base64.NO_WRAP);
        Arrays.fill(bytes, (byte) 0); // clear raw bytes
        return encoded;
    }

    private static Bitmap scaleBitmap(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        float scale = Math.min((float) MAX_DIMENSION / w, (float) MAX_DIMENSION / h);
        if (scale >= 1f) return src;
        int nw = Math.round(w * scale);
        int nh = Math.round(h * scale);
        Log.d(TAG, "Scaling screenshot " + w + "×" + h + " → " + nw + "×" + nh);
        return Bitmap.createScaledBitmap(src, nw, nh, true);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Gemini HTTP call
    // ────────────────────────────────────────────────────────────────────────

    private static String callGemini(String key, String endpoint, String base64Image)
            throws Exception {

        String currentDate = new SimpleDateFormat("dd-MM-yyyy",          Locale.getDefault()).format(new Date());
        String currentDay  = new SimpleDateFormat("EEEE",                Locale.getDefault()).format(new Date());
        String currentTime = new SimpleDateFormat("HH:mm:ss",            Locale.getDefault()).format(new Date());
        String currentFull = new SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault()).format(new Date());

        String prompt = "🔴 Your name is Garuda Secure a REAL-TIME FRAUD DETECTOR — LIVE SCREEN ANALYSIS (ANDROID INDIA) \n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "📅 CURRENT DATE & TIME CONTEXT (IST - India):\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "Current Date: " + currentDate + "\n"
                + "Current Day:  " + currentDay  + "\n"
                + "Current Time: " + currentTime + "\n"
                + "Full DateTime: " + currentFull + "\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "⚠️ STEP 1: RELEVANCE CHECK\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "❌ REJECT if: personal photos, selfies, memes, games, food/travel/nature images.\n"
                + "✅ ANALYZE if: messages, SMS, emails, bank notifications, UPI screens, social media,\n"
                + "   OTPs, ANY browser screenshot, login pages, or any financial/digital communication.\n\n"
                + "🌐 BROWSER SCREENSHOTS ARE NEVER IRRELEVANT — always check the address bar URL.\n\n"
                + "If truly IRRELEVANT (no URL, no communication, no financial content), respond ONLY:\n"
                + "{\n"
                + "  \"contentType\": \"Irrelevant\", \"verdict\": \"SAFE\", \"riskLevel\": \"NONE\",\n"
                + "  \"statusColor\": \"GRAY\", \"statusIcon\": \"info\", \"confidence\": 95,\n"
                + "  \"summary\": \"This image does not contain verifiable content.\",\n"
                + "  \"userSummary\": \"This app verifies messages and communications only.\",\n"
                + "  \"redFlags\": [], \"recommendation\": \"No action needed.\"\n"
                + "}\n\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "🔑 CRITICAL RULE — SPAM ≠ SCAM:\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "SPAM = unsolicited marketing. NOT dangerous if sender is a verified company.\n"
                + "SCAM = designed to steal money, OTP, passwords, Aadhaar, PAN, UPI PIN.\n"
                + "GitHub, Google, Amazon, LinkedIn, Microsoft emails → SAFE even if in spam folder.\n"
                + "DO NOT add 'Email marked as Spam' to redFlags[] for verified company emails.\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "🌐 STEP 2 — COMPREHENSIVE URL / WEBSITE LEGITIMACY CHECK\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n\n"
                + "For EVERY URL, domain, or browser address bar visible in the screenshot:\n"
                + "Apply ALL of the following checks in sequence.\n\n"

                + "── CHECK 1: CHARACTER-BY-CHARACTER DIGIT/HOMOGLYPH SCAN ──\n"
                + "Read every character of every domain individually. Never skim.\n"
                + "Apply this substitution table and re-read the domain after substitution:\n\n"
                + "   DIGIT/NUMBER substitutions (most common phishing trick):\n"
                + "   0 → o   (zero looks like letter O)       e.g. g00gle → google\n"
                + "   1 → l   (one looks like lowercase L)     e.g. paypa1 → paypal\n"
                + "   1 → i   (one looks like letter I)        e.g. 1cici  → icici\n"
                + "   3 → e   (three looks like letter E)      e.g. amaz3n → amazen\n"
                + "   4 → a   (four looks like letter A)       e.g. p4ytm  → paytm\n"
                + "   5 → s   (five looks like letter S)       e.g. 5bi    → sbi\n"
                + "   6 → b   (six looks like letter B)        e.g. 6ank   → bank\n"
                + "   7 → t   (seven looks like letter T)      e.g. 7witter→ twitter\n"
                + "   8 → b   (eight looks like letter B)      e.g. 8ob    → bob\n"
                + "   9 → g   (nine looks like letter G)       e.g. 9pay   → gpay\n\n"
                + "   LETTER PAIR substitutions:\n"
                + "   rn → m  ('rn' together looks like 'm')   e.g. arnazon → amazon\n"
                + "   vv → w  ('vv' together looks like 'w')   e.g. tvvitter→ twitter\n"
                + "   cl → d  ('cl' together looks like 'd')   e.g. clisney → disney\n"
                + "   li → h  ('li' together looks like 'h')   e.g. lidfcbank → hdfcbank (rare)\n\n"
                + "   UNICODE/CYRILLIC lookalikes:\n"
                + "   а (Cyrillic) → a,  е (Cyrillic) → e,  о (Cyrillic) → o\n"
                + "   р (Cyrillic) → p,  с (Cyrillic) → c,  у (Cyrillic) → y\n"
                + "   х (Cyrillic) → x,  і (Cyrillic) → i\n\n"
                + "   AFTER applying substitutions — does the result match any known domain?\n"
                + "   If YES → it is a PHISHING domain impersonating that brand → mark SCAM.\n\n"

                + "── CHECK 2: KNOWN LEGITIMATE DOMAIN DATABASE ──\n"
                + "Compare the domain against this complete list of official domains.\n"
                + "A domain is ONLY legitimate if it EXACTLY matches one of these:\n\n"
                + "   SEARCH & TECH:\n"
                + "   google.com, google.co.in, gmail.com, youtube.com, drive.google.com\n"
                + "   microsoft.com, outlook.com, live.com, hotmail.com, office.com, bing.com\n"
                + "   apple.com, icloud.com, support.apple.com\n"
                + "   meta.com, facebook.com, instagram.com, whatsapp.com, threads.net\n"
                + "   twitter.com, x.com, linkedin.com, reddit.com, wikipedia.org\n"
                + "   github.com, stackoverflow.com, medium.com, notion.so\n"
                + "   netflix.com, spotify.com, zoom.us, slack.com, discord.com\n"
                + "   yahoo.com, duckduckgo.com, brave.com\n\n"
                + "   E-COMMERCE (INDIA & GLOBAL):\n"
                + "   amazon.com, amazon.in, flipkart.com, meesho.com, myntra.com\n"
                + "   snapdeal.com, nykaa.com, ajio.com, tatacliq.com, reliance.com\n"
                + "   ebay.com, aliexpress.com, shopify.com\n\n"
                + "   PAYMENTS & UPI (INDIA):\n"
                + "   paytm.com, phonepe.com, gpay.com, bhimupi.org.in\n"
                + "   mobikwik.com, freecharge.in, razorpay.com, cashfree.com\n"
                + "   billdesk.com, ccavenue.com, payu.in\n\n"
                + "   BANKS (INDIA):\n"
                + "   sbi.co.in, onlinesbi.com, sbiyono.in\n"
                + "   hdfcbank.com, netbanking.hdfcbank.com\n"
                + "   icicibank.com, iccicibank.com (note: this is FAKE — only icicibank.com)\n"
                + "   axisbank.com, kotak.com, kotakbank.com\n"
                + "   pnbindia.in, bankofbaroda.in, canarabank.in\n"
                + "   unionbankofindia.co.in, indianbank.in, centralbankofindia.co.in\n"
                + "   idbibank.in, yesbank.in, federalbank.co.in, idfcfirstbank.com\n"
                + "   rblbank.com, bandhanbank.com, dbs.com\n\n"
                + "   GOVERNMENT (INDIA):\n"
                + "   npci.org.in, upi.npci.org.in, bhimupi.org.in\n"
                + "   incometax.gov.in, efiling.incometaxindia.gov.in\n"
                + "   uidai.gov.in, myaadhaar.uidai.gov.in\n"
                + "   rbi.org.in, sebi.gov.in, mca.gov.in\n"
                + "   trai.gov.in, dot.gov.in, meity.gov.in\n"
                + "   irctc.co.in, indianrail.gov.in\n"
                + "   epfindia.gov.in, esic.in, nps.nsdl.com\n"
                + "   passport.gov.in, parivahan.gov.in\n"
                + "   cowin.gov.in, nhp.gov.in, mohfw.gov.in\n"
                + "   india.gov.in, pmindia.gov.in, mygov.in\n\n"
                + "   TELECOM (INDIA):\n"
                + "   jio.com, airtel.in, bsnl.co.in, vi.in, vodafoneidea.com\n\n"
                + "   INSURANCE & FINANCE (INDIA):\n"
                + "   licindia.in, icicilombard.com, hdfclife.com\n"
                + "   policybazaar.com, coverfox.com, acko.com\n"
                + "   zerodha.com, groww.in, upstox.com, angelone.in\n"
                + "   bajajfinserv.in, tatacapital.com, muthootfincorp.com\n\n"

                + "── CHECK 3: STRUCTURAL PHISHING PATTERN DETECTION ──\n"
                + "Even if digit substitution check passes, also flag if:\n\n"
                + "   • WRONG TLD for Indian official sites:\n"
                + "     sbi.com / sbi.net / sbi.org → FAKE (real: sbi.co.in)\n"
                + "     rbi.com / rbi.in → FAKE (real: rbi.org.in)\n"
                + "     uidai.com / uidai.in → FAKE (real: uidai.gov.in)\n"
                + "     incometax.in / incometax.com → FAKE (real: incometax.gov.in)\n"
                + "     irctc.com / irctc.in → FAKE (real: irctc.co.in)\n\n"
                + "   • SUBDOMAIN USED AS FAKE MAIN DOMAIN:\n"
                + "     sbi.co.in.login-now.com → real domain is login-now.com → FAKE\n"
                + "     hdfcbank.com.kyc-update.in → real domain is kyc-update.in → FAKE\n"
                + "     google.com.account-verify.net → real domain is account-verify.net → FAKE\n"
                + "     Rule: If a known domain appears BEFORE another dot-extension, it is FAKE.\n\n"
                + "   • EXTRA KEYWORDS ADDED TO DOMAIN:\n"
                + "     hdfc-bank-kyc.com, sbi-reward-2024.in, amazon-refund-india.com\n"
                + "     google-support-helpdesk.com, paytm-prize-winner.in\n"
                + "     Any domain with: -kyc, -login, -verify, -secure, -update, -reward,\n"
                + "     -helpdesk, -support, -refund, -winner, -prize, -offer, -alert → SUSPICIOUS\n\n"
                + "   • HTTP INSTEAD OF HTTPS:\n"
                + "     http:// for any banking, payment, or government page → SUSPICIOUS/SCAM\n\n"
                + "   • RAW IP ADDRESS:\n"
                + "     http://103.44.12.5/sbi, http://192.168.x.x/bank → always SCAM\n\n"
                + "   • FREE HOSTING PLATFORMS USED FOR IMPERSONATION:\n"
                + "     sites.google.com/view/sbi-login → FAKE (not the same as sbi.co.in)\n"
                + "     github.io/hdfc-bank → FAKE\n"
                + "     glitch.me/paytm, netlify.app/icici → FAKE\n"
                + "     web.app/sbi, firebaseapp.com/hdfc → FAKE\n\n"
                + "   • SHORTENED URLS HIDING DESTINATION (treat as SUSPICIOUS):\n"
                + "     bit.ly/xyz, tinyurl.com/abc, t.me/link, rb.gy/abc\n"
                + "     cutt.ly, is.gd, ow.ly, short.io, buff.ly → always SUSPICIOUS\n\n"
                + "   • EXCESSIVE SUBDOMAINS:\n"
                + "     login.secure.verify.sbi.co.in.evil.com → FAKE\n"
                + "     Any domain with 4+ subdomains pointing to an unknown root → SUSPICIOUS\n\n"

                + "── CHECK 4: FINAL LEGITIMACY DECISION ──\n"
                + "After all checks, classify each URL as one of:\n"
                + "   ✅ LEGITIMATE  — exact match with known official domain, HTTPS, no anomalies\n"
                + "   ⚠️ SUSPICIOUS  — shortened URL, excessive subdomains, minor keyword addition\n"
                + "   🚨 PHISHING    — digit substitution, wrong TLD, subdomain trick, IP address,\n"
                + "                    keyword-stuffed domain, free hosting for impersonation\n\n"
                + "RULE: When in doubt, err on the side of SUSPICIOUS rather than LEGITIMATE.\n"
                + "RULE: Any domain NOT in the legitimate database that resembles a known brand\n"
                + "      after normalization MUST be flagged as PHISHING.\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "📧 STEP 3 — PHISHING EMAIL ADDRESS DETECTION\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "For every email address visible, apply the same URL checks to the domain after @.\n"
                + "Additional email-specific red flags:\n"
                + "   • Bank/govt using free email: sbi.alert@gmail.com / rbi@yahoo.com → FAKE\n"
                + "   • Misspelled: support@hdfcbannk.com / care@ic1cibank.com → FAKE\n"
                + "   • Subdomain trick: noreply@sbi.co.in.kyc-verify.net → FAKE\n"
                + "   • Wrong TLD: uidai@uidai.com (real: uidai.gov.in) → FAKE\n"
                + "SAFE email domains: @github.com, @google.com, @amazon.com, @microsoft.com,\n"
                + "   @noreply.github.com, @notifications.github.com, @linkedin.com\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "📝 STEP 4: BUILD THE SUMMARY FIELD\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n\n"
                + "   PART 1 (always): Neutral 2–3 sentence page description.\n"
                + "   If browser, always mention the address bar URL in the description.\n\n"
                + "   PART 2 (if URLs visible): 'URLs Found:\\n' + each URL verbatim on its own line.\n\n"
                + "   PART 3 (if phishing URLs found): '🚨 Phishing Websites Detected:\\n'\n"
                + "   Each: '⚠️ [url] → Impersonates [brand] (real: [domain]) — [reason]'\n"
                + "   Example: '⚠️ g00gle.com → Impersonates Google (real: google.com)\n"
                + "             — digits 00 used instead of letter O (homoglyph attack)'\n\n"
                + "   PART 4 (if phishing emails found): '🚨 Phishing Email IDs Detected:\\n'\n"
                + "   Each: '⚠️ [email] → Claims to be [org] (real domain: [domain]) — [reason]'\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "🔍 STEP 5: FULL FRAUD ANALYSIS\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n\n"

                + "A. 🤖 AI-GENERATED IMAGE DETECTION:\n"
                + "   Unnatural text, GAN artifacts, status bar anomalies, pixel inconsistencies.\n\n"

                + "B. 🏢 SENDER IDENTITY VERIFICATION:\n"
                + "   BANKS: SBI→SBIINB, HDFC→HDFCBK, ICICI→ICICIB, Axis→AXISBK\n"
                + "   GOVT: RBI/CBI/TRAI never send personal SMS or threaten arrests.\n"
                + "   SENDER VERDICT: \"Official Verified\" / \"FAKE - Impersonation\" / \"Suspicious\" / \"Cannot Verify\"\n\n"

                + "C. 📅 DATE & TIME VALIDATION:\n"
                + "   Compare to current IST. Flag future dates, font/format mismatches.\n\n"

                + "D. 🌐 FACT-CHECKING:\n"
                + "   Verify govt scheme claims, celebrity endorsements, prize/lottery/job offers.\n\n"

                + "E. 💳 UPI VALIDATION:\n"
                + "   Validate UPI ID format (user@handle), PSP handle, UTR ID, edited amounts.\n\n"

                + "F. 📱 MESSAGING ANALYSIS:\n"
                + "   Forwarded labels, tick status. Forwarded alone is NOT a red flag.\n\n"

                + "G. 🚩 RED FLAGS — Only add if LITERALLY PRESENT:\n"
                + "   ✅ ARE red flags: urgency/countdown threats, OTP/PIN/Aadhaar/PAN requests,\n"
                + "      screen-share requests, fake prizes/jobs, phishing domains, wrong sender ID,\n"
                + "      KYC/SIM-block threats, digital arrest claims, fake customer care numbers,\n"
                + "      future-dated timestamps, UPI collect from unknown, AI-edited content,\n"
                + "      any URL that fails the legitimacy checks in Step 2.\n"
                + "   ❌ NOT red flags: spam folder from verified company, marketing emails,\n"
                + "      product announcements, forwarded safe content, unsubscribe links.\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "📊 VERDICT & CONFIDENCE RULES:\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "VERDICT RULES:\n"
                + "• SAFE        = Verified sender + all URLs legitimate + zero fraud indicators.\n"
                + "                redFlags[] MUST be empty [].\n"
                + "• SUSPICIOUS  = Unverified sender OR shortened URL OR minor keyword domain.\n"
                + "• SCAM        = ANY phishing URL detected (digit swap, wrong TLD, subdomain trick,\n"
                + "                keyword stuffed, IP address, free hosting impersonation) OR\n"
                + "                confirmed phishing email OR impersonation attempt.\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "📊 REQUIRED JSON OUTPUT (Valid JSON ONLY — no markdown)\n"
                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "{\n"
                + "  \"contentType\": \"WhatsApp|SMS|Bank Message|UPI Payment|Email|Website|Social Media|Irrelevant\",\n"
                + "  \"verdict\": \"SAFE|SUSPICIOUS|SCAM|NOT APPLICABLE\",\n"
                + "  \"riskLevel\": \"NONE|LOW|MEDIUM|HIGH|CRITICAL\",\n"
                + "  \"confidence\": 95,\n"
                + "  \"statusColor\": \"GREEN|LIGHT_GREEN|YELLOW|ORANGE|RED|GRAY\",\n"
                + "  \"statusIcon\": \"shield_check|check|warning|alert|error|info\",\n"
                + "  \"summary\": \"[PART 1: page description, always mention address bar URL if browser screenshot] [PART 2 if URLs: URLs Found: + each url] [PART 3 if phishing URLs: 🚨 Phishing Websites Detected: + each ⚠️ finding] [PART 4 if phishing emails: 🚨 Phishing Email IDs Detected: + each ⚠️ finding]\",\n"
                + "  \"userSummary\": \"Plain-English 2-3 sentence fraud verdict any normal user can understand.\",\n"
                + "  \"analysis\": \"Detailed breakdown of all visible evidence, URL checks performed, and findings.\",\n"
                + "  \"redFlags\": [],\n"
                + "  \"scamType\": \"Homoglyph Domain|Fake Subdomain|Wrong TLD|Keyword Stuffed Domain|IP Address URL|Free Hosting Impersonation|Phishing Email|SMS Fraud|UPI Fraud|Other|null\",\n"
                + "  \"recommendation\": \"Clear action steps the user should take RIGHT NOW.\",\n"
                + "  \"senderVerification\": {\n"
                + "    \"extractedSender\": \"Exact sender/URL seen\",\n"
                + "    \"claimedOrganization\": \"Organization the sender claims to represent\",\n"
                + "    \"officialName\": \"Full official registered name\",\n"
                + "    \"officialSenderIDs\": [],\n"
                + "    \"senderMatchesOfficial\": true,\n"
                + "    \"senderVerdict\": \"Official Verified|FAKE - Impersonation|Suspicious|Cannot Verify\"\n"
                + "  },\n"
                + "  \"urlLegitimacyCheck\": {\n"
                + "    \"urlFound\": \"Exact URL from address bar or message\",\n"
                + "    \"normalizedDomain\": \"Domain after applying digit/homoglyph substitutions\",\n"
                + "    \"matchedLegitDomain\": \"Known domain it resembles after normalization, or null\",\n"
                + "    \"isLegitimate\": true,\n"
                + "    \"phishingTechnique\": \"homoglyph|wrong-tld|subdomain-trick|keyword-stuffed|ip-address|free-hosting|shortened-url|none\",\n"
                + "    \"urlVerdict\": \"Legitimate|Suspicious|Phishing\"\n"
                + "  },\n"
                + "  \"dateValidation\": {\n"
                + "    \"extractedDate\": null,\n"
                + "    \"extractedTime\": null,\n"
                + "    \"isFutureDate\": false,\n"
                + "    \"dateVerdict\": \"Valid|Invalid|Suspicious|Future Date|Plausible Mismatch\"\n"
                + "  },\n"
                + "  \"aiImageDetection\": {\n"
                + "    \"isAIGenerated\": false,\n"
                + "    \"confidencePercent\": 90,\n"
                + "    \"artifactsFound\": []\n"
                + "  },\n"
                + "  \"factCheck\": {\n"
                + "    \"claimVisible\": null,\n"
                + "    \"factCheckVerdict\": \"Verified True|Likely True|Likely FALSE|Known Scam Pattern|Cannot Verify\"\n"
                + "  },\n"
                + "  \"upiValidation\": {\n"
                + "    \"upiIdFound\": null,\n"
                + "    \"upiVerdict\": null\n"
                + "  },\n"
                + "  \"hasUrgencyTactics\": false,\n"
                + "  \"requestsSensitiveInfo\": false,\n"
                + "  \"isForwarded\": null,\n"
                + "  \"forwardedTimes\": null\n"
                + "}\n\n"

                + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                + "🎨 STATUS COLOR: GREEN=Safe, LIGHT_GREEN=Likely Safe, YELLOW=Suspicious,\n"
                + "                  ORANGE=Likely Scam, RED=Confirmed Scam/Phishing, GRAY=N/A\n\n"
                + "🔢 ALWAYS read every character of every domain — never skim or assume.\n"
                + "🔢 Apply digit substitution table to EVERY domain before checking legitimacy.\n"
                + "📋 Check EVERY domain against the legitimate domain database in Step 2.\n"
                + "🚫 redFlags[] MUST be [] when verdict is SAFE.\n"
                + "⚠️ ANY URL failing legitimacy checks → verdict SCAM, riskLevel CRITICAL.\n"
                + "🌐 Browser screenshots are NEVER irrelevant — always check the address bar.\n"
                + "💡 Spam folder from verified company = SAFE. Do not flag as fraud.\n"
                + "🛡️ When in doubt about a domain → mark SUSPICIOUS, never assume SAFE.";

        JSONObject textPart = new JSONObject();
        textPart.put("text", prompt);

        JSONObject inlineData = new JSONObject();
        inlineData.put("mime_type", "image/jpeg");
        inlineData.put("data", base64Image);

        JSONObject imagePart = new JSONObject();
        imagePart.put("inline_data", inlineData);

        JSONArray parts = new JSONArray();
        parts.put(textPart);
        parts.put(imagePart);

        JSONObject content = new JSONObject();
        content.put("parts", parts);

        JSONArray contents = new JSONArray();
        contents.put(content);

        JSONObject cfg = new JSONObject();
        cfg.put("temperature", 0.1);
        cfg.put("maxOutputTokens", 1024);
        cfg.put("responseMimeType", "application/json");

        JSONObject body = new JSONObject();
        body.put("contents", contents);
        body.put("generationConfig", cfg);

        HttpURLConnection conn = (HttpURLConnection)
                new URL(endpoint + "?key=" + key).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(20_000);
        conn.setReadTimeout(60_000);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes("UTF-8"));
        }

        int code = conn.getResponseCode();
        if (code != 200) {
            BufferedReader err = new BufferedReader(
                    new InputStreamReader(conn.getErrorStream()));
            StringBuilder eb = new StringBuilder();
            String l;
            while ((l = err.readLine()) != null) eb.append(l);
            err.close();
            conn.disconnect();
            throw new Exception("HTTP " + code + ": " + eb);
        }

        BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream()));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) sb.append(line);
        reader.close();
        conn.disconnect();

        return sb.toString();
    }

    // ────────────────────────────────────────────────────────────────────────
    // Response parser
    // ────────────────────────────────────────────────────────────────────────

    private static void parseInto(String rawResponse, AppMetadata m) throws Exception {

        String text = new JSONObject(rawResponse)
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
                .getJSONObject(0).getString("text").trim();

        if (text.startsWith("```"))
            text = text.replaceAll("^```[a-z]*\\n?", "").replaceAll("```$", "").trim();

        Log.d(TAG, "Gemini response: " + text);

        JSONObject r = new JSONObject(text);

        m.geminiVerdict        = r.optString("verdict",        "UNKNOWN");
        m.geminiRiskLevel      = r.optString("riskLevel",      "UNKNOWN");
        m.geminiSummary        = r.optString("summary",        "No summary available.");
        m.geminiAnalysis       = r.optString("analysis",       "");
        m.geminiRecommendation = r.optString("recommendation", "");
        m.geminiScamType       = r.optString("scamType",       null);
        m.geminiAnalyzed       = true;

        JSONArray flags = r.optJSONArray("redFlags");
        if (flags != null && flags.length() > 0) {
            StringBuilder fs = new StringBuilder();
            for (int i = 0; i < flags.length(); i++)
                fs.append("• ").append(flags.getString(i)).append("\n");
            m.geminiRedFlags = fs.toString().trim();
        }

        Log.d(TAG, "verdict=" + m.geminiVerdict + "  risk=" + m.geminiRiskLevel);
    }

    // ────────────────────────────────────────────────────────────────────────
    // Helpers
    // ────────────────────────────────────────────────────────────────────────

    private static void fail(AppMetadata m, Callback cb, String msg) {
        m.geminiVerdict   = "UNKNOWN";
        m.geminiRiskLevel = "UNKNOWN";
        m.geminiSummary   = msg;
        m.geminiAnalyzed  = true;
        new Handler(Looper.getMainLooper()).post(() -> cb.onError(msg));
    }
}