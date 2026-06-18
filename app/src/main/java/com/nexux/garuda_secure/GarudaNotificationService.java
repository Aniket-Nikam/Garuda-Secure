package com.nexux.garuda_secure;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GarudaNotificationService extends NotificationListenerService {

    private static final String TAG        = "GarudaNotifSvc";
    private static final String PREFS_NAME = "GarudaPrefs";
    private static final String CHANNEL_ID = "garuda_protect_alerts";
    private static final boolean DEBUG_FORCE_NOTIFY = false;

    private static final AtomicInteger NOTIF_ID = new AtomicInteger(1000);

    // ── Firebase API credentials ───────────────────────────────────────────────
    // Gemini 2.5 Flash Lite — used to assess URL authenticity via AI
    private static final String GEMINI_API_KEY      = "AIzaSyB5kxW1uCaejg_hORUPn0UwcMmmUl-tK6Q";
    private static final String GEMINI_ENDPOINT     = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent";

    // Whois / domain lookup — used to check domain registration age & registrar
    private static final String WHOIS_API_KEY       = "22425e58ddcfb79600191c78879e539c0fc60360bb94111fc4883db15109d479";
    private static final String WHOIS_ENDPOINT      = "https://www.whoisxmlapi.com/whoisserver/WhoisService";

    // Background thread pool for async API calls
    private final ExecutorService executor = Executors.newCachedThreadPool();

    // ── Intent extras ─────────────────────────────────────────────────────────
    public static final String EXTRA_THREAT_CATEGORY = "threat_category";
    public static final String EXTRA_THREAT_REASON   = "threat_reason";
    public static final String EXTRA_MSG_SENDER      = "msg_sender";
    public static final String EXTRA_MSG_BODY        = "msg_body";
    public static final String EXTRA_THREAT_SCORE    = "threat_score";
    public static final String EXTRA_DETECTED_URL    = "detected_url";

    public static final String CATEGORY_PHISHING   = "PHISHING";
    public static final String CATEGORY_SPAM       = "SPAM";
    public static final String CATEGORY_SUSPICIOUS = "SUSPICIOUS";

    // ════════════════════════════════════════════════════════════════════
    //  URL SHORTENERS
    // ════════════════════════════════════════════════════════════════════
    private static final Set<String> URL_SHORTENERS = new HashSet<>(Arrays.asList(
            "bit.ly", "tinyurl.com", "goo.gl", "ow.ly", "t.co", "is.gd",
            "buff.ly", "adf.ly", "bit.do", "short.io", "cutt.ly", "rebrand.ly",
            "tiny.cc", "rb.gy", "shorturl.at", "clck.ru", "s.id", "v.gd",
            "tiny.one", "hyperurl.co", "snip.ly", "lnkd.in", "wa.me",
            "youtu.be", "amzn.to", "fb.me", "ift.tt", "dlvr.it", "trib.al",
            "tr.im", "cli.gs", "su.pr", "ff.im", "twurl.nl", "budurl.com",
            "ping.fm", "post.ly", "just.as", "bkite.com", "snipr.com",
            "u.to", "url4.eu", "go2.me", "2.gp", "x.co"
    ));

    // ════════════════════════════════════════════════════════════════════
    //  URL EXTRACTION — catches https://, www., bit.ly/xxx, bare domains
    // ════════════════════════════════════════════════════════════════════
    public static String extractFirstUrl(String body) {
        if (body == null) return null;

        Pattern fullUrl = Pattern.compile(
                "https?://[\\w\\-]+(\\.[\\w\\-]+)+(/[^\\s]*)?",
                Pattern.CASE_INSENSITIVE);
        Matcher m = fullUrl.matcher(body);
        if (m.find()) return m.group();

        Pattern wwwUrl = Pattern.compile(
                "www\\.[\\w\\-]+(\\.[\\w\\-]+)+(/[^\\s]*)?",
                Pattern.CASE_INSENSITIVE);
        m = wwwUrl.matcher(body);
        if (m.find()) return "https://" + m.group();

        // Known shorteners without scheme (bit.ly/xxx)
        StringBuilder sb = new StringBuilder("(?:^|[\\s\\(\\[<])((?:");
        boolean first = true;
        for (String s : URL_SHORTENERS) {
            if (!first) sb.append("|");
            sb.append(Pattern.quote(s));
            first = false;
        }
        sb.append(")(/[^\\s]*)?)");
        Pattern shortener = Pattern.compile(sb.toString(), Pattern.CASE_INSENSITIVE);
        m = shortener.matcher(body);
        if (m.find()) return "https://" + m.group(1);

        // Bare domain.tld/path
        Pattern bareDomain = Pattern.compile(
                "(?:^|[\\s\\(\\[<])([\\w\\-]{2,}\\.[a-z]{2,6}(/[^\\s]*)?)",
                Pattern.CASE_INSENSITIVE);
        m = bareDomain.matcher(body);
        if (m.find()) {
            String candidate = m.group(1);
            if (candidate.length() > 6 && !candidate.matches("[a-z]{1,3}\\.[a-z]{1,3}")) {
                return "https://" + candidate;
            }
        }
        return null;
    }

    // ════════════════════════════════════════════════════════════════════
    //  GEMINI URL AUTHENTICITY CHECK
    //  Called async after initial classification — enhances the reason
    //  string with AI verdict and re-notifies if the verdict changes.
    // ════════════════════════════════════════════════════════════════════

    /**
     * Sends the URL to Gemini 2.5 Flash Lite with a strict security prompt.
     * Returns a one-line verdict string, or null on failure.
     */
    private String verifyUrlWithGemini(String urlToCheck, String smsSender, String smsBody) {
        try {
            // Build prompt — ask for structured JSON so we can parse reliably
            String prompt = "You are a cybersecurity expert analyzing a URL extracted from an SMS message.\n\n"
                    + "SMS Sender: " + smsSender + "\n"
                    + "SMS Body: " + smsBody + "\n"
                    + "Extracted URL: " + urlToCheck + "\n\n"
                    + "Analyze this URL for phishing, scam, or malicious intent. "
                    + "Respond ONLY with a JSON object in this exact format (no markdown, no extra text):\n"
                    + "{\n"
                    + "  \"verdict\": \"SAFE\" | \"SUSPICIOUS\" | \"PHISHING\" | \"SCAM\",\n"
                    + "  \"confidence\": 0-100,\n"
                    + "  \"reason\": \"one sentence explanation\",\n"
                    + "  \"domain_age_risk\": true | false,\n"
                    + "  \"brand_impersonation\": true | false\n"
                    + "}";

            // Build Gemini request body
            JSONObject part    = new JSONObject().put("text", prompt);
            JSONObject content = new JSONObject().put("parts", new JSONArray().put(part));
            JSONObject body    = new JSONObject().put("contents", new JSONArray().put(content));

            // POST to Gemini
            URL url = new URL(GEMINI_ENDPOINT + "?key=" + GEMINI_API_KEY);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(15_000);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes("UTF-8"));
            }

            int status = conn.getResponseCode();
            if (status != 200) {
                Log.w(TAG, "Gemini returned HTTP " + status);
                return null;
            }

            StringBuilder response = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) response.append(line);
            }

            // Parse Gemini response envelope
            JSONObject resp = new JSONObject(response.toString());
            String text = resp
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .trim();

            // Strip markdown code fences if present
            text = text.replaceAll("(?s)```json\\s*", "").replaceAll("```", "").trim();

            JSONObject verdict = new JSONObject(text);
            String v          = verdict.optString("verdict", "UNKNOWN");
            int confidence    = verdict.optInt("confidence", 0);
            String reason     = verdict.optString("reason", "");
            boolean brandImp  = verdict.optBoolean("brand_impersonation", false);

            Log.d(TAG, "Gemini verdict=" + v + " conf=" + confidence + " url=" + urlToCheck);

            return "[AI Analysis] Verdict: " + v + " (" + confidence + "% confidence)\n"
                    + reason
                    + (brandImp ? "\n⚠ Brand impersonation detected." : "");

        } catch (Exception e) {
            Log.e(TAG, "Gemini API error: " + e.getMessage());
            return null;
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  WHOIS DOMAIN AGE CHECK
    //  Checks domain registration date — newly registered domains are
    //  a strong phishing signal.
    // ════════════════════════════════════════════════════════════════════

    /**
     * Returns domain age in days, or -1 on failure / not found.
     */
    private int getDomainAgeDays(String urlString) {
        try {
            // Extract hostname from URL
            String host = urlString
                    .replaceFirst("https?://", "")
                    .replaceFirst("^www\\.", "")
                    .split("/")[0]
                    .split("\\?")[0];

            String apiUrl = WHOIS_ENDPOINT
                    + "?apiKey=" + WHOIS_API_KEY
                    + "&domainName=" + host
                    + "&outputFormat=JSON";

            URL url = new URL(apiUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(10_000);

            if (conn.getResponseCode() != 200) return -1;

            StringBuilder response = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) response.append(line);
            }

            JSONObject json = new JSONObject(response.toString());
            JSONObject whois = json.optJSONObject("WhoisRecord");
            if (whois == null) return -1;

            String createdDate = whois.optString("createdDate", "");
            if (createdDate.isEmpty()) return -1;

            // Parse ISO date: 2024-11-01T...
            java.text.SimpleDateFormat sdf =
                    new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            java.util.Date created = sdf.parse(createdDate.substring(0, 10));
            if (created == null) return -1;

            long diffMs = System.currentTimeMillis() - created.getTime();
            return (int) (diffMs / (1000L * 60 * 60 * 24));

        } catch (Exception e) {
            Log.e(TAG, "Whois error: " + e.getMessage());
            return -1;
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  COMBINED URL AUTHENTICITY VERIFICATION
    //  Runs Gemini + Whois in parallel, merges results, then updates
    //  the notification with enhanced findings.
    // ════════════════════════════════════════════════════════════════════

    private void verifyUrlAuthenticity(final String detectedUrl,
                                       final String sender,
                                       final String smsBody,
                                       final ThreatResult initialThreat) {
        executor.execute(() -> {
            Log.d(TAG, "Starting URL authenticity check for: " + detectedUrl);

            // ── Run Gemini AI analysis ────────────────────────────────
            String geminiVerdict = verifyUrlWithGemini(detectedUrl, sender, smsBody);

            // ── Run Whois domain age check ────────────────────────────
            int domainAgeDays = getDomainAgeDays(detectedUrl);
            String whoisNote = "";
            int scoreBoost = 0;

            if (domainAgeDays >= 0 && domainAgeDays < 30) {
                whoisNote = "⚠ Domain registered only " + domainAgeDays
                        + " day(s) ago — very new domains are a major phishing signal.";
                scoreBoost = 20;
            } else if (domainAgeDays >= 30 && domainAgeDays < 180) {
                whoisNote = "Domain registered " + domainAgeDays + " days ago (relatively new).";
                scoreBoost = 8;
            } else if (domainAgeDays >= 180) {
                whoisNote = "Domain age: " + domainAgeDays + " days (established).";
            }

            // ── Build enhanced reason ─────────────────────────────────
            StringBuilder enhancedReason = new StringBuilder(initialThreat.reason);
            enhancedReason.append("\n\n━━ URL Authenticity Check ━━\n");
            enhancedReason.append("🔗 URL: ").append(detectedUrl).append("\n");

            if (geminiVerdict != null) {
                enhancedReason.append("\n").append(geminiVerdict);
            } else {
                enhancedReason.append("\n[AI Analysis] Could not reach verification service.");
            }

            if (!whoisNote.isEmpty()) {
                enhancedReason.append("\n\n📋 Domain Info: ").append(whoisNote);
            }

            // Bump score if domain is very new
            int finalScore = Math.min(100, initialThreat.score + scoreBoost);

            // ── Re-notify with enhanced result ────────────────────────
            ThreatResult enhanced = new ThreatResult(
                    initialThreat.category,
                    enhancedReason.toString(),
                    finalScore);

            Log.d(TAG, "URL verification complete — posting enhanced notification");
            showFallbackNotification(sender, smsBody, enhanced, detectedUrl);
        });
    }

    // ════════════════════════════════════════════════════════════════════
    //  SMS PACKAGE ALLOWLIST
    // ════════════════════════════════════════════════════════════════════
    private static final Set<String> SMS_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.mms", "com.android.messaging",
            "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.android.mms.ui", "com.xiaomi.smsmms", "com.coloros.mms",
            "com.vivo.mms", "com.oneplus.mms", "com.realme.mms",
            "com.motorola.messaging", "com.huawei.mms", "com.lge.message",
            "com.sonyericsson.conversations", "com.htc.sense.mms",
            "com.android.phone", "com.android.sms", "com.textra",
            "com.handcent.nextsms", "com.chomp.sms", "com.p1.chompsms",
            "com.qksms", "com.concentriclivers.mms", "com.evolent.messaging",
            "com.truecaller", "com.bsb.hike"
    ));

    private static boolean isSmsMmsPackage(String pkg) {
        if (SMS_PACKAGES.contains(pkg)) return true;
        String lower = pkg.toLowerCase();
        return lower.contains("mms") || lower.contains(".sms")
                || lower.contains("message") || lower.contains("messaging");
    }

    // ════════════════════════════════════════════════════════════════════
    //  HOMOGLYPH MAP
    // ════════════════════════════════════════════════════════════════════
    private static final Map<Character, Character> GLYPH = new HashMap<Character, Character>() {{
        put('0','o'); put('1','l'); put('3','e'); put('4','a');
        put('5','s'); put('6','g'); put('7','t'); put('8','b'); put('9','g');
        put('а','a'); put('е','e'); put('о','o'); put('р','p');
        put('с','c'); put('у','y'); put('х','x'); put('і','i');
        put('@','a'); put('$','s'); put('|','i'); put('!','i');
        put('á','a'); put('à','a'); put('â','a'); put('ä','a');
        put('é','e'); put('è','e'); put('ê','e');
        put('í','i'); put('ì','i'); put('î','i');
        put('ó','o'); put('ò','o'); put('ô','o'); put('ö','o');
        put('ú','u'); put('ù','u'); put('û','u'); put('ü','u');
    }};

    // ════════════════════════════════════════════════════════════════════
    //  TRUSTED BRANDS
    // ════════════════════════════════════════════════════════════════════
    private static final Set<String> BRANDS = new HashSet<>(Arrays.asList(
            "google","gmail","youtube","facebook","instagram","whatsapp",
            "twitter","x","amazon","flipkart","meesho","paypal","paytm",
            "phonepe","gpay","googlepay","apple","icloud","microsoft",
            "outlook","hotmail","live","netflix","spotify","linkedin",
            "sbi","hdfc","icici","axis","kotak","pnb","bob",
            "chase","wellsfargo","citibank","bankofamerica",
            "uidai","incometax","irctc","npci","ebay","shopify",
            "steam","epicgames","dhl","fedex","ups","bluedart","dtdc"
    ));

    // ════════════════════════════════════════════════════════════════════
    //  HIGH-RISK TLDs
    // ════════════════════════════════════════════════════════════════════
    private static final String[] BAD_TLDS = {
            ".tk",".ml",".ga",".cf",".gq",".pw",".top",".xyz",
            ".click",".link",".download",".stream",".loan",".win",
            ".bid",".racing",".zip",".review",".date",".work",
            ".men",".accountant",".faith",".cricket",".science",
            ".party",".webcam",".trade"
    };

    // ════════════════════════════════════════════════════════════════════
    //  URL PATTERN (for classification engine)
    // ════════════════════════════════════════════════════════════════════
    private static final Pattern URL_PAT = Pattern.compile(
            "(https?://[\\w\\-]+(\\.[\\w\\-]+)+(/[^\\s]*)?)" +
                    "|(www\\.[\\w\\-]+(\\.[\\w\\-]+)+(/[^\\s]*)?)" +
                    "|([\\w\\-]{2,}\\.(ly|to|me|tk|ml|ga|cf|gq|pw|top|xyz|click|link|download|stream|loan|win|bid|info|cc|io|co)(/[^\\s]*)?)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern IP_PAT = Pattern.compile(
            "https?://\\d{1,3}(\\.\\d{1,3}){3}",
            Pattern.CASE_INSENSITIVE);

    // ════════════════════════════════════════════════════════════════════
    //  SIGNAL GROUPS
    // ════════════════════════════════════════════════════════════════════
    private static final String[] SIG_MONEY = {
            "prize","reward","cashback","refund","benefit","bonus",
            "₹","rs.","inr","gift","voucher","offer","discount",
            "promotional","won ","winner","selected","lucky","bumper",
            "lottery","jackpot","earn","income","investment","returns",
            "profit","double your","50,000","lakh","crore","thousand",
            "recharge","coupon","rebate","iphone","ipad","samsung","laptop",
            "free ","daily ","per day","work from home","earn from home",
            "make money","extra income","passive income",
            "monetary","financial gain","compensation","award","payout",
            "cash transfer","fund transfer","amount credited","balance added",
            "special allocation","exclusive offer","scheme benefit"
    };
    private static final String[] SIG_URGENCY = {
            "immediately","urgent","hurry","last chance","expire","expiry",
            "today only","within 24","within 48","act now","limited time",
            "before it","don't miss","deadline","final notice",
            "last opportunity","only today","now or never",
            "will be blocked","will be suspended","will be closed",
            "will be deactivated","asap","right now","no delay",
            "before midnight","before tonight","by tonight",
            "hours left","minutes left","don't wait","ends today",
            "ending today","till midnight","before tomorrow",
            "claim now","claim immediately","now!","right away",
            "do it now","no time to waste","apply before",
            "as soon as possible","without delay","at the earliest",
            "failure to","may result in","may be restricted",
            "may be revoked","may be terminated","may be deactivated",
            "consequences","action required","response required",
            "time-sensitive","must respond","must act","before expiry",
            "pending action","account at stake","risk losing"
    };
    private static final String[] SIG_ACTION = {
            "click","tap","whatsapp","visit","follow the","open the",
            "download","install","reply","respond","register","apply now",
            "submit","fill","complete the","proceed","link below",
            "given link","above link","support team","helpline",
            "customer care","our agent","our executive","our representative",
            "dial ","reach us","get in touch","message us","contact us",
            "call us","navigate to","go to the","access the portal","log into",
            "sign into","scan the","use the qr","follow this","step by step",
            "kindly contact","please contact","you are requested","you must",
            "you are advised","we request you to","we advise you to"
    };
    private static final String[] SIG_CRED_STRONG = {
            "otp","one-time","password","pin","cvv","card number",
            "account number","kyc","aadhaar","pan number","bank detail",
            "debit card","credit card","net banking","upi id",
            "re-verify","reverify","login","sign in","update your",
            "account is at risk","is at risk","at risk",
            "account will be","access will be","will be blocked",
            "will be deactivated","will be suspended","will be closed",
            "account has been","authenticate","authentication",
            "verify your identity","confirm your identity","validate your profile",
            "re-activate","reactivate","re-link","relink","re-register",
            "reinstate","restore access","regain access","retain access",
            "account profile","personal information","sensitive information",
            "financial details","banking credentials","secure your account",
            "protect your account","your profile","identity verification",
            "mandatory update","mandatory verification","compliance update",
            "due to inactivity","due to security","security measure",
            "as per rbi guidelines","as per policy","as per regulations"
    };
    private static final String[] SIG_SEMANTIC_PARAPHRASE = {
            "kindly authenticate","please authenticate","kindly validate",
            "please validate","kindly confirm your","please confirm your",
            "kindly update your","please update your","kindly provide your",
            "please provide your","share your details","submit your details",
            "fill in your details","enter your details",
            "account may be restricted","account may be suspended",
            "service may be disrupted","access may be revoked",
            "benefits may be withheld","eligibility may lapse",
            "account will be affected","will face consequences",
            "legal action may be","legal proceedings",
            "as per government directive","as per bank directive",
            "mandatory for all users","compulsory for account holders",
            "compliance is required","your cooperation is required",
            "non-compliance will","failure to comply",
            "your information is safe","100% secure","fully encrypted",
            "no fees required","absolutely free","zero charge",
            "guaranteed returns","assured income","risk-free"
    };
    private static final String[] SIG_CRED_WEAK = {
            "verify","confirm","validate","eligibility",
            "personal details","credentials","your details"
    };
    private static final String[] SIG_AUTHORITY = {
            "rbi ","government","govt","ministry","income tax",
            "it department","uidai","npci","sebi","trai","police","court",
            "legal notice","official","authorised","authorized",
            "paytm","phonepe","google pay","neft","imps","upi ",
            "insurance","scheme","yojana","pm ","pradhan mantri",
            "department of","ministry of","state bank",
            "hdfc","icici","axis bank","kotak","sbi","bank of"
    };
    private static final String[] LEGIT_OTP = {
            "do not share","never share","valid for","expires in",
            "use this otp","entered by you","not requested","ignore if not"
    };
    private static final String[] WFH_MARKERS = {
            "work from home","earn from home","make money online",
            "earn daily","₹ daily","rs. daily","per day work",
            "part time job","part-time job","home based job",
            "data entry","online job","freelance job"
    };

    // ════════════════════════════════════════════════════════════════════
    //  LIFECYCLE
    // ════════════════════════════════════════════════════════════════════
    @Override
    public void onCreate() {
        super.onCreate();
        ensureNotificationChannel();
        Log.d(TAG, "Service created");
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    // ════════════════════════════════════════════════════════════════════
    //  ENTRY POINT
    // ════════════════════════════════════════════════════════════════════
    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (!isSmsMmsPackage(pkg)) return;

        if (!DEBUG_FORCE_NOTIFY) {
            SharedPreferences prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (!prefs.getBoolean(SettingsFragment.PREF_GARUDA_PROTECT, false)) return;
        }

        Notification n = sbn.getNotification();
        if (n == null) return;
        Bundle extras = n.extras;
        if (extras == null) return;

        String sender = extras.getString(Notification.EXTRA_TITLE, "Unknown");
        CharSequence cs = extras.getCharSequence(Notification.EXTRA_TEXT);
        String body = cs != null ? cs.toString() : "";
        if (TextUtils.isEmpty(body.trim())) {
            CharSequence bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (bigText != null) body = bigText.toString();
        }
        if (TextUtils.isEmpty(body.trim())) return;

        Log.d(TAG, "Scanning pkg=" + pkg + " sender=" + sender);

        ThreatResult threat = classify(body, sender);
        if (threat.category != null) {
            Log.w(TAG, "[" + threat.category + "] score=" + threat.score);
            launchThreatAlert(sender, body, threat);
        } else {
            Log.d(TAG, "Clean score=" + threat.score);
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {}

    // ════════════════════════════════════════════════════════════════════
    //  CLASSIFICATION ENGINE
    // ════════════════════════════════════════════════════════════════════
    private ThreatResult classify(String original, String sender) {
        String text    = original.toLowerCase();
        boolean hasUrl = URL_PAT.matcher(text).find();

        if (IP_PAT.matcher(text).find())
            return phishing("Contains a link to a raw IP address — classic phishing technique.", 95);

        if (hasUrl) {
            String h = checkHomoglyphUrl(text);
            if (h != null) return phishing(h, 92);
        }

        if (hasUrl) {
            Matcher m = URL_PAT.matcher(text);
            while (m.find()) {
                String url = m.group().toLowerCase();
                for (String tld : BAD_TLDS) {
                    if (url.endsWith(tld) || url.contains(tld + "/") || url.contains(tld + "?"))
                        return phishing("Link uses high-risk domain extension (" + tld + ").", 90);
                }
            }
        }

        if (hasUrl) {
            String firstUrl = extractFirstUrl(original);
            if (firstUrl != null) {
                String urlLower = firstUrl.toLowerCase()
                        .replaceFirst("https?://", "").replaceFirst("^www\\.", "");
                for (String shortener : URL_SHORTENERS) {
                    if (urlLower.startsWith(shortener)) {
                        Log.d(TAG, "URL shortener detected: " + shortener);
                        break;
                    }
                }
            }
        }

        boolean hasOtp = text.contains("otp") || text.contains("one-time")
                || text.contains("passcode") || text.contains("verification code");
        if (hasOtp && hasUrl && !isLegitOtp(text))
            return phishing("OTP messages never contain links. Classic phishing pattern.", 93);
        if (hasOtp && !hasUrl && isLegitOtp(text)) return clean();

        if (hits(text, WFH_MARKERS) && hits(text, SIG_ACTION))
            return new ThreatResult(CATEGORY_SPAM, "Work-from-home/earn-daily scam pattern.", 70);

        boolean sMoney      = hits(text, SIG_MONEY);
        boolean sUrgency    = hits(text, SIG_URGENCY);
        boolean sAction     = hits(text, SIG_ACTION);
        boolean sCredStrong = hits(text, SIG_CRED_STRONG);
        boolean sCredWeak   = hits(text, SIG_CRED_WEAK);
        boolean sAuthority  = hits(text, SIG_AUTHORITY);
        boolean sParaphrase = hits(text, SIG_SEMANTIC_PARAPHRASE);

        int score = 0;
        if (sMoney)      score += 25;
        if (sUrgency)    score += 30;
        if (sAction)     score += 15;
        if (sCredStrong) score += 25;
        if (sCredWeak)   score += 8;
        if (sAuthority)  score += 12;
        if (hasUrl)      score += 15;
        if (sParaphrase) score += 20;

        int strongDims = (sMoney?1:0)+(sUrgency?1:0)+(sCredStrong?1:0)
                +(sAuthority?1:0)+(sParaphrase?1:0);
        if (strongDims >= 2) score += 15;
        if (!sUrgency && !hasUrl && !sParaphrase) score = Math.min(score, 55);

        if (score >= 75) {
            String reason = buildReason(sMoney,sUrgency,sAction,sCredStrong,sAuthority,sParaphrase,hasUrl,score);
            if (sCredStrong || sAuthority || sParaphrase) return phishing(reason, score);
            return new ThreatResult(CATEGORY_SPAM, reason, score);
        }
        if (score >= 50) {
            if (hasUrl) {
                if (sCredStrong || sParaphrase)
                    return phishing(buildReason(sMoney,sUrgency,sAction,sCredStrong,sAuthority,sParaphrase,hasUrl,score), score);
                return new ThreatResult(CATEGORY_SUSPICIOUS,
                        "Message combines " + strongDims + " risk signals with a link. (Score: " + score + "/100)", score);
            }
            if (sUrgency && sMoney)
                return new ThreatResult(CATEGORY_SPAM,
                        "Reward language + urgency — common spam. (Score: " + score + "/100)", score);
        }
        return clean();
    }

    // ════════════════════════════════════════════════════════════════════
    //  HOMOGLYPH CHECKER
    // ════════════════════════════════════════════════════════════════════
    private String checkHomoglyphUrl(String text) {
        Matcher m = URL_PAT.matcher(text);
        while (m.find()) {
            String raw  = m.group().toLowerCase()
                    .replaceFirst("https?://","").replaceFirst("^www\\.","");
            int slash   = raw.indexOf('/');
            String host = slash > 0 ? raw.substring(0, slash) : raw;
            String normFull = normalise(host);
            for (String brand : BRANDS) {
                if (looksLikeLegitBrandHost(normFull, brand) && !host.equals(normFull))
                    return "\"" + host + "\" impersonates " + brand + " using character substitution.";
            }
            int dot = host.lastIndexOf('.');
            String core = dot > 0 ? host.substring(0, dot) : host;
            String normCore = normalise(core);
            for (String brand : BRANDS) {
                if (normCore.equals(brand) && !core.equals(brand))
                    return "\"" + host + "\" impersonates " + brand + " via character substitution.";
                if (!core.contains(brand) && normCore.contains(brand) && normCore.length() <= brand.length() + 12)
                    return "\"" + host + "\" disguises the brand \"" + brand + "\" using look-alike characters.";
            }
        }
        return null;
    }

    private boolean looksLikeLegitBrandHost(String normFull, String brand) {
        for (String tld : new String[]{".com",".in",".co.in",".org",".net",".gov.in",".co.uk"}) {
            if (normFull.equals(brand + tld) || normFull.equals(brand + "bank" + tld)) return true;
        }
        return false;
    }

    private String normalise(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            char lo = Character.toLowerCase(c);
            if (c == '.') { sb.append('.'); continue; }
            sb.append(GLYPH.containsKey(lo) ? GLYPH.get(lo) : lo);
        }
        return sb.toString();
    }

    // ════════════════════════════════════════════════════════════════════
    //  HELPERS
    // ════════════════════════════════════════════════════════════════════
    private boolean hits(String text, String[] signals) {
        for (String s : signals) if (text.contains(s)) return true;
        return false;
    }
    private boolean isLegitOtp(String text) {
        for (String p : LEGIT_OTP) if (text.contains(p)) return true;
        return false;
    }
    private String buildReason(boolean money, boolean urgency, boolean action,
                               boolean credStrong, boolean authority,
                               boolean paraphrase, boolean url, int score) {
        StringBuilder sb = new StringBuilder("Flagged for: ");
        if (money)      sb.append("reward/money language • ");
        if (urgency)    sb.append("urgency pressure • ");
        if (action)     sb.append("action CTA • ");
        if (credStrong) sb.append("credential/account request • ");
        if (authority)  sb.append("authority impersonation • ");
        if (paraphrase) sb.append("paraphrased phishing language • ");
        if (url)        sb.append("suspicious link • ");
        return sb.toString().replaceAll(" • $","")
                + "\n\nThis message matches common scam patterns. (Risk score: " + score + "/100)";
    }
    private ThreatResult phishing(String reason, int score) {
        return new ThreatResult(CATEGORY_PHISHING, reason, score);
    }
    private ThreatResult clean() { return new ThreatResult(null, null, 0); }

    // ════════════════════════════════════════════════════════════════════
    //  ALERT LAUNCH
    // ════════════════════════════════════════════════════════════════════

    // GarudaOverlayManager overlayManager kept here but COMMENTED OUT as requested
    // private GarudaOverlayManager overlayManager;

    private void launchThreatAlert(String sender, String body, ThreatResult threat) {
        String detectedUrl = extractFirstUrl(body);
        Log.d(TAG, "detectedUrl=" + detectedUrl);

        // Step 1: immediately post a notification with initial local analysis
        showFallbackNotification(sender, body, threat, detectedUrl);

        // Step 2: if a URL was found, kick off async API verification
        // This posts a second, enhanced notification once results arrive
        if (detectedUrl != null) {
            verifyUrlAuthenticity(detectedUrl, sender, body, threat);
        }

        // ── Overlay (COMMENTED OUT as requested) ─────────────────────────
        // boolean canOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
        //         || Settings.canDrawOverlays(this);
        // if (canOverlay) {
        //     if (overlayManager == null) overlayManager = new GarudaOverlayManager(this);
        //     overlayManager.show(threat.category, threat.reason, sender, body,
        //             threat.score, detectedUrl);
        // } else {
        //     requestOverlayPermission();
        // }
    }

    // ════════════════════════════════════════════════════════════════════
    //  NOTIFICATION
    // ════════════════════════════════════════════════════════════════════
    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                    "Garuda Protect Alerts", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Phishing and scam SMS alerts");
            ch.enableLights(true);
            ch.enableVibration(true);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
        }
    }

    private void showFallbackNotification(String sender, String body,
                                          ThreatResult threat, String detectedUrl) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureNotificationChannel();

        Intent detailIntent = new Intent(this, ThreatDetailActivity.class);
        detailIntent.putExtra(EXTRA_THREAT_CATEGORY, threat.category);
        detailIntent.putExtra(EXTRA_THREAT_REASON,   threat.reason);
        detailIntent.putExtra(EXTRA_MSG_SENDER,      sender);
        detailIntent.putExtra(EXTRA_MSG_BODY,        body);
        detailIntent.putExtra(EXTRA_THREAT_SCORE,    threat.score);
        if (detectedUrl != null) detailIntent.putExtra(EXTRA_DETECTED_URL, detectedUrl);
        detailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, NOTIF_ID.get(), detailIntent, piFlags);

        int color;
        switch (threat.category) {
            case CATEGORY_PHISHING: color = 0xFFF44336; break;
            case CATEGORY_SPAM:     color = 0xFFFF9800; break;
            default:                color = 0xFF2196F3; break;
        }

        String bigBody = "From: " + sender + "\n\n" + threat.reason
                + (detectedUrl != null ? "\n\n🔗 Suspicious link: " + detectedUrl : "");

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_garuda_logo)
                .setColor(color)
                .setContentTitle("Garuda Protect — " + threat.category + " Detected")
                .setContentText("From: " + sender + " • Tap for details")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(bigBody))
                .setTicker("⚠ " + threat.category + " from " + sender)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE);

        nm.notify(NOTIF_ID.getAndIncrement(), builder.build());
    }

    private void requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
            intent.setData(android.net.Uri.parse("package:" + getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        }
    }

    // ════════════════════════════════════════════════════════════════════
    //  DATA CLASS
    // ════════════════════════════════════════════════════════════════════
    private static class ThreatResult {
        final String category, reason;
        final int    score;
        ThreatResult(String c, String r, int s) { category=c; reason=r; score=s; }
    }
}