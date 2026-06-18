package com.nexux.garuda_secure;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLHandshakeException;

public class CheckLinkActivity extends AppCompatActivity {

    public static final String EXTRA_PREFILL_URL = "";
    private static final String TAG = "CheckLinkActivity";

    private MaterialToolbar toolbar;
    private TextInputLayout urlInputLayout;
    private TextInputEditText etUrl;
    private MaterialButton btnPaste, btnCheckUrl;
    private LinearLayout loadingLayout, resultsContainer;
    private TextView tvLoadingMessage;

    private CardView cardExpandedUrl;
    private TextView tvExpandedUrl;

    private CardView cardSafetyStatus;
    private ImageView ivSafetyIcon;
    private TextView tvSafetyStatus, tvSafetyMessage;

    private TextView tvDomain, tvProtocol, tvTld, tvPath;
    private LinearLayout layoutPath;

    private CardView cardWhoisInfo;
    private TextView tvRegistrar, tvCreationDate, tvExpiryDate, tvDomainAge, tvNameServers, tvDomainStatus, tvWhoisError;
    private LinearLayout layoutRegistrar, layoutCreation, layoutExpiry, layoutAge, layoutNameServers, layoutStatus, layoutWhoisError;

    private TextView tvUpdatedDate, tvRegistrantOrg, tvRegistrantCountry, tvAdminContact, tvTechContact;
    private LinearLayout layoutUpdated, layoutRegistrantOrg, layoutRegistrantCountry, layoutAdmin, layoutTech;

    private CardView cardWebsiteInfo;
    private TextView tvPageTitle, tvServerInfo, tvSslInfo, tvRedirectCount;
    private LinearLayout layoutTitle, layoutServer, layoutSsl, layoutRedirects;

    private TextView tvContentType, tvResponseTime, tvFinalUrl;
    private LinearLayout layoutContentType, layoutResponseTime, layoutFinalUrl;

    private CardView cardRiskFactors;
    private LinearLayout riskFactorsContainer;

    private CardView cardWebPreview;
    private WebView webPreview;
    private View webPreviewBlocker;
    private TextView tvPreviewStatus;

    private CardView cardRedirectChain;
    private LinearLayout redirectChainContainer;

    private DatabaseReference databaseReference;
    private String whoisApiKey = "";

    // ============================================================
    //  HOMOGLYPH / CHARACTER-SUBSTITUTION MAP
    //  Maps lookalike characters → their ASCII equivalents
    // ============================================================
    private static final Map<Character, Character> HOMOGLYPH_MAP = new HashMap<Character, Character>() {{
        // Digits that look like letters
        put('0', 'o');
        put('1', 'l');  // also i
        put('3', 'e');
        put('4', 'a');
        put('5', 's');
        put('6', 'g');  // also b
        put('7', 't');  // also l
        put('8', 'b');
        put('9', 'g');
        // Unicode / Cyrillic lookalikes
        put('а', 'a');  put('е', 'e');  put('о', 'o');  put('р', 'p');
        put('с', 'c');  put('у', 'y');  put('х', 'x');  put('і', 'i');
        put('ԁ', 'd');  put('ɡ', 'g');  put('ʏ', 'y');  put('ʟ', 'l');
        // Accented / extended Latin
        put('á', 'a');  put('à', 'a');  put('â', 'a');  put('ä', 'a');
        put('é', 'e');  put('è', 'e');  put('ê', 'e');  put('ë', 'e');
        put('í', 'i');  put('ì', 'i');  put('î', 'i');  put('ï', 'i');
        put('ó', 'o');  put('ò', 'o');  put('ô', 'o');  put('ö', 'o');
        put('ú', 'u');  put('ù', 'u');  put('û', 'u');  put('ü', 'u');
        put('ý', 'y');  put('ñ', 'n');  put('ç', 'c');  put('ß', 's');
        // Extra common swaps
        put('l', 'i');  // lowercase L ↔ i (both ways handled in normalisation)
        put('|', 'i');
        put('!', 'i');
        put('v', 'u');  // rare but seen in phishing
        put('@', 'a');
        put('$', 's');
        put('+', 't');
    }};

    // ============================================================
    //  TRUSTED BRAND DEFINITIONS  (domain → canonical name)
    //  Each entry specifies the EXACT legitimate domain(s).
    // ============================================================
    private static final Map<String, BrandInfo> TRUSTED_BRAND_MAP = new HashMap<String, BrandInfo>() {{
        put("google",      new BrandInfo("google",      "google.com",      new String[]{"google.co.in","google.co.uk","google.com.au","accounts.google.com","mail.google.com","drive.google.com","docs.google.com","maps.google.com"}));
        put("gmail",       new BrandInfo("Gmail",       "gmail.com",       new String[]{"mail.google.com"}));
        put("youtube",     new BrandInfo("YouTube",     "youtube.com",     new String[]{"youtu.be","m.youtube.com"}));
        put("facebook",    new BrandInfo("Facebook",    "facebook.com",    new String[]{"m.facebook.com","fb.com","messenger.com"}));
        put("instagram",   new BrandInfo("Instagram",   "instagram.com",   new String[]{"m.instagram.com"}));
        put("twitter",     new BrandInfo("Twitter/X",   "twitter.com",     new String[]{"x.com","t.co"}));
        put("amazon",      new BrandInfo("Amazon",      "amazon.com",      new String[]{"amazon.in","amazon.co.uk","amazon.de","aws.amazon.com","smile.amazon.com"}));
        put("paypal",      new BrandInfo("PayPal",      "paypal.com",      new String[]{"paypal.me"}));
        put("apple",       new BrandInfo("Apple",       "apple.com",       new String[]{"icloud.com","appleid.apple.com","support.apple.com"}));
        put("microsoft",   new BrandInfo("Microsoft",   "microsoft.com",   new String[]{"live.com","hotmail.com","outlook.com","office.com","login.microsoftonline.com","onedrive.live.com"}));
        put("netflix",     new BrandInfo("Netflix",     "netflix.com",     new String[]{}));
        put("linkedin",    new BrandInfo("LinkedIn",    "linkedin.com",    new String[]{"lnkd.in"}));
        put("ebay",        new BrandInfo("eBay",        "ebay.com",        new String[]{"ebay.co.uk","ebay.in"}));
        put("spotify",     new BrandInfo("Spotify",     "spotify.com",     new String[]{"open.spotify.com"}));
        put("dropbox",     new BrandInfo("Dropbox",     "dropbox.com",     new String[]{"dropboxusercontent.com"}));
        put("github",      new BrandInfo("GitHub",      "github.com",      new String[]{"raw.githubusercontent.com","gist.github.com"}));
        put("reddit",      new BrandInfo("Reddit",      "reddit.com",      new String[]{"redd.it","old.reddit.com"}));
        put("wikipedia",   new BrandInfo("Wikipedia",   "wikipedia.org",   new String[]{}));
        put("adobe",       new BrandInfo("Adobe",       "adobe.com",       new String[]{"adobecloud.com"}));
        put("yahoo",       new BrandInfo("Yahoo",       "yahoo.com",       new String[]{"yahoo.co.in","yahoo.co.uk"}));
        put("whatsapp",    new BrandInfo("WhatsApp",    "whatsapp.com",    new String[]{"web.whatsapp.com"}));
        put("telegram",    new BrandInfo("Telegram",    "telegram.org",    new String[]{"t.me"}));
        put("zoom",        new BrandInfo("Zoom",        "zoom.us",         new String[]{"zoom.com"}));
        put("shopify",     new BrandInfo("Shopify",     "shopify.com",     new String[]{}));
        put("wordpress",   new BrandInfo("WordPress",   "wordpress.com",   new String[]{"wordpress.org"}));
        put("binance",     new BrandInfo("Binance",     "binance.com",     new String[]{}));
        put("coinbase",    new BrandInfo("Coinbase",    "coinbase.com",    new String[]{}));
        put("chase",       new BrandInfo("Chase Bank",  "chase.com",       new String[]{}));
        put("wellsfargo",  new BrandInfo("Wells Fargo", "wellsfargo.com",  new String[]{}));
        put("citibank",    new BrandInfo("Citibank",    "citi.com",        new String[]{"citibank.com"}));
        put("bankofamerica",new BrandInfo("Bank of America","bankofamerica.com",new String[]{}));
        put("hdfc",        new BrandInfo("HDFC Bank",   "hdfcbank.com",    new String[]{}));
        put("icici",       new BrandInfo("ICICI Bank",  "icicibank.com",   new String[]{}));
        put("sbi",         new BrandInfo("SBI",         "sbi.co.in",       new String[]{"onlinesbi.com"}));
        put("steam",       new BrandInfo("Steam",       "steampowered.com",new String[]{"store.steampowered.com"}));
        put("epicgames",   new BrandInfo("Epic Games",  "epicgames.com",   new String[]{}));
        put("dhl",         new BrandInfo("DHL",         "dhl.com",         new String[]{}));
        put("fedex",       new BrandInfo("FedEx",       "fedex.com",       new String[]{}));
        put("ups",         new BrandInfo("UPS",         "ups.com",         new String[]{}));
        put("irs",         new BrandInfo("IRS",         "irs.gov",         new String[]{}));
        put("uidai",       new BrandInfo("UIDAI",       "uidai.gov.in",    new String[]{}));
        put("incometax",   new BrandInfo("Income Tax India","incometax.gov.in",new String[]{}));
    }};

