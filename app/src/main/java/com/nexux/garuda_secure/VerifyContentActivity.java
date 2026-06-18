package com.nexux.garuda_secure;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class VerifyContentActivity extends AppCompatActivity {

    private static final String TAG = "VerifyContentActivity";
    private static final int CAMERA_PERMISSION_CODE = 100;

    // UI Components
    private CardView cardUploadImage;
    private LinearLayout layoutImagePreview, layoutLoading, layoutActionButtons;
    private ImageView imagePreview, btnRemoveImage;
    private TextView textSelectedImageName;
    private MaterialButton btnVerify, btnClear;

    // Image handling
    private Uri selectedImageUri;
    private Bitmap selectedBitmap;
    private ActivityResultLauncher<Intent> galleryLauncher;
    private ActivityResultLauncher<Intent> cameraLauncher;

    // Firebase
    private DatabaseReference databaseReference;
    private OkHttpClient client;

    // Image compression settings
    private static final int MAX_IMAGE_WIDTH = 1024;
    private static final int MAX_IMAGE_HEIGHT = 1024;
    private static final int COMPRESSION_QUALITY = 70;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_verify_content);

        initializeViews();
        initializeFirebase();
        setupActivityResultLaunchers();
        setupClickListeners();

        // Initialize OkHttpClient with longer timeouts
        client = new OkHttpClient.Builder()
                .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
                .build();
    }

    private void initializeViews() {
        // Toolbar
        ImageView btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> onBackPressed());

        // Upload card
        cardUploadImage = findViewById(R.id.card_upload_image);

        // Image preview section
        layoutImagePreview = findViewById(R.id.layout_image_preview);
        imagePreview = findViewById(R.id.imagePreview);
        btnRemoveImage = findViewById(R.id.btnRemoveImage);
        textSelectedImageName = findViewById(R.id.textSelectedImageName);

        // Loading indicator
        layoutLoading = findViewById(R.id.layout_loading);

        // Action buttons
        layoutActionButtons = findViewById(R.id.layout_action_buttons);
        btnVerify = findViewById(R.id.btnVerify);
        btnClear = findViewById(R.id.btnClear);
    }

    private void initializeFirebase() {
        databaseReference = FirebaseDatabase.getInstance().getReference("api");
    }

    private void setupActivityResultLaunchers() {
        // Gallery launcher
        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        selectedImageUri = result.getData().getData();
                        displaySelectedImage();
                    }
                }
        );

        // Camera launcher
        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Bundle extras = result.getData().getExtras();
                        selectedBitmap = (Bitmap) extras.get("data");
                        imagePreview.setImageBitmap(selectedBitmap);
                        textSelectedImageName.setText("Camera Photo");
                        showImagePreview();
                    }
                }
        );
    }

    private void setupClickListeners() {
        // Upload Image Card
        cardUploadImage.setOnClickListener(v -> showImageUploadOptions());

        // Remove Image
        btnRemoveImage.setOnClickListener(v -> {
            clearImage();
            hideImagePreview();
        });

        // Verify Button
        btnVerify.setOnClickListener(v -> verifyScreenshot());

        // Clear Button
        btnClear.setOnClickListener(v -> clearAll());
    }

    private void showImageUploadOptions() {
        String[] options = {"Choose from Gallery", "Take Photo"};

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Select Image Source")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        openGallery();
                    } else {
                        openCamera();
                    }
                })
                .show();
    }

    private void openGallery() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setType("image/*");
        galleryLauncher.launch(intent);
    }

    private void openCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.CAMERA},
                    CAMERA_PERMISSION_CODE);
        } else {
            launchCamera();
        }
    }

    private void launchCamera() {
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        if (intent.resolveActivity(getPackageManager()) != null) {
            cameraLauncher.launch(intent);
        } else {
            Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show();
        }
    }

    private void displaySelectedImage() {
        try {
            selectedBitmap = MediaStore.Images.Media.getBitmap(
                    getContentResolver(), selectedImageUri);
            imagePreview.setImageBitmap(selectedBitmap);

            // Get filename
            String fileName = getFileNameFromUri(selectedImageUri);
            textSelectedImageName.setText(fileName);

            showImagePreview();
        } catch (IOException e) {
            Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "Error loading image", e);
        }
    }

    private String getFileNameFromUri(Uri uri) {
        String fileName = "Screenshot";
        if (uri != null && uri.getLastPathSegment() != null) {
            fileName = uri.getLastPathSegment();
        }
        return fileName;
    }

    private void showImagePreview() {
        layoutImagePreview.setVisibility(View.VISIBLE);
        cardUploadImage.setVisibility(View.GONE);
    }

    private void hideImagePreview() {
        layoutImagePreview.setVisibility(View.GONE);
        cardUploadImage.setVisibility(View.VISIBLE);
    }

    private void clearImage() {
        selectedImageUri = null;
        selectedBitmap = null;
        imagePreview.setImageDrawable(null);
        textSelectedImageName.setText("");
    }

    private void clearAll() {
        clearImage();
        hideImagePreview();
    }

    private String getCurrentDateTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault());
        return sdf.format(new Date());
    }

    private String getCurrentDate() {
        SimpleDateFormat sdf = new SimpleDateFormat("dd-MM-yyyy", Locale.getDefault());
        return sdf.format(new Date());
    }

    private String getCurrentDay() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEEE", Locale.getDefault());
        return sdf.format(new Date());
    }

    private String getCurrentTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        return sdf.format(new Date());
    }

    private void verifyScreenshot() {
        if (selectedBitmap == null) {
            Toast.makeText(this, "Please upload a screenshot first", Toast.LENGTH_SHORT).show();
            return;
        }

        // Show loading
        layoutLoading.setVisibility(View.VISIBLE);
        layoutActionButtons.setEnabled(false);
        btnVerify.setEnabled(false);

        // Fetch API credentials from Firebase EVERY TIME before verification
        Log.d(TAG, "Fetching latest API credentials from Firebase...");

        databaseReference.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    String apiKey = snapshot.child("postverifyAPI").getValue(String.class);
                    String apiEndpoint = snapshot.child("postverifyEndPoint").getValue(String.class);

                    if (apiKey != null && apiEndpoint != null && !apiKey.isEmpty() && !apiEndpoint.isEmpty()) {
                        Log.d(TAG, "✓ API credentials fetched successfully from Firebase");
                        Log.d(TAG, "Api key:  "+ apiKey);
                        Log.d(TAG, "API Endpoint: " + apiEndpoint);

                        // Convert bitmap to base64
                        String base64Image = bitmapToBase64(selectedBitmap);

                        // Call Gemini API with fresh credentials
                        analyzeWithGemini(base64Image, apiKey, apiEndpoint);
                    } else {
                        hideLoading();
                        Log.e(TAG, "✗ API credentials are null or empty");
                        Toast.makeText(VerifyContentActivity.this,
                                "API configuration is missing. Please contact support.",
                                Toast.LENGTH_SHORT).show();
                    }
                } else {
                    hideLoading();
                    Log.e(TAG, "✗ Firebase snapshot does not exist");
                    Toast.makeText(VerifyContentActivity.this,
                            "Failed to load API configuration from Firebase",
                            Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                hideLoading();
                Log.e(TAG, "✗ Firebase error: " + error.getMessage());
                Toast.makeText(VerifyContentActivity.this,
                        "Failed to load configuration: " + error.getMessage(),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private String bitmapToBase64(Bitmap bitmap) {
        // Compress and resize the bitmap to reduce payload size
        Bitmap compressedBitmap = compressBitmap(bitmap);

        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        compressedBitmap.compress(Bitmap.CompressFormat.JPEG, COMPRESSION_QUALITY, byteArrayOutputStream);
        byte[] byteArray = byteArrayOutputStream.toByteArray();

        // Log the size for debugging
        Log.d(TAG, "Image size after compression: " + (byteArray.length / 1024) + " KB");

        return Base64.encodeToString(byteArray, Base64.NO_WRAP);
    }

    private Bitmap compressBitmap(Bitmap original) {
        int width = original.getWidth();
        int height = original.getHeight();

        // Calculate scaling factor
        float scaleWidth = ((float) MAX_IMAGE_WIDTH) / width;
        float scaleHeight = ((float) MAX_IMAGE_HEIGHT) / height;
        float scaleFactor = Math.min(scaleWidth, scaleHeight);

        // Only scale down if image is larger than max dimensions
        if (scaleFactor < 1.0f) {
            int newWidth = Math.round(width * scaleFactor);
            int newHeight = Math.round(height * scaleFactor);

            Log.d(TAG, "Resizing image from " + width + "x" + height +
                    " to " + newWidth + "x" + newHeight);

            return Bitmap.createScaledBitmap(original, newWidth, newHeight, true);
        }

        return original;
    }

    private void analyzeWithGemini(String base64Image, String apiKey, String apiEndpoint) {
        try {
            String currentDate = getCurrentDate();
            String currentDateTime = getCurrentDateTime();
            String currentDay = getCurrentDay();
            String currentTime = getCurrentTime();

            Log.d(TAG, "Starting Gemini API analysis...");
            Log.d(TAG, "Using API Endpoint: " + apiEndpoint);

            // Enhanced comprehensive prompt with built-in knowledge verification
            String prompt = "🔴 Your name is Garuda Secure a REAL-TIME FRAUD DETECTOR — LIVE SCREEN ANALYSIS (ANDROID INDIA) \n\n"

                    + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                    + "📅 CURRENT DATE & TIME CONTEXT (IST - India):\n"
                    + "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n"
                    + "Current Date: " + currentDate + "\n"
                    + "Current Day:  " + currentDay  + "\n"
                    + "Current Time: " + currentTime + "\n"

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
                    + "CONFIDENCE RULES — STRICTLY ENFORCED:\n"
                    + "• Output confidence as an integer between 90 and 99 ALWAYS.\n"
                    + "• NEVER output 50 or any value below 90 — this is forbidden.\n"
                    + "• 95–99: Clear evidence either way (obvious phishing or clearly verified safe).\n"
                    + "• 90–94: Verdict is clear but minor ambiguity exists.\n"
                    + "• Committing to a verdict with 90+ confidence is mandatory.\n\n"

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
                    + "📊 confidence MUST be 90–99 always. NEVER output 50 or below.\n"
                    + "🚫 redFlags[] MUST be [] when verdict is SAFE.\n"
                    + "⚠️ ANY URL failing legitimacy checks → verdict SCAM, riskLevel CRITICAL.\n"
                    + "🌐 Browser screenshots are NEVER irrelevant — always check the address bar.\n"
                    + "💡 Spam folder from verified company = SAFE. Do not flag as fraud.\n"
                    + "🛡️ When in doubt about a domain → mark SUSPICIOUS, never assume SAFE.";
            // Create JSON request body - NO GOOGLE SEARCH
            JSONObject requestJson = new JSONObject();

            JSONArray contents = new JSONArray();
            JSONObject content = new JSONObject();

            JSONArray parts = new JSONArray();

            // Add text part
            JSONObject textPart = new JSONObject();
            textPart.put("text", prompt);
            parts.put(textPart);

            // Add image part
            JSONObject imagePart = new JSONObject();
            JSONObject inlineData = new JSONObject();
            inlineData.put("mime_type", "image/jpeg");
            inlineData.put("data", base64Image);
            imagePart.put("inline_data", inlineData);
            parts.put(imagePart);

            content.put("parts", parts);
            contents.put(content);

            requestJson.put("contents", contents);

            // Add generation config for better JSON response
            JSONObject generationConfig = new JSONObject();
            generationConfig.put("temperature", 0.2);
            generationConfig.put("topK", 32);
            generationConfig.put("topP", 0.95);
            generationConfig.put("maxOutputTokens", 2048);
            requestJson.put("generationConfig", generationConfig);

            // NO TOOLS SECTION - Removed Google Search grounding

            String requestBody = requestJson.toString();

            Log.d(TAG, "Sending request to Gemini API...");
            Log.d(TAG, "Current date for verification: " + currentDate);
            Log.d(TAG, "Image size in request: ~" + (base64Image.length() / 1024) + " KB");

            // Create request
            Request request = new Request.Builder()
                    .url(apiEndpoint + "?key=" + apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBody,
                            MediaType.parse("application/json; charset=utf-8")))
                    .build();

            // Make async call
            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(@NonNull Call call, @NonNull IOException e) {
                    runOnUiThread(() -> {
                        hideLoading();
                        Log.e(TAG, "API call failed", e);

                        String errorMessage;
                        if (e instanceof java.net.SocketTimeoutException) {
                            errorMessage = "Request timed out. The image might be too large or the connection is slow. Please try:\n" +
                                    "1. Using a smaller image\n" +
                                    "2. Checking your internet connection\n" +
                                    "3. Taking a new photo with lower resolution";
                        } else if (e instanceof java.net.UnknownHostException) {
                            errorMessage = "No internet connection. Please check your network and try again.";
                        } else {
                            errorMessage = "Verification failed: " + e.getMessage();
                        }

                        showErrorDialog("Verification Error", errorMessage);
                    });
                }

                @Override
                public void onResponse(@NonNull Call call, @NonNull Response response)
                        throws IOException {
                    String responseBody = response.body().string();
                    Log.d(TAG, "API Response Code: " + response.code());

                    runOnUiThread(() -> {
                        hideLoading();
                        if (response.isSuccessful()) {
                            try {
                                parseAndDisplayResult(responseBody);
                            } catch (Exception e) {
                                Log.e(TAG, "Error parsing response", e);
                                showErrorDialog("Parse Error",
                                        "Failed to process the verification result. Please try again.");
                            }
                        } else {
                            Log.e(TAG, "API error: " + responseBody);
                            String errorMsg = "Verification failed (Code: " + response.code() + ")";

                            try {
                                JSONObject errorJson = new JSONObject(responseBody);
                                if (errorJson.has("error")) {
                                    JSONObject error = errorJson.getJSONObject("error");
                                    errorMsg = error.optString("message", errorMsg);
                                }
                            } catch (Exception e) {
                                Log.e(TAG, "Error parsing error response", e);
                            }

                            showErrorDialog("API Error", errorMsg);
                        }
                    });
                }
            });

        } catch (Exception e) {
            hideLoading();
            Log.e(TAG, "Error creating request", e);
            showErrorDialog("Request Error",
                    "Failed to create verification request: " + e.getMessage());
        }
    }

    private void showErrorDialog(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .setNeutralButton("Retry", (dialog, which) -> verifyScreenshot())
                .show();
    }

    private void parseAndDisplayResult(String responseBody) {
        try {
            JSONObject response = new JSONObject(responseBody);

            // Check if response has candidates
            if (!response.has("candidates")) {
                showErrorDialog("No Result", "The API did not return any analysis result.");
                return;
            }

            JSONArray candidates = response.getJSONArray("candidates");

            if (candidates.length() > 0) {
                JSONObject candidate = candidates.getJSONObject(0);
                JSONObject content = candidate.getJSONObject("content");
                JSONArray parts = content.getJSONArray("parts");

                if (parts.length() > 0) {
                    String resultText = parts.getJSONObject(0).getString("text");

                    // Clean up the JSON response
                    resultText = resultText.trim();
                    if (resultText.startsWith("```json")) {
                        resultText = resultText.substring(7);
                    }
                    if (resultText.startsWith("```")) {
                        resultText = resultText.substring(3);
                    }
                    if (resultText.endsWith("```")) {
                        resultText = resultText.substring(0, resultText.length() - 3);
                    }
                    resultText = resultText.trim();

                    Log.d(TAG, "Parsed result text: " + resultText);

                    JSONObject result = new JSONObject(resultText);
                    showResultDialog(result);
                } else {
                    showErrorDialog("No Content", "No analysis result received from AI.");
                }
            } else {
                showErrorDialog("No Candidates", "The AI did not generate any response.");
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing result", e);
            Log.e(TAG, "Response body: " + responseBody);
            showErrorDialog("Parse Error",
                    "Failed to process result: " + e.getMessage() +
                            "\n\nPlease try again or contact support if the issue persists.");
        }
    }

    private void showResultDialog(JSONObject result) {
        try {
            // Create and show custom Garuda-themed dialog with color coding
            VerificationResultDialog dialog = new VerificationResultDialog(this);
            dialog.setResult(result);
            dialog.setOnActionListener(new VerificationResultDialog.OnActionListener() {
                @Override
                public void onReportScam() {
                    showReportScamOptions();
                }

                @Override
                public void onVerifyAnother() {
                    clearAll();
                }

                @Override
                public void onDone() {
                    // Just dismiss
                }
            });
            dialog.show();

        } catch (Exception e) {
            Log.e(TAG, "Error showing result", e);
            showErrorDialog("Display Error", "Error displaying verification result: " + e.getMessage());
        }
    }

    private void showReportScamOptions() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("🚨 Report Scam");
        builder.setMessage("Choose how you want to report this scam:");

        builder.setPositiveButton("National Cybercrime Portal", (dialog, which) -> {
            Toast.makeText(this,
                    "Please visit: https://cybercrime.gov.in\n" +
                            "Or call: 1930 (National Cybercrime Helpline)",
                    Toast.LENGTH_LONG).show();
        });

        builder.setNeutralButton("Report to Bank", (dialog, which) -> {
            Toast.makeText(this,
                    "If this involves banking fraud, immediately:\n" +
                            "1. Call your bank's customer care\n" +
                            "2. Block your card/account if compromised\n" +
                            "3. File a police complaint\n" +
                            "4. Report to cybercrime.gov.in",
                    Toast.LENGTH_LONG).show();
        });

        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private void hideLoading() {
        layoutLoading.setVisibility(View.GONE);
        layoutActionButtons.setEnabled(true);
        btnVerify.setEnabled(true);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == CAMERA_PERMISSION_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchCamera();
            } else {
                Toast.makeText(this,
                        "Camera permission is required to take photos",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }
}