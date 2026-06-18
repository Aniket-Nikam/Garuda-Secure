package com.nexux.garuda_secure;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLHandshakeException;

public class ThreatDetailActivity extends AppCompatActivity {

    private static final String TAG = "ThreatDetailActivity";

    // ── API credentials ────────────────────────────────────────────────
    private static final String GEMINI_API_KEY  = "AIzaSyB5kxW1uCaejg_hORUPn0UwcMmmUl-tK6Q";
    private static final String GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent";

    private static final String WHOIS_API_KEY  = "22425e58ddcfb79600191c78879e539c0fc60360bb94111fc4883db15109d479";
    private static final String WHOIS_BASE_URL = "https://whoisjson.com/api/v1/whois?domain=";

    private final ExecutorService executor = Executors.newCachedThreadPool();

    // ── Views ──────────────────────────────────────────────────────────
    private MaterialToolbar toolbar;
    private ImageView        ivBadgeIcon;
    private TextView         tvCategory, tvScoreLabel, tvReason, tvSender, tvBody;
    private View             viewScoreBar, viewScoreGap;
    private CardView         cardBadge, cardReason, cardDetectedUrl;
    private TextView         tvDetectedUrl;
    private MaterialButton   btnCheckLink, btnReport, btnDismiss;
    private LinearLayout     verifyResultContainer;

    // ── Data ──────────────────────────────────────────────────────────
    private String  category, reason, sender, body, detectedUrl;
    private int     score;
    private boolean verifyOnlyMode; // true = opened from non-threat URL popup