    // ============================================================
    //  Keyboard-adjacency map for typo detection
    // ============================================================
    private static final Map<Character, String> KEYBOARD_ADJACENT = new HashMap<Character, String>() {{
        put('q', "wa");   put('w', "qeasd"); put('e', "wrsd");  put('r', "etdf");
        put('t', "ryfg"); put('y', "tugh");  put('u', "yihj");  put('i', "uojk");
        put('o', "ipkl"); put('p', "ol");    put('a', "qwsz");  put('s', "awedxz");
        put('d', "serfcx");put('f', "drtgvc");put('g', "ftyhjb");put('h', "gyujnb");
        put('j', "huikmn");put('k', "jiolm");put('l', "kop");   put('z', "asx");
        put('x', "zsdc"); put('c', "xdfv"); put('v', "cfgb");   put('b', "vghn");
        put('n', "bhjm"); put('m', "njk");
    }};

    // URL Shorteners List
    private static final List<String> URL_SHORTENERS = Arrays.asList(
            "bit.ly", "tinyurl.com", "goo.gl", "ow.ly", "t.co", "is.gd",
            "buff.ly", "adf.ly", "bit.do", "short.io", "cutt.ly", "rebrand.ly",
            "tiny.cc", "rb.gy", "shorturl.at", "clck.ru", "s.id", "v.gd",
            "tiny.one", "hyperurl.co", "shorte.st", "bc.vc", "smarturl.it",
            "trib.al", "mtr.cool", "clickmeter.com", "snip.ly", "lnkd.in"
    );

    private static final List<String> SUSPICIOUS_TLDS = Arrays.asList(
            ".tk", ".ml", ".ga", ".cf", ".gq", ".pw", ".top", ".xyz", ".click",
            ".link", ".download", ".stream", ".science", ".party", ".loan",
            ".win", ".bid", ".racing", ".accountant", ".faith", ".cricket",
            ".review", ".date", ".trade", ".webcam", ".men", ".work", ".zip"
    );

    private static final List<String> PHISHING_KEYWORDS = Arrays.asList(
            "verify", "account", "suspended", "limited", "confirm", "update",
            "login", "signin", "secure", "banking", "paypal", "amazon",
            "apple", "microsoft", "google", "password", "billing", "payment",
            "notification", "alert", "urgent", "action", "expire", "validate",
            "restore", "unlock", "security", "verification", "authenticate",
            "refund", "claim", "prize", "winner", "congratulations"
    );

    // ============================================================
    //  BRAND INFO HELPER CLASS
    // ============================================================
    private static class BrandInfo {
        final String displayName;
        final String primaryDomain;
        final Set<String> officialSubdomains;

        BrandInfo(String displayName, String primaryDomain, String[] extraDomains) {
            this.displayName = displayName;
            this.primaryDomain = primaryDomain;
            this.officialSubdomains = new HashSet<>(Arrays.asList(extraDomains));
        }

        /** Returns true when the given host is a known-legitimate domain for this brand */
        boolean isLegitimate(String host) {
            if (host.equals(primaryDomain) || host.endsWith("." + primaryDomain)) return true;
            for (String d : officialSubdomains) {
                if (host.equals(d) || host.endsWith("." + d)) return true;
            }
            return false;
        }
    }

    // ============================================================
    //  ADVANCED PHISHING ANALYSIS RESULT
    // ============================================================
    private static class PhishingAnalysis {
        boolean isPhishing = false;
        String detectedBrand = null;
        String technique = null;      // e.g. "Homoglyph substitution", "Subdomain abuse"
        String normalizedDomain = null;
        String similarityDetail = null;
        int confidence = 0;           // 0–100

        /** Human-readable summary */
        String getSummary() {
            if (!isPhishing) return null;
            return String.format("Impersonating %s via %s (Confidence: %d%%)\nDetected: %s",
                    detectedBrand, technique, confidence, similarityDetail);
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_check_link);

        initializeFirebase();
        initializeViews();
        setupToolbar();
        setupClickListeners();
        setupWebView();
        fetchWhoisApiKey();
    }

    private void initializeFirebase() {
        databaseReference = FirebaseDatabase.getInstance().getReference();
    }

    private void fetchWhoisApiKey() {
        databaseReference.child("api").child("whoisAPI")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (snapshot.exists()) {
                            whoisApiKey = snapshot.getValue(String.class);
                        } else {
                            Toast.makeText(CheckLinkActivity.this,
                                    "API configuration error.", Toast.LENGTH_SHORT).show();
                        }
                    }
                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Toast.makeText(CheckLinkActivity.this,
                                "Failed to load API configuration", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void initializeViews() {
        toolbar = findViewById(R.id.toolbar);
        urlInputLayout = findViewById(R.id.urlInputLayout);
        etUrl = findViewById(R.id.etUrl);
        btnPaste = findViewById(R.id.btnPaste);
        btnCheckUrl = findViewById(R.id.btnCheckUrl);
        loadingLayout = findViewById(R.id.loadingLayout);
        resultsContainer = findViewById(R.id.resultsContainer);
        tvLoadingMessage = findViewById(R.id.tvLoadingMessage);

        cardExpandedUrl = findViewById(R.id.cardExpandedUrl);
        tvExpandedUrl = findViewById(R.id.tvExpandedUrl);

        cardSafetyStatus = findViewById(R.id.cardSafetyStatus);
        ivSafetyIcon = findViewById(R.id.ivSafetyIcon);
        tvSafetyStatus = findViewById(R.id.tvSafetyStatus);
        tvSafetyMessage = findViewById(R.id.tvSafetyMessage);

        tvDomain = findViewById(R.id.tvDomain);
        tvProtocol = findViewById(R.id.tvProtocol);
        tvTld = findViewById(R.id.tvTld);
        tvPath = findViewById(R.id.tvPath);
        layoutPath = findViewById(R.id.layoutPath);

        cardWhoisInfo = findViewById(R.id.cardWhoisInfo);
        tvRegistrar = findViewById(R.id.tvRegistrar);
        tvCreationDate = findViewById(R.id.tvCreationDate);
        tvExpiryDate = findViewById(R.id.tvExpiryDate);
        tvDomainAge = findViewById(R.id.tvDomainAge);
        tvNameServers = findViewById(R.id.tvNameServers);
        tvDomainStatus = findViewById(R.id.tvDomainStatus);
        tvWhoisError = findViewById(R.id.tvWhoisError);
        layoutRegistrar = findViewById(R.id.layoutRegistrar);
        layoutCreation = findViewById(R.id.layoutCreation);
        layoutExpiry = findViewById(R.id.layoutExpiry);
        layoutAge = findViewById(R.id.layoutAge);
        layoutNameServers = findViewById(R.id.layoutNameServers);
        layoutStatus = findViewById(R.id.layoutStatus);
        layoutWhoisError = findViewById(R.id.layoutWhoisError);

        tvUpdatedDate = findViewById(R.id.tvUpdatedDate);
        tvRegistrantOrg = findViewById(R.id.tvRegistrantOrg);
        tvRegistrantCountry = findViewById(R.id.tvRegistrantCountry);
        tvAdminContact = findViewById(R.id.tvAdminContact);
        tvTechContact = findViewById(R.id.tvTechContact);
        layoutUpdated = findViewById(R.id.layoutUpdated);
        layoutRegistrantOrg = findViewById(R.id.layoutRegistrantOrg);
        layoutRegistrantCountry = findViewById(R.id.layoutRegistrantCountry);
        layoutAdmin = findViewById(R.id.layoutAdmin);
        layoutTech = findViewById(R.id.layoutTech);

        cardWebsiteInfo = findViewById(R.id.cardWebsiteInfo);
        tvPageTitle = findViewById(R.id.tvPageTitle);
        tvServerInfo = findViewById(R.id.tvServerInfo);
        tvSslInfo = findViewById(R.id.tvSslInfo);
        tvRedirectCount = findViewById(R.id.tvRedirectCount);
        layoutTitle = findViewById(R.id.layoutTitle);
        layoutServer = findViewById(R.id.layoutServer);
        layoutSsl = findViewById(R.id.layoutSsl);
        layoutRedirects = findViewById(R.id.layoutRedirects);

        tvContentType = findViewById(R.id.tvContentType);
        tvResponseTime = findViewById(R.id.tvResponseTime);
        tvFinalUrl = findViewById(R.id.tvFinalUrl);
        layoutContentType = findViewById(R.id.layoutContentType);
        layoutResponseTime = findViewById(R.id.layoutResponseTime);
        layoutFinalUrl = findViewById(R.id.layoutFinalUrl);

        cardRiskFactors = findViewById(R.id.cardRiskFactors);
        riskFactorsContainer = findViewById(R.id.riskFactorsContainer);

        cardWebPreview = findViewById(R.id.cardWebPreview);
        webPreview = findViewById(R.id.webPreview);
        webPreviewBlocker = findViewById(R.id.webPreviewBlocker);
        tvPreviewStatus = findViewById(R.id.tvPreviewStatus);

        cardRedirectChain = findViewById(R.id.cardRedirectChain);
        redirectChainContainer = findViewById(R.id.redirectChainContainer);
    }

    private void setupToolbar() {
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupClickListeners() {
        btnPaste.setOnClickListener(v -> pasteFromClipboard());
        btnCheckUrl.setOnClickListener(v -> checkUrl());
    }

    private void setupWebView() {
        if (webPreview == null) return;
        WebSettings ws = webPreview.getSettings();
        ws.setJavaScriptEnabled(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);

        webPreview.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, Bitmap favicon) { tvPreviewStatus.setText("Loading preview..."); }
            @Override public void onPageFinished(WebView v, String url) { tvPreviewStatus.setText("Website Preview (Read-Only Mode)"); }
            @Override public void onReceivedError(WebView v, int errorCode, String description, String failingUrl) {
                tvPreviewStatus.setText("Preview Unavailable");
                v.loadData("<html><body style='background:#f5f5f5;padding:40px;text-align:center;font-family:sans-serif;'><div style='color:#666;'><h3 style='color:#333;margin-bottom:10px;'>Unable to Load Preview</h3><p style='font-size:14px;'>" + description + "</p></div></body></html>", "text/html", "UTF-8");
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; }
        });