    // ══════════════════════════════════════════════════════════════════
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_threat_detail);
        readExtras();
        bindViews();
        setupToolbar();
        populateData();
        setupButtons();

        // If opened in verify-only mode, auto-start verification immediately
        if (verifyOnlyMode && !TextUtils.isEmpty(detectedUrl)) {
            startInlineVerification(detectedUrl);
        }
    }

    private void readExtras() {
        Intent i    = getIntent();
        verifyOnlyMode = i.getBooleanExtra(GarudaThreatAlertActivity.EXTRA_VERIFY_ONLY, false);
        category    = i.getStringExtra(GarudaNotificationService.EXTRA_THREAT_CATEGORY);
        reason      = i.getStringExtra(GarudaNotificationService.EXTRA_THREAT_REASON);
        sender      = i.getStringExtra(GarudaNotificationService.EXTRA_MSG_SENDER);
        body        = i.getStringExtra(GarudaNotificationService.EXTRA_MSG_BODY);
        score       = i.getIntExtra(GarudaNotificationService.EXTRA_THREAT_SCORE, 0);
        detectedUrl = i.getStringExtra(GarudaNotificationService.EXTRA_DETECTED_URL);
    }

    private void bindViews() {
        toolbar               = findViewById(R.id.toolbar);
        ivBadgeIcon           = findViewById(R.id.ivBadgeIcon);
        tvCategory            = findViewById(R.id.tvCategory);
        tvScoreLabel          = findViewById(R.id.tvScoreLabel);
        viewScoreBar          = findViewById(R.id.viewScoreBar);
        viewScoreGap          = findViewById(R.id.viewScoreGap);
        tvReason              = findViewById(R.id.tvReason);
        tvSender              = findViewById(R.id.tvSender);
        tvBody                = findViewById(R.id.tvBody);
        cardBadge             = findViewById(R.id.cardBadge);
        cardReason            = findViewById(R.id.cardReason);
        cardDetectedUrl       = findViewById(R.id.cardDetectedUrl);
        tvDetectedUrl         = findViewById(R.id.tvDetectedUrl);
        btnCheckLink          = findViewById(R.id.btnCheckLink);
        btnReport             = findViewById(R.id.btnReport);
        btnDismiss            = findViewById(R.id.btnDismiss);
        verifyResultContainer = findViewById(R.id.verifyResultContainer);
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(
                    verifyOnlyMode ? "URL Safety Check" : "Threat Details");
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void populateData() {
        if (verifyOnlyMode) {
            // ── VERIFY-ONLY MODE ──────────────────────────────────────
            // Hide the threat-specific hero card and reason card entirely
            if (cardBadge  != null) cardBadge.setVisibility(View.GONE);
            if (cardReason != null) cardReason.setVisibility(View.GONE);

            // Show sender + body as context (keep those cards)
            tvSender.setText(!TextUtils.isEmpty(sender) ? sender : "Unknown");
            tvBody.setText(!TextUtils.isEmpty(body) ? body : "");

            // Show URL card with a neutral (blue) header instead of orange/threat
            if (!TextUtils.isEmpty(detectedUrl)) {
                cardDetectedUrl.setVisibility(View.VISIBLE);
                // Override background to neutral blue tint
                cardDetectedUrl.setCardBackgroundColor(Color.parseColor("#F0F4FF"));
                tvDetectedUrl.setText(detectedUrl);

                // Update the "Suspicious Link Detected" label to neutral
                TextView tvUrlHeader = cardDetectedUrl.findViewWithTag("tvUrlHeader");
                // (We set tag in XML; if not available we skip — the card still shows)
            }

            // Hide Report Scam in verify-only (not a confirmed threat yet)
            if (btnReport != null) btnReport.setVisibility(View.GONE);

        } else {
            // ── NORMAL THREAT MODE ────────────────────────────────────
            int badgeColor = colorForCategory(category);
            tvCategory.setText(category != null ? category : "UNKNOWN");
            tvCategory.setTextColor(badgeColor);
            ivBadgeIcon.setImageResource(
                    GarudaNotificationService.CATEGORY_PHISHING.equals(category)
                            ? R.drawable.ic_error : R.drawable.ic_warning);

            tvScoreLabel.setText(score + " / 100");
            LinearLayout.LayoutParams barLp =
                    (LinearLayout.LayoutParams) viewScoreBar.getLayoutParams();
            LinearLayout.LayoutParams gapLp =
                    (LinearLayout.LayoutParams) viewScoreGap.getLayoutParams();
            barLp.weight = score;
            gapLp.weight = 100 - score;
            viewScoreBar.setLayoutParams(barLp);
            viewScoreGap.setLayoutParams(gapLp);
            viewScoreBar.setBackgroundColor(badgeColor);

            tvReason.setText(reason != null ? reason : "No details available.");
            tvSender.setText(sender != null ? sender : "Unknown");
            tvBody.setText(body != null ? body : "");

            if (!TextUtils.isEmpty(detectedUrl)) {
                cardDetectedUrl.setVisibility(View.VISIBLE);
                tvDetectedUrl.setText(detectedUrl);
            } else {
                cardDetectedUrl.setVisibility(View.GONE);
            }
        }
    }

    private void setupButtons() {
        btnCheckLink.setOnClickListener(v -> {
            String urlToVerify = detectedUrl;
            if (TextUtils.isEmpty(urlToVerify)) {
                Toast.makeText(this, "No URL to verify.", Toast.LENGTH_SHORT).show();
                return;
            }
            startInlineVerification(urlToVerify);
        });

        btnReport.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.cybercrime.gov.in/")));
            } catch (Exception e) {
                Toast.makeText(this, "Could not open browser.", Toast.LENGTH_SHORT).show();
            }
        });

        btnDismiss.setOnClickListener(v -> finish());
    }

    // ══════════════════════════════════════════════════════════════════
    //  INLINE VERIFICATION
    //  1. followRedirects   2. Gemini AI   3. Whois
    // ══════════════════════════════════════════════════════════════════
    private void startInlineVerification(String rawUrl) {
        btnCheckLink.setEnabled(false);
        btnCheckLink.setText("Verifying…");
        verifyResultContainer.removeAllViews();
        addScanningPlaceholder();

        executor.execute(() -> {
            List<String> chain    = new ArrayList<>();
            ExpandedInfo expanded = followRedirects(rawUrl, chain);

            GeminiResult gemini = null;
            try { gemini = callGemini(expanded.finalUrl, sender, body); }
            catch (Exception e) { Log.e(TAG, "Gemini: " + e.getMessage()); }

            WhoisResult whois = null;
            try { whois = callWhois(expanded.finalUrl); }
            catch (Exception e) { Log.e(TAG, "Whois: " + e.getMessage()); }

            final GeminiResult fG = gemini;
            final WhoisResult  fW = whois;
            final ExpandedInfo fE = expanded;
            final List<String> fC = chain;

            runOnUiThread(() -> {
                btnCheckLink.setEnabled(true);
                btnCheckLink.setText("Verify URL Authenticity");
                verifyResultContainer.removeAllViews();
                renderResult(fG, fW, fE, fC);
            });
        });
    }

    // ══════════════════════════════════════════════════════════════════
    //  REDIRECT CHAIN  (up to 15 hops, manual tracking, HEAD requests)
    // ══════════════════════════════════════════════════════════════════
    private ExpandedInfo followRedirects(String startUrl, List<String> chain) {
        ExpandedInfo info = new ExpandedInfo();
        info.finalUrl = startUrl;
        chain.add(startUrl);

        String current = startUrl;
        long   t0      = System.currentTimeMillis();

        for (int hop = 0; hop < 15; hop++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(current);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setRequestMethod("HEAD");
                conn.setConnectTimeout(10_000);
                conn.setReadTimeout(10_000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                conn.setRequestProperty("Accept", "*/*");

                int code = conn.getResponseCode();

                if (hop == 0) {
                    String ct = conn.getContentType();
                    if (ct != null) info.contentType = ct;
                }

                if (code == 301 || code == 302 || code == 303
                        || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (TextUtils.isEmpty(location)) break;
                    if (!location.startsWith("http"))
                        location = new URL(new URL(current), location).toString();
                    info.redirectCount++;
                    current       = location;
                    info.finalUrl = location;
                    chain.add(location);
                    conn.disconnect();
                    conn = null;
                    Thread.sleep(150);
                } else {
                    break;
                }
            } catch (SSLHandshakeException e) {
                info.sslError = true;
                Log.w(TAG, "SSL error at hop " + hop + ": " + e.getMessage());
                break;
            } catch (MalformedURLException e) {
                Log.w(TAG, "Bad URL at hop " + hop);
                break;
            } catch (Exception e) {
                Log.w(TAG, "Hop " + hop + " failed: " + e.getMessage());
                break;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }

        info.responseMs = System.currentTimeMillis() - t0;
        return info;
    }

    // ══════════════════════════════════════════════════════════════════
    //  WHOIS  (whoisjson.com)
    // ══════════════════════════════════════════════════════════════════
    private WhoisResult callWhois(String urlString) throws Exception {
        String host = urlString
                .replaceFirst("https?://", "")
                .replaceFirst("^www\\.", "")
                .split("/")[0]
                .split("\\?")[0];
        String[] parts = host.split("\\.");
        String rootDomain = parts.length >= 2
                ? parts[parts.length - 2] + "." + parts[parts.length - 1]
                : host;

        URL url = new URL(WHOIS_BASE_URL + rootDomain);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization", "Token=" + WHOIS_API_KEY);
        conn.setConnectTimeout(15_000);
        conn.setReadTimeout(15_000);

        WhoisResult r = new WhoisResult();
        int code = conn.getResponseCode();

        if (code == 404 || code == 400) {
            r.isInvalidDomain = true;
            r.error = "INVALID DOMAIN – not found in registry";
            conn.disconnect();
            return r;
        }
        if (code != 200) {
            r.error = "WHOIS API Error: HTTP " + code;
            conn.disconnect();
            return r;
        }

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        } finally {
            conn.disconnect();
        }

        parseWhoisJson(new JSONObject(sb.toString()), r);

        if (TextUtils.isEmpty(r.registrar)
                && TextUtils.isEmpty(r.createdDate)
                && TextUtils.isEmpty(r.nameServers)) {
            r.isInvalidDomain = true;
            r.error = "INVALID DOMAIN – not registered or TLD not recognised";
        }
        return r;
    }

    private void parseWhoisJson(JSONObject j, WhoisResult r) {
        try {
            String created = j.optString("created", "");
            if (!TextUtils.isEmpty(created) && !created.equals("null")) {
                r.createdDate = created;
                r.domainAge   = calculateDomainAge(created);
                r.ageDays     = computeAgeDays(created);
            }
            String expires = j.optString("expires", "");
            if (!TextUtils.isEmpty(expires) && !expires.equals("null")) r.expiryDate = expires;
            String updated = j.optString("updated", "");
            if (!TextUtils.isEmpty(updated) && !updated.equals("null")) r.updatedDate = updated;

            JSONObject registrar = j.optJSONObject("registrar");
            if (registrar != null) {
                String n = registrar.optString("name", "");
                if (!TextUtils.isEmpty(n) && !n.equals("null")) r.registrar = n;
            }
            JSONObject registrant = j.optJSONObject("registrant");
            if (registrant != null) {
                String org = registrant.optString("organization", "");
                if (!TextUtils.isEmpty(org) && !org.equals("null")) r.registrantOrg = org;
                String country = registrant.optString("country", "");
                if (!TextUtils.isEmpty(country) && !country.equals("null")) r.registrantCountry = country;
            }

            Object ns = j.opt("nameservers");
            if (ns instanceof JSONArray) {
                JSONArray arr = (JSONArray) ns;
                List<String> list = new ArrayList<>();
                for (int i = 0; i < Math.min(arr.length(), 4); i++) {
                    String s = arr.optString(i, "");
                    if (!TextUtils.isEmpty(s) && !s.equals("null")) list.add(s);
                }
                if (!list.isEmpty()) r.nameServers = TextUtils.join("\n", list);
            }

            Object status = j.opt("status");
            List<String> sl = new ArrayList<>();
            if (status instanceof JSONArray) {
                JSONArray arr = (JSONArray) status;
                for (int i = 0; i < arr.length(); i++) {
                    String s = arr.optString(i, "");
                    if (!TextUtils.isEmpty(s) && !s.equals("null")) sl.add(s);
                }
            } else if (status instanceof String && !status.equals("null")) {
                sl.add((String) status);
            }
            if (!sl.isEmpty()) r.domainStatus = TextUtils.join(", ", sl);

        } catch (Exception e) {
            Log.e(TAG, "Whois parse error: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  GEMINI
    // ══════════════════════════════════════════════════════════════════
    private GeminiResult callGemini(String urlToCheck, String smsSender, String smsBody)
            throws Exception {
        String prompt =
                "You are a cybersecurity expert analyzing a URL from an SMS.\n\n"
                        + "SMS Sender: "    + (smsSender != null ? smsSender : "Unknown") + "\n"
                        + "SMS Body: "      + (smsBody   != null ? smsBody   : "") + "\n"
                        + "Extracted URL: " + urlToCheck + "\n\n"
                        + "Analyze for phishing/scam/malicious intent. "
                        + "Respond ONLY with valid JSON (no markdown, no extra text):\n"
                        + "{\n"
                        + "  \"verdict\": \"SAFE\" | \"SUSPICIOUS\" | \"PHISHING\" | \"SCAM\",\n"
                        + "  \"confidence\": 0-100,\n"
                        + "  \"reason\": \"one sentence\",\n"
                        + "  \"domain_age_risk\": true | false,\n"
                        + "  \"brand_impersonation\": true | false\n"
                        + "}";

        JSONObject reqBody = new JSONObject()
                .put("contents", new JSONArray().put(
                        new JSONObject().put("parts", new JSONArray().put(
                                new JSONObject().put("text", prompt)))));

        URL url = new URL(GEMINI_ENDPOINT + "?key=" + GEMINI_API_KEY);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(15_000);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(reqBody.toString().getBytes("UTF-8"));
        }

        if (conn.getResponseCode() != 200)
            throw new Exception("Gemini HTTP " + conn.getResponseCode());

        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
        }

        String text = new JSONObject(sb.toString())
                .getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts").getJSONObject(0)
                .getString("text").trim()
                .replaceAll("(?s)```json\\s*", "").replaceAll("```", "").trim();

        JSONObject v = new JSONObject(text);
        GeminiResult gr = new GeminiResult();
        gr.verdict            = v.optString("verdict", "UNKNOWN");
        gr.confidence         = v.optInt("confidence", 0);
        gr.reason             = v.optString("reason", "");
        gr.brandImpersonation = v.optBoolean("brand_impersonation", false);
        gr.domainAgeRisk      = v.optBoolean("domain_age_risk", false);
        return gr;
    }

    // ══════════════════════════════════════════════════════════════════
    //  RENDER RESULT CARD
    // ══════════════════════════════════════════════════════════════════
    private void renderResult(GeminiResult gemini, WhoisResult whois,
                              ExpandedInfo expanded, List<String> chain) {
        CardView card = new CardView(this);
        card.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        card.setRadius(dp(16));
        card.setCardElevation(dp(3));
        card.setCardBackgroundColor(Color.WHITE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));

        addSectionHeader(root, "🔍  URL Verification Result");
        addDivider(root, dp(8));

        // ── Redirect analysis ─────────────────────────────────────────
        addSectionHeader(root, "🔀  Redirect Analysis");
        if (expanded.sslError)
            addBadge(root, "🔒  SSL/TLS Certificate Error detected", "#FFEBEE", "#C62828");

        if (expanded.redirectCount == 0) {
            addBadge(root, "✅  No redirects — URL points directly", "#E8F5E9", "#2E7D32");
        } else {
            boolean manyHops = expanded.redirectCount > 3;
            addBadge(root,
                    (manyHops ? "🚨  " : "⚠  ")
                            + expanded.redirectCount + " redirect"
                            + (expanded.redirectCount > 1 ? "s" : "") + " detected",
                    manyHops ? "#FFEBEE" : "#FFF3E0",
                    manyHops ? "#C62828" : "#E65100");
        }

        addDetailRow(root, "Original URL",
                chain.isEmpty() ? detectedUrl : chain.get(0),
                Color.parseColor("#1565C0"), true);

        String first = chain.isEmpty() ? detectedUrl : chain.get(0);
        if (!expanded.finalUrl.equals(first))
            addDetailRow(root, "Final URL", expanded.finalUrl,
                    Color.parseColor("#1B5E20"), true);

        addDetailRow(root, "Response Time", expanded.responseMs + " ms",
                Color.parseColor("#555555"), false);
        if (!TextUtils.isEmpty(expanded.contentType))
            addDetailRow(root, "Content-Type", expanded.contentType,
                    Color.parseColor("#555555"), false);

        // ── Redirect chain steps ──────────────────────────────────────
        if (chain.size() > 1) {
            addDivider(root, dp(10));
            addSectionHeader(root, "📍  Redirect Chain (" + chain.size() + " hops)");
            for (int i = 0; i < chain.size(); i++) {
                boolean isFirst = (i == 0);
                boolean isLast  = (i == chain.size() - 1);
                String  label   = isFirst ? "START" : isLast ? "FINAL" : "HOP " + i;
                int lc = isFirst ? Color.parseColor("#1565C0")
                        : isLast ? Color.parseColor("#2E7D32")
                        : Color.parseColor("#E65100");

                LinearLayout hop = new LinearLayout(this);
                hop.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams hopLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                hopLp.setMargins(0, dp(6), 0, 0);
                hop.setLayoutParams(hopLp);

                TextView tvLabel = new TextView(this);
                tvLabel.setText(label);
                tvLabel.setTextSize(10);
                tvLabel.setTypeface(null, Typeface.BOLD);
                tvLabel.setTextColor(lc);
                tvLabel.setLetterSpacing(0.08f);
                hop.addView(tvLabel);

                TextView tvHop = new TextView(this);
                tvHop.setText(chain.get(i));
                tvHop.setTextSize(11);
                tvHop.setTextColor(Color.parseColor("#333333"));
                tvHop.setTypeface(Typeface.MONOSPACE);
                tvHop.setTextIsSelectable(true);
                LinearLayout.LayoutParams hopUrlLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                hopUrlLp.setMargins(0, dp(2), 0, 0);
                tvHop.setLayoutParams(hopUrlLp);
                hop.addView(tvHop);
                root.addView(hop);

                if (!isLast) {
                    TextView arrow = new TextView(this);
                    arrow.setText("  ↓");
                    arrow.setTextSize(14);
                    arrow.setTextColor(Color.parseColor("#BBBBBB"));
                    LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
                    arrowLp.setMargins(0, dp(2), 0, 0);
                    arrow.setLayoutParams(arrowLp);
                    root.addView(arrow);
                }
            }
        }

        // ── AI Analysis ───────────────────────────────────────────────
        addDivider(root, dp(12));
        addSectionHeader(root, "🤖  AI Analysis (Gemini)");

        if (gemini != null) {
            int vc = verdictColor(gemini.verdict);

            LinearLayout verdictRow = new LinearLayout(this);
            verdictRow.setOrientation(LinearLayout.HORIZONTAL);
            verdictRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            vrLp.setMargins(0, dp(8), 0, dp(4));
            verdictRow.setLayoutParams(vrLp);

            TextView tvV = new TextView(this);
            tvV.setText(gemini.verdict);
            tvV.setTextSize(20);
            tvV.setTypeface(null, Typeface.BOLD);
            tvV.setTextColor(vc);
            verdictRow.addView(tvV);

            TextView tvC = new TextView(this);
            tvC.setText("  (" + gemini.confidence + "% confidence)");
            tvC.setTextSize(12);
            tvC.setTextColor(Color.parseColor("#888888"));
            verdictRow.addView(tvC);
            root.addView(verdictRow);

            if (gemini.brandImpersonation)
                addBadge(root, "⚠  Brand impersonation detected", "#FFF3E0", "#E65100");
            if (gemini.domainAgeRisk)
                addBadge(root, "⏱  New domain — high risk signal", "#FFF8E1", "#F57F17");

            addDetailRow(root, "Reason", gemini.reason, Color.parseColor("#555555"), false);
        } else {
            addBadge(root, "⚡  AI service unreachable. Check network.", "#FFEBEE", "#C62828");
        }

        // ── Whois ─────────────────────────────────────────────────────
        addDivider(root, dp(12));
        addSectionHeader(root, "📋  Domain Registration (Whois)");

        if (whois == null) {
            addBadge(root, "⚡  Whois lookup failed. Check network.", "#FFEBEE", "#C62828");
        } else if (whois.isInvalidDomain || !TextUtils.isEmpty(whois.error)) {
            addBadge(root, "🚨  " + (!TextUtils.isEmpty(whois.error)
                    ? whois.error : "Invalid domain"), "#FFEBEE", "#C62828");
        } else {
            if (whois.ageDays >= 0 && whois.ageDays < 30)
                addBadge(root, "🚨  Domain registered only " + whois.ageDays
                        + " day(s) ago — major phishing signal", "#FFEBEE", "#C62828");
            else if (whois.ageDays >= 30 && whois.ageDays < 180)
                addBadge(root, "⚠  Domain registered " + whois.ageDays
                        + " days ago (relatively new)", "#FFF3E0", "#E65100");
            else if (whois.ageDays >= 180)
                addBadge(root, "✅  Established domain — " + whois.domainAge + " old",
                        "#E8F5E9", "#2E7D32");

            addDetailRow(root, "Registrar",  whois.registrar,         Color.parseColor("#555555"), false);
            addDetailRow(root, "Created",    whois.createdDate,        Color.parseColor("#555555"), false);
            addDetailRow(root, "Domain Age", whois.domainAge,          Color.parseColor("#555555"), false);
            addDetailRow(root, "Expires",    whois.expiryDate,         Color.parseColor("#555555"), false);
            addDetailRow(root, "Updated",    whois.updatedDate,        Color.parseColor("#555555"), false);
            addDetailRow(root, "Org",        whois.registrantOrg,      Color.parseColor("#555555"), false);
            addDetailRow(root, "Country",    whois.registrantCountry,  Color.parseColor("#555555"), false);
            addDetailRow(root, "Nameservers",whois.nameServers,        Color.parseColor("#555555"), true);
            addDetailRow(root, "Status",     whois.domainStatus,       Color.parseColor("#555555"), false);
        }

        card.addView(root);
        verifyResultContainer.addView(card);

        verifyResultContainer.post(() -> {
            NestedScrollView scroll = findViewById(R.id.nestedScroll);
            if (scroll != null) scroll.smoothScrollTo(0, verifyResultContainer.getTop());
        });
    }

    // ══════════════════════════════════════════════════════════════════
    //  SCANNING PLACEHOLDER
    // ══════════════════════════════════════════════════════════════════
    private void addScanningPlaceholder() {
        LinearLayout ph = new LinearLayout(this);
        ph.setOrientation(LinearLayout.VERTICAL);
        ph.setGravity(Gravity.CENTER);
        ph.setPadding(dp(24), dp(30), dp(24), dp(30));
        ph.setBackgroundColor(Color.parseColor("#F9F9F9"));
        ph.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView tv = new TextView(this);
        tv.setText("⏳  Following redirects & verifying URL…");
        tv.setTextSize(13);
        tv.setTextColor(Color.parseColor("#888888"));
        tv.setGravity(Gravity.CENTER);
        ph.addView(tv);
        verifyResultContainer.addView(ph);
    }

    // ══════════════════════════════════════════════════════════════════
    //  VIEW HELPERS
    // ══════════════════════════════════════════════════════════════════
    private void addSectionHeader(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#212121"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        tv.setLayoutParams(lp);
        parent.addView(tv);
    }

    private void addDivider(LinearLayout parent, int topMargin) {
        View d = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(0, topMargin, 0, topMargin);
        d.setLayoutParams(lp);
        d.setBackgroundColor(Color.parseColor("#12000000"));
        parent.addView(d);
    }

    private void addBadge(LinearLayout parent, String text, String bgHex, String fgHex) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(Color.parseColor(fgHex));
        tv.setBackgroundColor(Color.parseColor(bgHex));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(2));
        tv.setLayoutParams(lp);
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));
        tv.setLineSpacing(dp(2), 1f);
        parent.addView(tv);
    }

    private void addDetailRow(LinearLayout parent, String label,
                              String value, int color, boolean mono) {
        if (TextUtils.isEmpty(value)) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rLp.setMargins(0, dp(5), 0, 0);
        row.setLayoutParams(rLp);

        TextView tvL = new TextView(this);
        tvL.setText(label + ": ");
        tvL.setTextSize(12);
        tvL.setTextColor(Color.parseColor("#888888"));
        tvL.setMinWidth(dp(90));
        row.addView(tvL);

        TextView tvV = new TextView(this);
        tvV.setText(value);
        tvV.setTextSize(12);
        tvV.setTextColor(color);
        tvV.setTextIsSelectable(true);
        if (mono) tvV.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvV.setLayoutParams(vLp);
        row.addView(tvV);
        parent.addView(row);
    }

    // ══════════════════════════════════════════════════════════════════
    //  DATE HELPERS
    // ══════════════════════════════════════════════════════════════════
    private String calculateDomainAge(String creationDate) {
        String[] formats = {
                "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd",
                "dd-MMM-yyyy", "dd/MM/yyyy", "MM/dd/yyyy"
        };
        Date creation = null;
        for (String f : formats) {
            try { creation = new SimpleDateFormat(f, Locale.US).parse(creationDate); break; }
            catch (ParseException ignored) {}
        }
        if (creation == null) return "Unknown";
        long days   = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - creation.getTime());
        long years  = days / 365;
        long months = (days % 365) / 30;
        if (years  > 0) return years  + " year"  + (years  > 1 ? "s" : "")
                + (months > 0 ? ", " + months + " month" + (months > 1 ? "s" : "") : "");
        if (months > 0) return months + " month" + (months > 1 ? "s" : "");
        return days + " day" + (days != 1 ? "s" : "");
    }

    private int computeAgeDays(String creationDate) {
        try {
            String part = creationDate.length() >= 10
                    ? creationDate.substring(0, 10) : creationDate;
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(part);
            if (d != null)
                return (int) TimeUnit.MILLISECONDS.toDays(
                        System.currentTimeMillis() - d.getTime());
        } catch (Exception ignored) {}
        return -1;
    }

    // ══════════════════════════════════════════════════════════════════
    //  MISC HELPERS
    // ══════════════════════════════════════════════════════════════════
    private int colorForCategory(String cat) {
        if (GarudaNotificationService.CATEGORY_PHISHING.equals(cat)) return Color.parseColor("#F44336");
        if (GarudaNotificationService.CATEGORY_SPAM.equals(cat))     return Color.parseColor("#FF9800");
        return Color.parseColor("#2196F3");
    }

    private int verdictColor(String verdict) {
        if (verdict == null) return Color.parseColor("#888888");
        switch (verdict) {
            case "SAFE":       return Color.parseColor("#4CAF50");
            case "SUSPICIOUS": return Color.parseColor("#FF9800");
            case "PHISHING":
            case "SCAM":       return Color.parseColor("#F44336");
            default:           return Color.parseColor("#888888");
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    // ══════════════════════════════════════════════════════════════════
    //  DATA CLASSES
    // ══════════════════════════════════════════════════════════════════
    private static class ExpandedInfo {
        String  finalUrl      = "";
        int     redirectCount = 0;
        long    responseMs    = 0;
        String  contentType   = "";
        boolean sslError      = false;
    }

    private static class GeminiResult {
        String  verdict;
        int     confidence;
        String  reason;
        boolean brandImpersonation;
        boolean domainAgeRisk;
    }

    private static class WhoisResult {
        String  registrar         = "";
        String  createdDate       = "";
        String  expiryDate        = "";
        String  updatedDate       = "";
        String  domainAge         = "";
        String  registrantOrg     = "";
        String  registrantCountry = "";
        String  nameServers       = "";
        String  domainStatus      = "";
        String  error             = "";
        boolean isInvalidDomain   = false;
        int     ageDays           = -1;
    }
}