        if (webPreviewBlocker != null) {
            webPreviewBlocker.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_UP)
                    Toast.makeText(CheckLinkActivity.this, "Preview is read-only.", Toast.LENGTH_SHORT).show();
                return true;
            });
        }
    }

    // ============================================================
    //  PASTE / URL HELPERS
    // ============================================================
    private void pasteFromClipboard() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            String pastedText = clipboard.getPrimaryClip().getItemAt(0).getText().toString().trim();
            String extracted = extractUrlFromText(pastedText);
            if (extracted != null) {
                etUrl.setText(extracted);
                Toast.makeText(this, "URL extracted", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "No valid URL found in clipboard", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show();
        }
    }

    private String extractUrlFromText(String text) {
        text = text.trim().replaceAll("\\s+", " ");
        Pattern p = Pattern.compile("(https?://)?([a-zA-Z0-9-]+\\.)+[a-zA-Z0-9]{2,}(/[^\\s]*)?", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(text);
        if (m.find()) {
            String url = m.group(0);
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
            return url;
        }
        return null;
    }

    private void checkUrl() {
        String urlString = etUrl.getText().toString().trim();
        if (TextUtils.isEmpty(urlString)) { urlInputLayout.setError("Please enter a URL"); return; }
        if (TextUtils.isEmpty(whoisApiKey)) { Toast.makeText(this, "API key not loaded. Please wait.", Toast.LENGTH_SHORT).show(); return; }
        urlInputLayout.setError(null);
        urlString = normalizeUrl(urlString);
        if (!isValidUrl(urlString)) { urlInputLayout.setError("Invalid URL format"); return; }
        new UrlAnalysisTask().execute(urlString);
    }

    private String normalizeUrl(String url) {
        url = url.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
        return url;
    }

    private boolean isValidUrl(String urlString) {
        try {
            URL url = new URL(urlString);
            String host = url.getHost();
            return host.contains(".") && !host.replaceAll("\\.", "").isEmpty();
        } catch (MalformedURLException e) { return false; }
    }

    // ============================================================
    //  ASYNC ANALYSIS TASK
    // ============================================================
    private class UrlAnalysisTask extends AsyncTask<String, String, UrlAnalysisResult> {

        @Override protected void onPreExecute() {
            loadingLayout.setVisibility(View.VISIBLE);
            resultsContainer.setVisibility(View.GONE);
            if (cardWebPreview != null) cardWebPreview.setVisibility(View.GONE);
            if (cardRedirectChain != null) cardRedirectChain.setVisibility(View.GONE);
            tvLoadingMessage.setText("🔍 Initializing security scan...");
        }

        @Override
        protected UrlAnalysisResult doInBackground(String... params) {
            String originalUrl = params[0];
            UrlAnalysisResult result = new UrlAnalysisResult();
            result.originalUrl = originalUrl;

            try {
                URL url = new URL(originalUrl);
                String host = url.getHost().toLowerCase();

                result.domain   = host;
                result.protocol = url.getProtocol();
                result.path     = url.getPath();
                result.tld      = extractTld(host);
                result.redirectChain = new ArrayList<>();
                result.isShortened   = isShortenerDomain(host);

                // 1. Follow redirect chain
                publishProgress("Analyzing redirects and following URL chain...");
                ExpandedUrlInfo expandInfo = expandAndAnalyzeUrl(originalUrl, result.redirectChain);
                result.expandedUrl   = expandInfo.finalUrl;
                result.redirectCount = expandInfo.redirectCount;
                result.responseTime  = expandInfo.responseTime;
                result.contentType   = expandInfo.contentType;
                result.sslError      = expandInfo.sslError;

                // 2. Update to final URL
                if (result.expandedUrl != null && !result.expandedUrl.equals(originalUrl)) {
                    try {
                        url  = new URL(result.expandedUrl);
                        host = url.getHost().toLowerCase();
                        result.domain   = host;
                        result.protocol = url.getProtocol();
                        result.path     = url.getPath();
                        result.tld      = extractTld(host);
                        result.finalUrl = result.expandedUrl;
                    } catch (MalformedURLException e) {
                        result.finalUrl = originalUrl;
                    }
                } else {
                    result.finalUrl = originalUrl;
                }

                // 3. *** ADVANCED PHISHING DETECTION ***
                publishProgress("Running advanced brand-impersonation analysis...");
                result.phishingAnalysis = performAdvancedPhishingAnalysis(result.domain, url);

                // 4. Fetch website metadata
                publishProgress("Fetching website metadata...");
                result.websiteInfo = fetchWebsiteMetadata(result.finalUrl);
                result.websiteInfo.responseTime = result.responseTime;
                result.websiteInfo.contentType  = result.contentType;
                result.websiteInfo.sslError     = result.sslError;

                // 5. Fetch WHOIS
                publishProgress("Retrieving WHOIS data...");
                result.whoisInfo = fetchWhoisDataFromAPI(host);
                result.hasValidTLD = !result.whoisInfo.isInvalidDomain;

                // 6. Risk analysis
                publishProgress("Running comprehensive security analysis...");
                result.riskFactors = analyzeRisks(url, result);

                // 7. Safety level + phishing score
                result.safetyLevel  = determineSafetyLevel(result);
                result.phishingScore = calculatePhishingScore(result);

            } catch (Exception e) {
                result.error = "Analysis Error: " + e.getMessage();
                Log.e(TAG, "Analysis error", e);
            }

            return result;
        }

        @Override protected void onProgressUpdate(String... values) { tvLoadingMessage.setText(values[0]); }

        @Override
        protected void onPostExecute(UrlAnalysisResult result) {
            loadingLayout.setVisibility(View.GONE);
            if (result.error != null) { Toast.makeText(CheckLinkActivity.this, result.error, Toast.LENGTH_LONG).show(); return; }
            displayResults(result);
            if (result.redirectChain != null && result.redirectChain.size() > 1) displayRedirectChain(result.redirectChain);
            if (result.safetyLevel != SafetyLevel.DANGEROUS && !TextUtils.isEmpty(result.finalUrl)) loadWebPreview(result.finalUrl);
        }
    }

    // ============================================================
    //  *** ADVANCED PHISHING ANALYSIS ENGINE ***
    // ============================================================

    /**
     * Master entry-point. Runs all phishing-detection sub-checks on the
     * given host and returns a structured PhishingAnalysis object.
     */
    private PhishingAnalysis performAdvancedPhishingAnalysis(String host, URL fullUrl) {
        // Strip www. prefix for cleaner matching
        String cleanHost = host.startsWith("www.") ? host.substring(4) : host;

        PhishingAnalysis best = new PhishingAnalysis(); // default: not phishing

        for (Map.Entry<String, BrandInfo> entry : TRUSTED_BRAND_MAP.entrySet()) {
            BrandInfo brand = entry.getValue();

            // Skip if this IS the legitimate domain
            if (brand.isLegitimate(cleanHost)) continue;

            // ---- Run all detection techniques ----
            PhishingAnalysis a;

            // 1. Homoglyph / character-substitution
            a = checkHomoglyphSubstitution(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 2. Subdomain brand injection  (brand.attacker.com)
            a = checkSubdomainInjection(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 3. Brand in path only (not domain)
            a = checkBrandInPath(cleanHost, fullUrl.getPath(), brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 4. Levenshtein / edit-distance typosquatting
            a = checkEditDistance(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 5. Extra keyword stuffing  (google-login-verify.com)
            a = checkKeywordStuffing(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 6. Inserted delimiters  (g-o-o-g-l-e.com, pay.pal.net)
            a = checkDelimiterInsertion(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;

            // 7. Combined TLD trick  (googl.es, faceb.ook.com)
            a = checkTldTrick(cleanHost, brand);
            if (a.isPhishing && a.confidence > best.confidence) best = a;
        }

        Log.d(TAG, "Phishing analysis for " + host + ": " + (best.isPhishing ? best.getSummary() : "CLEAN"));
        return best;
    }

    // ---- 1. Homoglyph substitution  (g00gle.com → google.com) ----
    private PhishingAnalysis checkHomoglyphSubstitution(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String hostCore = stripTld(host);
        String brandCore = stripTld(brand.primaryDomain);

        String normalized = normalizeHomoglyphs(hostCore);

        if (normalized.equals(brandCore) && !hostCore.equals(brandCore)) {
            result.isPhishing       = true;
            result.detectedBrand    = brand.displayName;
            result.technique        = "Homoglyph / character substitution";
            result.normalizedDomain = host;
            result.confidence       = 95;

            // Show which chars were swapped
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < hostCore.length() && i < brandCore.length(); i++) {
                char orig = hostCore.charAt(i);
                char norm = normalized.length() > i ? normalized.charAt(i) : orig;
                if (orig != norm) {
                    detail.append(String.format("'%c' → '%c'  ", orig, norm));
                }
            }
            result.similarityDetail = hostCore + " normalizes to " + normalized
                    + (detail.length() > 0 ? "\nSubstitutions: " + detail.toString().trim() : "");
        }
        return result;
    }

    // ---- 2. Subdomain injection  (google.attacker.com) ----
    private PhishingAnalysis checkSubdomainInjection(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String brandCore = stripTld(brand.primaryDomain); // e.g. "google"

        // Check if brand name (or its homoglyph form) appears as a subdomain
        String[] parts = host.split("\\.");
        for (int i = 0; i < parts.length - 2; i++) {   // subdomains only (not SLD+TLD)
            String part = parts[i];
            String normPart = normalizeHomoglyphs(part);
            if (normPart.equals(brandCore) || part.equals(brandCore)) {
                result.isPhishing    = true;
                result.detectedBrand = brand.displayName;
                result.technique     = "Brand name injected as subdomain";
                result.confidence    = 85;
                result.similarityDetail = "'" + brand.displayName + "' appears as subdomain of: "
                        + String.join(".", Arrays.copyOfRange(parts, i + 1, parts.length));
                break;
            }
        }
        return result;
    }

    // ---- 3. Brand in URL path but NOT in domain ----
    private PhishingAnalysis checkBrandInPath(String host, String path, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        if (TextUtils.isEmpty(path)) return result;

        String brandCore = stripTld(brand.primaryDomain);
        String normPath  = normalizeHomoglyphs(path.toLowerCase());

        // Only flag if brand is NOT in the domain (genuine mismatch)
        if (normPath.contains(brandCore) && !normalizeHomoglyphs(host).contains(brandCore)) {
            result.isPhishing    = true;
            result.detectedBrand = brand.displayName;
            result.technique     = "Brand name hidden in URL path";
            result.confidence    = 75;
            result.similarityDetail = "'" + brand.displayName + "' found in path: " + path;
        }
        return result;
    }

    // ---- 4. Levenshtein edit-distance typosquatting ----
    private PhishingAnalysis checkEditDistance(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String hostCore  = stripTld(host);
        String brandCore = stripTld(brand.primaryDomain);

        // Only compare hosts of similar length (±3 chars)
        if (Math.abs(hostCore.length() - brandCore.length()) > 3) return result;
        if (hostCore.length() < 4) return result;

        int dist = levenshteinDistance(hostCore, brandCore);

        // Threshold: 1-2 edits for short names, up to 3 for longer
        int threshold = brandCore.length() <= 6 ? 2 : (brandCore.length() <= 9 ? 2 : 3);

        if (dist > 0 && dist <= threshold) {
            // Extra check: must share at least 60% of characters
            double similarity = 1.0 - ((double) dist / Math.max(hostCore.length(), brandCore.length()));
            if (similarity >= 0.6) {
                result.isPhishing    = true;
                result.detectedBrand = brand.displayName;
                result.technique     = "Typosquatting (edit-distance " + dist + ")";
                result.confidence    = (int) (similarity * 90);
                result.similarityDetail = hostCore + " differs from " + brandCore
                        + " by " + dist + " character" + (dist > 1 ? "s" : "")
                        + " (" + String.format("%.0f", similarity * 100) + "% similar)";
            }
        }
        return result;
    }

    // ---- 5. Keyword stuffing  (google-login.com, paypal-secure.net) ----
    private PhishingAnalysis checkKeywordStuffing(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String hostCore  = stripTld(host).toLowerCase();
        String brandCore = stripTld(brand.primaryDomain).toLowerCase();

        // Domain contains brand name PLUS suspicious words but is NOT the real domain
        if (hostCore.contains(brandCore)) {
            List<String> foundKeywords = new ArrayList<>();
            for (String kw : PHISHING_KEYWORDS) {
                if (hostCore.contains(kw) && !kw.equals(brandCore)) {
                    foundKeywords.add(kw);
                }
            }
            // Also flag if brand + extra text (e.g. google-support.xyz)
            if (!foundKeywords.isEmpty() || (hostCore.contains(brandCore) && hostCore.length() > brandCore.length() + 1)) {
                result.isPhishing    = true;
                result.detectedBrand = brand.displayName;
                result.technique     = "Brand + keyword stuffing";
                result.confidence    = foundKeywords.isEmpty() ? 65 : 80;
                result.similarityDetail = "'" + brand.displayName + "' combined with: "
                        + (foundKeywords.isEmpty() ? "extra text" : TextUtils.join(", ", foundKeywords));
            }
        }
        return result;
    }

    // ---- 6. Delimiter insertion  (g-o-o-g-l-e.com, pay.pal.net) ----
    private PhishingAnalysis checkDelimiterInsertion(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String brandCore = stripTld(brand.primaryDomain);

        // Remove all hyphens and dots then compare
        String stripped = host.replaceAll("[\\-.]", "");
        // Strip TLD characters too
        String strippedNorm = normalizeHomoglyphs(stripped);

        if (strippedNorm.startsWith(brandCore) || strippedNorm.equals(brandCore)
                || (strippedNorm.contains(brandCore) && strippedNorm.length() <= brandCore.length() + 5)) {
            // Confirm there ARE delimiters inserted
            if (host.contains("-") && host.contains(brandCore.substring(0, 1))) {
                result.isPhishing    = true;
                result.detectedBrand = brand.displayName;
                result.technique     = "Delimiter insertion (hyphens/dots between brand letters)";
                result.confidence    = 88;
                result.similarityDetail = "Hyphens/dots inserted into '" + brand.displayName + "': " + host;
            }
        }
        return result;
    }

    // ---- 7. TLD trick  (googl.es, amazon.co-deals.com) ----
    private PhishingAnalysis checkTldTrick(String host, BrandInfo brand) {
        PhishingAnalysis result = new PhishingAnalysis();
        String brandCore = stripTld(brand.primaryDomain); // e.g. "google"
        String hostFull  = host.replaceAll("\\.", "");     // "googles" from "googl.es"

        if (normalizeHomoglyphs(hostFull).startsWith(brandCore) && !host.equals(brand.primaryDomain)) {
            // Length guard: host without dots should be close to brandCore length
            if (hostFull.length() <= brandCore.length() + 3 && hostFull.length() >= brandCore.length()) {
                result.isPhishing    = true;
                result.detectedBrand = brand.displayName;
                result.technique     = "TLD-trick (brand name split across domain+TLD)";
                result.confidence    = 82;
                result.similarityDetail = "'" + brand.displayName + "' constructed via: " + host;
            }
        }
        return result;
    }

    // ============================================================
    //  STRING UTILITY METHODS
    // ============================================================

    /** Replaces homoglyphs (0→o, 3→e, Cyrillic, etc.) in a string */
    private String normalizeHomoglyphs(String input) {
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            char lower = Character.toLowerCase(c);
            sb.append(HOMOGLYPH_MAP.getOrDefault(lower, lower));
        }
        return sb.toString();
    }

    /** Strips the TLD from a domain core  (e.g. "google.com" → "google") */
    private String stripTld(String domain) {
        int lastDot = domain.lastIndexOf('.');
        return lastDot > 0 ? domain.substring(0, lastDot) : domain;
    }

    /** Standard Levenshtein edit distance */
    private int levenshteinDistance(String a, String b) {
        int la = a.length(), lb = b.length();
        int[][] dp = new int[la + 1][lb + 1];
        for (int i = 0; i <= la; i++) dp[i][0] = i;
        for (int j = 0; j <= lb; j++) dp[0][j] = j;
        for (int i = 1; i <= la; i++) {
            for (int j = 1; j <= lb; j++) {
                int cost = (a.charAt(i - 1) == b.charAt(j - 1)) ? 0 : 1;
                dp[i][j] = Math.min(dp[i - 1][j] + 1,
                        Math.min(dp[i][j - 1] + 1,
                                dp[i - 1][j - 1] + cost));
            }
        }
        return dp[la][lb];
    }

    // ============================================================
    //  RISK FACTOR ANALYSIS  (augmented with phishing analysis)
    // ============================================================
    private List<String> analyzeRisks(URL url, UrlAnalysisResult result) {
        List<String> risks = new ArrayList<>();

        String host     = url.getHost().toLowerCase();
        String protocol = url.getProtocol().toLowerCase();
        String fullUrl  = url.toString().toLowerCase();

        // *** ADVANCED PHISHING RESULT ***
        if (result.phishingAnalysis != null && result.phishingAnalysis.isPhishing) {
            PhishingAnalysis pa = result.phishingAnalysis;
            risks.add("CRITICAL: Brand impersonation detected – " + pa.detectedBrand
                    + "\nTechnique: " + pa.technique
                    + "\nDetail: " + pa.similarityDetail
                    + "\nConfidence: " + pa.confidence + "%");
        }

        // Invalid domain
        if (!result.hasValidTLD || (result.whoisInfo != null && result.whoisInfo.isInvalidDomain)) {
            risks.add("CRITICAL: Invalid/Unregistered Domain or TLD");
        }

        // SSL/HTTPS
        if (!protocol.equals("https")) risks.add("No HTTPS encryption");
        if (result.websiteInfo != null && result.websiteInfo.sslError) risks.add("SSL Certificate Error");

        // Suspicious TLD
        if (SUSPICIOUS_TLDS.contains(result.tld)) risks.add("High-risk TLD (" + result.tld + ")");

        // IP address
        if (isIpAddress(host)) risks.add("IP address used instead of domain name");

        // Excessive subdomains
        String[] parts = host.split("\\.");
        if (parts.length > 4) risks.add("Excessive subdomains (" + parts.length + " levels)");

        // Phishing keywords
        for (String kw : PHISHING_KEYWORDS) {
            if (fullUrl.contains(kw) && !isKnownDomain(host)) {
                risks.add("Phishing keyword in URL: '" + kw + "'");
                break;
            }
        }

        // Suspicious chars
        if (containsSuspiciousCharacters(host)) risks.add("Non-standard characters in domain");

        // New domain
        if (result.whoisInfo != null && result.whoisInfo.domainAge != null) {
            if (result.whoisInfo.domainAge.contains("day") ||
                    (result.whoisInfo.domainAge.contains("month") && extractNumber(result.whoisInfo.domainAge) < 6)) {
                risks.add("Very new domain (high risk)");
            }
        }

        // Excessive redirects
        if (result.redirectCount > 3) risks.add("Excessive redirects (" + result.redirectCount + " hops)");

        // URL shortener
        if (result.isShortened) risks.add("URL shortener detected");

        // Non-standard port
        if (url.getPort() != -1 && url.getPort() != 80 && url.getPort() != 443)
            risks.add("Non-standard port: " + url.getPort());

        // Long URL
        if (fullUrl.length() > 150) risks.add("Suspiciously long URL (" + fullUrl.length() + " chars)");

        // @ symbol
        if (fullUrl.contains("@")) risks.add("Contains '@' symbol (credential phishing technique)");

        // Dangerous file type
        if (result.path != null) {
            for (String ext : new String[]{".exe",".scr",".bat",".cmd",".vbs",".js",".jar",".apk",".msi",".zip"}) {
                if (result.path.toLowerCase().endsWith(ext)) { risks.add("Dangerous file type: " + ext); break; }
            }
        }

        // Login form + other risks
        if (result.websiteInfo != null && result.websiteInfo.hasLoginForm && risks.size() > 0)
            risks.add("Login form detected on suspicious site");

        // External form submission
        if (result.websiteInfo != null && result.websiteInfo.hasExternalForms)
            risks.add("Form submits to external domain");

        return risks;
    }

    // ============================================================
    //  PHISHING SCORE  (augmented)
    // ============================================================
    private int calculatePhishingScore(UrlAnalysisResult result) {
        int score = 0;

        // Advanced phishing analysis score
        if (result.phishingAnalysis != null && result.phishingAnalysis.isPhishing) {
            score += (int)(result.phishingAnalysis.confidence * 0.5); // up to 47 pts
        }

        if (!result.hasValidTLD || (result.whoisInfo != null && result.whoisInfo.isInvalidDomain)) score += 40;

        for (String risk : result.riskFactors) {
            if (risk.contains("CRITICAL") || risk.contains("IP Address") || risk.contains("@")) score += 15;
            else if (risk.contains("impersonation") || risk.contains("Homoglyph") || risk.contains("Typosquatting")) score += 20;
            else if (risk.contains("new domain") || risk.contains("High-risk TLD")) score += 10;
            else if (risk.contains("shortener") || risk.contains("SSL")) score += 8;
            else score += 5;
        }

        if (result.whoisInfo != null && result.whoisInfo.domainAge != null) {
            if (result.whoisInfo.domainAge.contains("day")) score += 15;
            else if (result.whoisInfo.domainAge.contains("month")) {
                int m = extractNumber(result.whoisInfo.domainAge);
                if (m < 3) score += 12; else if (m < 6) score += 8;
            }
        }

        if (result.redirectCount > 5) score += 10; else if (result.redirectCount > 3) score += 6;

        return Math.min(score, 100);
    }

    // ============================================================
    //  SAFETY LEVEL DETERMINATION  (augmented)
    // ============================================================
    private SafetyLevel determineSafetyLevel(UrlAnalysisResult result) {
        if (!result.hasValidTLD || (result.whoisInfo != null && result.whoisInfo.isInvalidDomain))
            return SafetyLevel.DANGEROUS;

        // High-confidence phishing = DANGEROUS
        if (result.phishingAnalysis != null && result.phishingAnalysis.isPhishing && result.phishingAnalysis.confidence >= 80)
            return SafetyLevel.DANGEROUS;

        // Medium-confidence phishing = CAUTION
        if (result.phishingAnalysis != null && result.phishingAnalysis.isPhishing && result.phishingAnalysis.confidence >= 50)
            return SafetyLevel.CAUTION;

        boolean hasCritical = false;
        for (String risk : result.riskFactors) {
            if (risk.contains("CRITICAL") || risk.contains("IP address") ||
                    risk.contains("@") || risk.contains("credential phishing")) {
                hasCritical = true; break;
            }
        }

        int riskCount = result.riskFactors.size();
        if (result.phishingScore >= 50 || hasCritical || riskCount >= 5) return SafetyLevel.DANGEROUS;
        if (result.phishingScore >= 25 || riskCount >= 2) return SafetyLevel.CAUTION;
        if (riskCount == 1) return SafetyLevel.CAUTION;
        return SafetyLevel.SAFE;
    }

    // ============================================================
    //  REDIRECT EXPANSION
    // ============================================================
    private ExpandedUrlInfo expandAndAnalyzeUrl(String startUrl, List<String> redirectChain) {
        ExpandedUrlInfo info = new ExpandedUrlInfo();
        info.finalUrl = startUrl;
        HttpURLConnection connection = null;
        String currentUrl = startUrl;
        long startTime = System.currentTimeMillis();
        redirectChain.add(startUrl);

        try {
            for (int i = 0; i < 15; i++) {
                URL url = new URL(currentUrl);
                connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setRequestMethod("HEAD");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.setRequestProperty("User-Agent", "Mozilla/5.0");
                connection.setRequestProperty("Accept", "*/*");

                int code = connection.getResponseCode();
                if (i == 0) { String ct = connection.getContentType(); if (ct != null) info.contentType = ct; }

                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    info.redirectCount++;
                    String location = connection.getHeaderField("Location");
                    if (location == null || location.isEmpty()) break;
                    if (!location.startsWith("http")) location = new URL(new URL(currentUrl), location).toString();
                    currentUrl = location;
                    info.finalUrl = location;
                    redirectChain.add(location);
                    connection.disconnect(); connection = null;
                    Thread.sleep(200);
                } else break;
            }
            info.responseTime = System.currentTimeMillis() - startTime;
        } catch (SSLHandshakeException e) {
            info.sslError = true;
            info.responseTime = System.currentTimeMillis() - startTime;
        } catch (Exception e) {
            info.responseTime = System.currentTimeMillis() - startTime;
        } finally {
            if (connection != null) connection.disconnect();
        }
        return info;
    }

    // ============================================================
    //  WHOIS FETCH
    // ============================================================
    private WhoisInfo fetchWhoisDataFromAPI(String domain) {
        WhoisInfo info = new WhoisInfo();
        HttpURLConnection connection = null;
        BufferedReader reader = null;
        try {
            String rootDomain = extractRootDomain(domain);
            URL url = new URL("https://whoisjson.com/api/v1/whois?domain=" + rootDomain);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Authorization", "Token=" + whoisApiKey);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);

            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_OK) {
                reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) response.append(line);
                parseWhoisResponse(new JSONObject(response.toString()), info);
                if (TextUtils.isEmpty(info.registrar) && TextUtils.isEmpty(info.creationDate) && TextUtils.isEmpty(info.nameServers)) {
                    info.isInvalidDomain = true;
                    info.error = "INVALID DOMAIN – not registered or TLD not recognised";
                }
            } else if (code == 404 || code == 400) {
                info.isInvalidDomain = true;
                info.error = "INVALID DOMAIN – not found in registry";
            } else {
                info.error = "WHOIS API Error: HTTP " + code;
            }
        } catch (Exception e) {
            info.error = "WHOIS LOOKUP FAILED – " + e.getMessage();
        } finally {
            try { if (reader != null) reader.close(); } catch (IOException ignored) {}
            if (connection != null) connection.disconnect();
        }
        return info;
    }

    private void parseWhoisResponse(JSONObject j, WhoisInfo info) {
        try {
            String created = j.optString("created");
            if (!TextUtils.isEmpty(created) && !created.equals("null")) {
                info.creationDate = created;
                info.domainAge    = calculateDomainAge(created);
            }
            String expires = j.optString("expires");
            if (!TextUtils.isEmpty(expires) && !expires.equals("null")) info.expiryDate = expires;

            String updated = j.optString("updated");
            if (!TextUtils.isEmpty(updated) && !updated.equals("null")) info.updatedDate = updated;

            JSONObject registrar = j.optJSONObject("registrar");
            if (registrar != null) { String n = registrar.optString("name"); if (!TextUtils.isEmpty(n) && !n.equals("null")) info.registrar = n; }

            JSONObject registrant = j.optJSONObject("registrant");
            if (registrant != null) {
                String org = registrant.optString("organization"); if (!TextUtils.isEmpty(org) && !org.equals("null")) info.registrantOrg = org;
                String country = registrant.optString("country"); if (!TextUtils.isEmpty(country) && !country.equals("null")) info.registrantCountry = country;
            }

            JSONObject admin = j.optJSONObject("admin");
            if (admin != null) { String e = admin.optString("email"); if (!TextUtils.isEmpty(e) && !e.equals("null")) info.adminContact = e; }

            JSONObject tech = j.optJSONObject("tech");
            if (tech != null) { String e = tech.optString("email"); if (!TextUtils.isEmpty(e) && !e.equals("null")) info.techContact = e; }

            Object ns = j.opt("nameservers");
            if (ns instanceof org.json.JSONArray) {
                org.json.JSONArray arr = (org.json.JSONArray) ns;
                List<String> list = new ArrayList<>();
                for (int i = 0; i < Math.min(arr.length(), 5); i++) {
                    String s = arr.optString(i);
                    if (!TextUtils.isEmpty(s) && !s.equals("null")) list.add(s);
                }
                if (!list.isEmpty()) info.nameServers = TextUtils.join("\n", list);
            }

            Object status = j.opt("status");
            List<String> sl = new ArrayList<>();
            if (status instanceof org.json.JSONArray) {
                org.json.JSONArray arr = (org.json.JSONArray) status;
                for (int i = 0; i < arr.length(); i++) { String s = arr.optString(i); if (!TextUtils.isEmpty(s) && !s.equals("null")) sl.add(s); }
            } else if (status instanceof String && !((String)status).equals("null")) sl.add((String)status);
            if (!sl.isEmpty()) info.status = TextUtils.join(", ", sl);

        } catch (Exception e) { Log.e(TAG, "WHOIS parse error", e); }
    }

    // ============================================================
    //  WEBSITE METADATA
    // ============================================================
    private WebsiteInfo fetchWebsiteMetadata(String urlString) {
        WebsiteInfo info = new WebsiteInfo();
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(8000); connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            info.server = connection.getHeaderField("Server");
            info.hasSSL = urlString.startsWith("https://");

            try {
                Document doc = Jsoup.connect(urlString).userAgent("Mozilla/5.0").timeout(8000).get();
                info.pageTitle = doc.title();
                Element meta = doc.select("meta[name=description]").first();
                if (meta != null) info.description = meta.attr("content");
                info.hasLoginForm    = !doc.select("input[type=password]").isEmpty();
                info.hasExternalForms = checkExternalForms(doc, url.getHost());
            } catch (Exception ignored) {}

        } catch (Exception ignored) {}
        finally { if (connection != null) connection.disconnect(); }
        return info;
    }

    private boolean checkExternalForms(Document doc, String currentHost) {
        for (Element form : doc.select("form[action]")) {
            String action = form.attr("action");
            if (action.startsWith("http") && !action.contains(currentHost)) return true;
        }
        return false;
    }

    // ============================================================
    //  DISPLAY METHODS
    // ============================================================
    private void displayResults(UrlAnalysisResult result) {
        resultsContainer.setVisibility(View.VISIBLE);

        if (result.expandedUrl != null && !result.expandedUrl.equals(result.originalUrl)) {
            cardExpandedUrl.setVisibility(View.VISIBLE);
            tvExpandedUrl.setText(result.expandedUrl);
        } else {
            cardExpandedUrl.setVisibility(View.GONE);
        }

        displaySafetyStatus(result.safetyLevel, result.phishingScore, result.phishingAnalysis);

        tvDomain.setText(result.domain);
        tvProtocol.setText(result.protocol.toUpperCase());
        tvTld.setText(result.hasValidTLD ? result.tld.toUpperCase() : result.tld.toUpperCase() + " [INVALID]");

        if (!TextUtils.isEmpty(result.path) && !result.path.equals("/")) {
            layoutPath.setVisibility(View.VISIBLE);
            tvPath.setText(result.path);
        } else {
            layoutPath.setVisibility(View.GONE);
        }

        displayWhoisInfo(result.whoisInfo);
        displayWebsiteInfo(result.websiteInfo, result);

        if (result.riskFactors.isEmpty()) {
            cardRiskFactors.setVisibility(View.GONE);
        } else {
            cardRiskFactors.setVisibility(View.VISIBLE);
            displayRiskFactors(result.riskFactors);
        }
    }

    private void displaySafetyStatus(SafetyLevel level, int phishingScore, PhishingAnalysis pa) {
        String phishingDetail = "";
        if (pa != null && pa.isPhishing) {
            phishingDetail = "\n\n⚠ Brand Impersonation: " + pa.detectedBrand
                    + "\nTechnique: " + pa.technique
                    + "\n" + pa.similarityDetail
                    + "\nConfidence: " + pa.confidence + "%";
        }

        switch (level) {
            case SAFE:
                cardSafetyStatus.setCardBackgroundColor(Color.parseColor("#E8F5E9"));
                ivSafetyIcon.setImageResource(R.drawable.ic_verified);
                ivSafetyIcon.setColorFilter(Color.parseColor("#4CAF50"));
                tvSafetyStatus.setText("Appears Safe");
                tvSafetyStatus.setTextColor(Color.parseColor("#4CAF50"));
                tvSafetyMessage.setText("No major red flags detected.\nPhishing Risk Score: " + phishingScore + "/100\n\nAlways verify before entering sensitive data." + phishingDetail);
                tvSafetyMessage.setTextColor(Color.parseColor("#2E7D32"));
                break;

            case CAUTION:
                cardSafetyStatus.setCardBackgroundColor(Color.parseColor("#FFF3E0"));
                ivSafetyIcon.setImageResource(R.drawable.ic_warning);
                ivSafetyIcon.setColorFilter(Color.parseColor("#FF9800"));
                tvSafetyStatus.setText("Exercise Caution");
                tvSafetyStatus.setTextColor(Color.parseColor("#FF9800"));
                tvSafetyMessage.setText("Suspicious elements detected.\nPhishing Risk Score: " + phishingScore + "/100\n\nDo NOT enter personal or financial information." + phishingDetail);
                tvSafetyMessage.setTextColor(Color.parseColor("#E65100"));
                break;

            case DANGEROUS:
                cardSafetyStatus.setCardBackgroundColor(Color.parseColor("#FFEBEE"));
                ivSafetyIcon.setImageResource(R.drawable.ic_error);
                ivSafetyIcon.setColorFilter(Color.parseColor("#F44336"));
                tvSafetyStatus.setText("DANGEROUS");
                tvSafetyStatus.setTextColor(Color.parseColor("#F44336"));
                tvSafetyMessage.setText("Critical threats detected!\nPhishing Risk Score: " + phishingScore + "/100\n\nThis is likely phishing/malware. DO NOT VISIT THIS SITE." + phishingDetail);
                tvSafetyMessage.setTextColor(Color.parseColor("#C62828"));
                break;
        }
    }

    private void displayWhoisInfo(WhoisInfo info) {
        cardWhoisInfo.setVisibility(View.VISIBLE);
        if (info == null || info.isInvalidDomain || !TextUtils.isEmpty(info.error)) {
            layoutWhoisError.setVisibility(View.VISIBLE);
            tvWhoisError.setText(info == null ? "Unable to fetch WHOIS data" : info.error);
            tvWhoisError.setTextColor(Color.parseColor("#F44336"));
            hideAllWhoisFields();
            return;
        }
        layoutWhoisError.setVisibility(View.GONE);
        setFieldVisibility(layoutRegistrar, tvRegistrar, info.registrar);
        setFieldVisibility(layoutCreation, tvCreationDate, info.creationDate);
        setFieldVisibility(layoutAge, tvDomainAge, info.domainAge);
        setFieldVisibility(layoutExpiry, tvExpiryDate, info.expiryDate);
        setFieldVisibility(layoutUpdated, tvUpdatedDate, info.updatedDate);
        setFieldVisibility(layoutNameServers, tvNameServers, info.nameServers);
        setFieldVisibility(layoutStatus, tvDomainStatus, info.status);
        setFieldVisibility(layoutRegistrantOrg, tvRegistrantOrg, info.registrantOrg);
        setFieldVisibility(layoutRegistrantCountry, tvRegistrantCountry, info.registrantCountry);
        setFieldVisibility(layoutAdmin, tvAdminContact, info.adminContact);
        setFieldVisibility(layoutTech, tvTechContact, info.techContact);
    }

    private void setFieldVisibility(LinearLayout layout, TextView tv, String value) {
        if (!TextUtils.isEmpty(value)) { layout.setVisibility(View.VISIBLE); tv.setText(value); }
        else layout.setVisibility(View.GONE);
    }

    private void hideAllWhoisFields() {
        for (LinearLayout l : new LinearLayout[]{layoutRegistrar,layoutCreation,layoutAge,layoutExpiry,
                layoutUpdated,layoutNameServers,layoutStatus,layoutRegistrantOrg,
                layoutRegistrantCountry,layoutAdmin,layoutTech}) l.setVisibility(View.GONE);
    }

    private void displayWebsiteInfo(WebsiteInfo info, UrlAnalysisResult result) {
        if (info == null) { cardWebsiteInfo.setVisibility(View.GONE); return; }
        boolean hasData = false;

        if (!TextUtils.isEmpty(info.pageTitle)) { layoutTitle.setVisibility(View.VISIBLE); tvPageTitle.setText(info.pageTitle); hasData = true; }
        else layoutTitle.setVisibility(View.GONE);

        if (!TextUtils.isEmpty(info.server)) { layoutServer.setVisibility(View.VISIBLE); tvServerInfo.setText(info.server); hasData = true; }
        else layoutServer.setVisibility(View.GONE);

        layoutSsl.setVisibility(View.VISIBLE);
        if (info.hasSSL && !info.sslError) { tvSslInfo.setText("Valid Certificate"); tvSslInfo.setTextColor(Color.parseColor("#4CAF50")); }
        else if (info.sslError) { tvSslInfo.setText("Certificate Error"); tvSslInfo.setTextColor(Color.parseColor("#F44336")); }
        else { tvSslInfo.setText("Not Enabled"); tvSslInfo.setTextColor(Color.parseColor("#F44336")); }
        hasData = true;

        if (result.redirectCount > 0) { layoutRedirects.setVisibility(View.VISIBLE); tvRedirectCount.setText(result.redirectCount + (result.redirectCount > 1 ? " redirects" : " redirect")); hasData = true; }
        else layoutRedirects.setVisibility(View.GONE);

        if (!TextUtils.isEmpty(info.contentType)) { layoutContentType.setVisibility(View.VISIBLE); tvContentType.setText(info.contentType); hasData = true; }
        else layoutContentType.setVisibility(View.GONE);

        if (info.responseTime > 0) { layoutResponseTime.setVisibility(View.VISIBLE); tvResponseTime.setText(info.responseTime + " ms"); hasData = true; }
        else layoutResponseTime.setVisibility(View.GONE);

        if (!TextUtils.isEmpty(result.finalUrl) && !result.finalUrl.equals(result.originalUrl)) { layoutFinalUrl.setVisibility(View.VISIBLE); tvFinalUrl.setText(result.finalUrl); hasData = true; }
        else layoutFinalUrl.setVisibility(View.GONE);

        cardWebsiteInfo.setVisibility(hasData ? View.VISIBLE : View.GONE);
    }

    private void displayRiskFactors(List<String> riskFactors) {
        riskFactorsContainer.removeAllViews();
        for (String risk : riskFactors) {
            TextView tv = new TextView(this);
            tv.setText("• " + risk);
            tv.setTextSize(13);
            tv.setTextColor(risk.contains("CRITICAL") || risk.contains("impersonation")
                    ? Color.parseColor("#B71C1C") : Color.parseColor("#D32F2F"));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.setMargins(0, 12, 0, 0);
            tv.setLayoutParams(p);
            tv.setLineSpacing(4, 1);
            riskFactorsContainer.addView(tv);
        }
    }

    private void displayRedirectChain(List<String> redirectChain) {
        if (redirectChain == null || redirectChain.size() <= 1) { cardRedirectChain.setVisibility(View.GONE); return; }
        cardRedirectChain.setVisibility(View.VISIBLE);
        redirectChainContainer.removeAllViews();

        int surfaceColor  = getThemeColor(com.google.android.material.R.attr.colorSurface);
        int onSurfaceColor = getThemeColor(com.google.android.material.R.attr.colorOnSurface);

        for (int i = 0; i < redirectChain.size(); i++) {
            CardView stepCard = new CardView(this);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.setMargins(0, 8, 0, 8);
            stepCard.setLayoutParams(cp);
            stepCard.setCardElevation(2f); stepCard.setRadius(12f); stepCard.setUseCompatPadding(true);

            int rawBg = i == 0 ? Color.parseColor("#2196F3") : i == redirectChain.size() - 1 ? Color.parseColor("#4CAF50") : Color.parseColor("#FF9800");
            stepCard.setCardBackgroundColor(blendWithSurface(adjustAlpha(rawBg, 0.12f), surfaceColor));

            LinearLayout inner = new LinearLayout(this);
            inner.setOrientation(LinearLayout.VERTICAL);
            inner.setPadding(16, 12, 16, 12);

            TextView label = new TextView(this);
            label.setTextSize(11);
            label.setTypeface(null, android.graphics.Typeface.BOLD);
            label.setText(i == 0 ? "ORIGINAL URL" : i == redirectChain.size() - 1 ? "FINAL DESTINATION" : "REDIRECT #" + i);
            label.setTextColor(rawBg);
            inner.addView(label);

            TextView urlTv = new TextView(this);
            urlTv.setText(redirectChain.get(i));
            urlTv.setTextSize(12); urlTv.setTextColor(onSurfaceColor);
            urlTv.setTextIsSelectable(true); urlTv.setPadding(0, 6, 0, 0);
            urlTv.setMaxLines(10); urlTv.setSingleLine(false);
            inner.addView(urlTv);
            stepCard.addView(inner);
            redirectChainContainer.addView(stepCard);

            if (i < redirectChain.size() - 1) {
                TextView arrow = new TextView(this);
                arrow.setText("⬇"); arrow.setTextSize(20);
                arrow.setGravity(android.view.Gravity.CENTER);
                arrow.setPadding(0, 4, 0, 4);
                arrow.setTextColor(adjustAlpha(onSurfaceColor, 0.6f));
                redirectChainContainer.addView(arrow);
            }
        }
    }

    private void loadWebPreview(String url) {
        if (cardWebPreview != null && webPreview != null) {
            cardWebPreview.setVisibility(View.VISIBLE);
            tvPreviewStatus.setText("Loading preview...");
            runOnUiThread(() -> {
                try { webPreview.loadUrl(url); }
                catch (Exception e) {
                    tvPreviewStatus.setText("Preview Unavailable");
                    webPreview.loadData("<html><body style='background:#f5f5f5;padding:40px;text-align:center;'><h3>⚠️ Unable to Load Preview</h3></body></html>","text/html","UTF-8");
                }
            });
        }
    }

    // ============================================================
    //  MISC HELPERS
    // ============================================================
    private boolean isShortenerDomain(String host) {
        for (String s : URL_SHORTENERS) { if (host.equals(s) || host.endsWith("." + s)) return true; }
        return false;
    }

    private String extractRootDomain(String domain) {
        String[] p = domain.split("\\.");
        return p.length >= 2 ? p[p.length - 2] + "." + p[p.length - 1] : domain;
    }

    private String extractTld(String domain) {
        int last = domain.lastIndexOf('.');
        return last != -1 && last < domain.length() - 1 ? domain.substring(last) : "";
    }

    private String calculateDomainAge(String creationDate) {
        String[] formats = {"yyyy-MM-dd'T'HH:mm:ss","yyyy-MM-dd'T'HH:mm:ss.SSS'Z'","yyyy-MM-dd'T'HH:mm:ss'Z'","yyyy-MM-dd","dd-MMM-yyyy","dd/MM/yyyy","MM/dd/yyyy"};
        Date creation = null;
        for (String f : formats) {
            try { creation = new SimpleDateFormat(f, Locale.US).parse(creationDate); break; }
            catch (ParseException ignored) {}
        }
        if (creation != null) {
            long days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - creation.getTime());
            long years = days / 365, months = (days % 365) / 30;
            if (years > 0) return years + " year" + (years > 1 ? "s" : "") + (months > 0 ? ", " + months + " month" + (months > 1 ? "s" : "") : "");
            if (months > 0) return months + " month" + (months > 1 ? "s" : "");
            return days + " day" + (days != 1 ? "s" : "");
        }
        return "Unknown";
    }

    private boolean isIpAddress(String host) {
        return Pattern.compile("^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$").matcher(host).matches();
    }

    private boolean isKnownDomain(String host) {
        for (BrandInfo b : TRUSTED_BRAND_MAP.values()) { if (b.isLegitimate(host)) return true; }
        return false;
    }

    private boolean containsSuspiciousCharacters(String host) { return !host.matches("^[a-z0-9.-]+$"); }

    private int extractNumber(String text) {
        Matcher m = Pattern.compile("\\d+").matcher(text);
        return m.find() ? Integer.parseInt(m.group()) : 0;
    }

    private int getThemeColor(int attr) {
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(attr, tv, true);
        return tv.data;
    }

    private int adjustAlpha(int color, float factor) {
        return Color.argb(Math.round(Color.alpha(color) * factor), Color.red(color), Color.green(color), Color.blue(color));
    }

    private int blendWithSurface(int color, int surface) {
        float a = Color.alpha(color) / 255f;
        return Color.rgb(
                (int)(Color.red(color)*a   + Color.red(surface)*(1-a)),
                (int)(Color.green(color)*a + Color.green(surface)*(1-a)),
                (int)(Color.blue(color)*a  + Color.blue(surface)*(1-a)));
    }

    @Override protected void onDestroy() { if (webPreview != null) webPreview.destroy(); super.onDestroy(); }

    // ============================================================
    //  DATA CLASSES
    // ============================================================
    private static class UrlAnalysisResult {
        String originalUrl, expandedUrl, finalUrl;
        boolean isShortened;
        int redirectCount;
        List<String> redirectChain;
        String domain, protocol, path, tld;
        boolean hasValidTLD;
        long responseTime;
        String contentType;
        boolean sslError;
        WhoisInfo whoisInfo;
        WebsiteInfo websiteInfo;
        List<String> riskFactors;
        SafetyLevel safetyLevel;
        int phishingScore;
        PhishingAnalysis phishingAnalysis;  // NEW
        String error;
    }

    private static class WhoisInfo {
        String registrar, creationDate, expiryDate, updatedDate, domainAge;
        String nameServers, status, registrantOrg, registrantCountry;
        String adminContact, techContact, error;
        boolean isInvalidDomain = false;
    }

    private static class WebsiteInfo {
        String pageTitle, description, server, contentType;
        long responseTime;
        boolean hasSSL, sslError = false, hasLoginForm = false, hasExternalForms = false;
    }

    private static class ExpandedUrlInfo {
        String finalUrl;
        int redirectCount;
        long responseTime;
        String contentType;
        boolean sslError = false;
    }

    private enum SafetyLevel { SAFE, CAUTION, DANGEROUS }
}