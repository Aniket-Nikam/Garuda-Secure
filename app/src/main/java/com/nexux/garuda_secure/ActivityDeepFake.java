package com.nexux.garuda_secure;

import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;

import com.google.android.material.button.MaterialButton;

// Reality Defender official SDK
// Add to app/build.gradle:  implementation 'ai.realitydefender:realitydefender-sdk:0.1.0'
import ai.realitydefender.RealityDefender;
import ai.realitydefender.exceptions.RealityDefenderException;
import ai.realitydefender.models.DetectionResult;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ActivityDeepFake — Deepfake detection using the official Reality Defender SDK.
 *
 * We use reflection to read DetectionResult because the Java SDK's exact getter
 * names are not publicly documented. On first run, Logcat (tag "ActivityDeepFake")
 * will print every available method on DetectionResult so you can confirm the names.
 * Once confirmed, replace the reflection helpers with direct calls.
 */
public class ActivityDeepFake extends AppCompatActivity {

    private static final String TAG = "ActivityDeepFake";

    // !! SECURITY NOTE !!
    // Move to BuildConfig before production release:
    //   local.properties:  RD_API_KEY=rd_8a0a9ed0e4916a33_b0946d18bf8e41b3f2c8afcceac25b24
    //   build.gradle:      buildConfigField "String", "RD_API_KEY", "\"${localProps['RD_API_KEY']}\""
    //   here:              private static final String API_KEY = BuildConfig.RD_API_KEY;
    private static final String API_KEY = "rd_8a0a9ed0e4916a33_b0946d18bf8e41b3f2c8afcceac25b24";

    // ── Views ──────────────────────────────────────────────────────────
    private CardView       cardDropZone;
    private LinearLayout   layoutPreviewArea;
    private ImageView      ivMediaPreview;
    private FrameLayout    layoutVideoPreview;
    private ImageView      ivVideoThumbnail;
    private ImageView      ivFileTypeIcon;
    private TextView       tvFileName;
    private TextView       tvFileSize;
    private TextView       btnClearMedia;
    private MaterialButton btnPickImage;
    private MaterialButton btnPickVideo;
    private MaterialButton btnAnalyse;
    private MaterialButton btnScanAgain;
    private LinearLayout   layoutProgress;
    private LinearLayout   layoutResult;
    private CardView       cardResultSummary;
    private ImageView      ivResultIcon;
    private TextView       tvVerdictLabel;
    private TextView       tvVerdictSubtitle;
    private TextView       tvConfidencePercent;
    private ProgressBar    progressConfidence;

    // ── State ──────────────────────────────────────────────────────────
    private Uri     selectedMediaUri = null;
    private boolean isVideo          = false;

    private final ExecutorService executor    = Executors.newSingleThreadExecutor();
    private final Handler         mainHandler = new Handler(Looper.getMainLooper());

    private RealityDefender rdClient;

    // ── Launchers ──────────────────────────────────────────────────────
    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    uri -> { if (uri != null) onMediaSelected(uri, false); });

    private final ActivityResultLauncher<String> pickVideoLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(),
                    uri -> { if (uri != null) onMediaSelected(uri, true); });

    // ══════════════════════════════════════════════════════════════════
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_deepfake_detector);
        rdClient = RealityDefender.builder().apiKey(API_KEY).build();
        initViews();
        setupToolbar();
        setupClickListeners();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void initViews() {
        cardDropZone        = findViewById(R.id.card_drop_zone);
        layoutPreviewArea   = findViewById(R.id.layout_preview_area);
        ivMediaPreview      = findViewById(R.id.iv_media_preview);
        layoutVideoPreview  = findViewById(R.id.layout_video_preview);
        ivVideoThumbnail    = findViewById(R.id.iv_video_thumbnail);
        ivFileTypeIcon      = findViewById(R.id.iv_file_type_icon);
        tvFileName          = findViewById(R.id.tv_file_name);
        tvFileSize          = findViewById(R.id.tv_file_size);
        btnClearMedia       = findViewById(R.id.btn_clear_media);
        btnPickImage        = findViewById(R.id.btn_pick_image);
        btnPickVideo        = findViewById(R.id.btn_pick_video);
        btnAnalyse          = findViewById(R.id.btn_analyse);
        btnScanAgain        = findViewById(R.id.btn_scan_again);
        layoutProgress      = findViewById(R.id.layout_progress);
        layoutResult        = findViewById(R.id.layout_result);
        cardResultSummary   = findViewById(R.id.card_result_summary);
        ivResultIcon        = findViewById(R.id.iv_result_icon);
        tvVerdictLabel      = findViewById(R.id.tv_verdict_label);
        tvVerdictSubtitle   = findViewById(R.id.tv_verdict_subtitle);
        tvConfidencePercent = findViewById(R.id.tv_confidence_percent);
        progressConfidence  = findViewById(R.id.progress_confidence);
    }

    private void setupToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    private void setupClickListeners() {
        btnPickImage.setOnClickListener(v  -> pickImageLauncher.launch("image/*"));
        btnPickVideo.setOnClickListener(v  -> pickVideoLauncher.launch("video/*"));
        cardDropZone.setOnClickListener(v  -> pickImageLauncher.launch("image/*"));
        btnClearMedia.setOnClickListener(v -> resetToPickerState());
        btnAnalyse.setOnClickListener(v    -> startAnalysis());
        btnScanAgain.setOnClickListener(v  -> resetToPickerState());
    }

    // ══════════════════════════════════════════════════════════════════
    //  MEDIA SELECTION
    // ══════════════════════════════════════════════════════════════════

    private void onMediaSelected(Uri uri, boolean video) {
        selectedMediaUri = uri;
        isVideo          = video;

        layoutPreviewArea.setVisibility(View.VISIBLE);
        layoutResult.setVisibility(View.GONE);
        layoutProgress.setVisibility(View.GONE);

        if (video) {
            ivMediaPreview.setVisibility(View.GONE);
            layoutVideoPreview.setVisibility(View.VISIBLE);
            try {
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                retriever.setDataSource(this, uri);
                Bitmap thumb = retriever.getFrameAtTime(0);
                retriever.release();
                if (thumb != null) ivVideoThumbnail.setImageBitmap(thumb);
            } catch (Exception ignored) { }
            ivFileTypeIcon.setImageResource(R.drawable.ic_video);
        } else {
            layoutVideoPreview.setVisibility(View.GONE);
            ivMediaPreview.setVisibility(View.VISIBLE);
            ivMediaPreview.setImageURI(uri);
            ivFileTypeIcon.setImageResource(R.drawable.ic_image);
        }

        String[] info = getFileInfo(uri);
        tvFileName.setText(info[0]);
        tvFileSize.setText(info[1] + " · " + (video ? "Video" : "Image"));
        btnAnalyse.setEnabled(true);
    }

    // ══════════════════════════════════════════════════════════════════
    //  ANALYSIS
    // ══════════════════════════════════════════════════════════════════

    private void startAnalysis() {
        if (selectedMediaUri == null) return;
        layoutProgress.setVisibility(View.VISIBLE);
        layoutResult.setVisibility(View.GONE);
        btnAnalyse.setEnabled(false);
        final Uri uriToAnalyse = selectedMediaUri;
        executor.execute(() -> {
            AnalysisOutcome outcome = runAnalysis(uriToAnalyse);
            mainHandler.post(() -> onAnalysisComplete(outcome));
        });
    }

    private AnalysisOutcome runAnalysis(Uri uri) {
        AnalysisOutcome outcome = new AnalysisOutcome();
        File tempFile = null;
        try {
            tempFile = copyUriToTempFile(uri);
            if (tempFile == null) {
                outcome.error = "Could not read the selected file.";
                return outcome;
            }

            DetectionResult result = rdClient.detectFile(tempFile);

            // ── Dump all methods to Logcat so we know exact getter names ──
            logDetectionResultMethods(result);

            // ── Read score: try getScore() first, then getFakeScore() ──────
            Double score = callDoubleGetter(result, "getScore", "getFakeScore",
                    "getOverallScore", "getProbability");

            // ── Read status: try getStatus() first, then getPrediction() ───
            String status = callStringGetter(result, "getStatus", "getPrediction",
                    "getResult", "getVerdict", "getLabel");

            android.util.Log.d(TAG, "Parsed → score=" + score + " status=" + status);

            outcome.score   = (score != null) ? (int) Math.round(score * 100) : 0;
            outcome.status  = (status != null) ? status.toUpperCase() : "";
            outcome.success = true;

        } catch (RealityDefenderException rde) {
            android.util.Log.e(TAG, "RD error code=" + rde.getCode(), rde);
            outcome.error = "Detection failed (" + rde.getCode() + "): " + rde.getMessage();
        } catch (Exception e) {
            android.util.Log.e(TAG, "Detection error", e);
            outcome.error = "Detection failed: " + e.getMessage();
        } finally {
            if (tempFile != null) tempFile.delete();
        }
        return outcome;
    }

    // ══════════════════════════════════════════════════════════════════
    //  REFLECTION HELPERS
    //  These let us call getters without knowing their exact name at
    //  compile time. Once you see the method names in Logcat, you can
    //  replace these with direct calls e.g. result.getScore().
    // ══════════════════════════════════════════════════════════════════

    /** Logs every method on DetectionResult so you can see the exact names. */
    private void logDetectionResultMethods(DetectionResult result) {
        StringBuilder sb = new StringBuilder("DetectionResult methods:\n");
        for (Method m : result.getClass().getMethods()) {
            sb.append("  ").append(m.getName())
                    .append("() → ").append(m.getReturnType().getSimpleName()).append("\n");
        }
        android.util.Log.d(TAG, sb.toString());
    }

    /**
     * Tries each getter name in order; returns the first non-null Double found.
     * Handles both getScore() returning Double and returning double (autoboxed).
     */
    private Double callDoubleGetter(Object obj, String... methodNames) {
        for (String name : methodNames) {
            try {
                Method m = obj.getClass().getMethod(name);
                Object val = m.invoke(obj);
                if (val instanceof Number) return ((Number) val).doubleValue();
            } catch (NoSuchMethodException ignored) {
            } catch (Exception e) {
                android.util.Log.w(TAG, "callDoubleGetter(" + name + ") error: " + e.getMessage());
            }
        }
        return null;
    }

    /** Tries each getter name in order; returns the first non-null String found. */
    private String callStringGetter(Object obj, String... methodNames) {
        for (String name : methodNames) {
            try {
                Method m = obj.getClass().getMethod(name);
                Object val = m.invoke(obj);
                if (val instanceof String && !((String) val).isEmpty()) return (String) val;
            } catch (NoSuchMethodException ignored) {
            } catch (Exception e) {
                android.util.Log.w(TAG, "callStringGetter(" + name + ") error: " + e.getMessage());
            }
        }
        return null;
    }

    // ══════════════════════════════════════════════════════════════════
    //  RESULT DISPLAY
    // ══════════════════════════════════════════════════════════════════

    private void onAnalysisComplete(AnalysisOutcome outcome) {
        layoutProgress.setVisibility(View.GONE);
        if (!outcome.success) {
            btnAnalyse.setEnabled(true);
            Toast.makeText(this,
                    outcome.error != null ? outcome.error : "Unknown error",
                    Toast.LENGTH_LONG).show();
            return;
        }
        displayResult(outcome);
    }

    private void displayResult(AnalysisOutcome outcome) {
        layoutResult.setVisibility(View.VISIBLE);
        tvConfidencePercent.setText(outcome.score + "%");

        boolean isFake      = outcome.status.contains("MANIPULAT")
                || outcome.status.equals("FAKE")
                || outcome.score >= 50;
        boolean isUncertain = !isFake && (outcome.status.contains("UNCERTAIN")
                || outcome.score >= 30);

        int color;
        if (isFake) {
            color = 0xFFF44336;
            cardResultSummary.setCardBackgroundColor(0xFFFFF3F2);
            ivResultIcon.setImageResource(R.drawable.ic_error);
            tvVerdictLabel.setText("Likely Deepfake");
            tvVerdictSubtitle.setText(
                    "AI-generated or manipulated patterns detected. Treat this media with caution.");
        } else if (isUncertain) {
            color = 0xFFFF9800;
            cardResultSummary.setCardBackgroundColor(0xFFFFF8E1);
            ivResultIcon.setImageResource(R.drawable.ic_warning);
            tvVerdictLabel.setText("Uncertain");
            tvVerdictSubtitle.setText(
                    "Some unusual patterns found. Could not conclusively verify authenticity.");
        } else {
            color = 0xFF4CAF50;
            cardResultSummary.setCardBackgroundColor(0xFFF1F8E9);
            ivResultIcon.setImageResource(R.drawable.ic_shield_check);
            tvVerdictLabel.setText("Likely Authentic");
            tvVerdictSubtitle.setText("No AI manipulation patterns detected.");
        }

        ivResultIcon.setColorFilter(color);
        tvVerdictLabel.setTextColor(color);
        tvConfidencePercent.setTextColor(color);
        progressConfidence.setProgressTintList(
                android.content.res.ColorStateList.valueOf(color));
        android.animation.ObjectAnimator
                .ofInt(progressConfidence, "progress", 0, outcome.score)
                .setDuration(900)
                .start();
    }

    // ══════════════════════════════════════════════════════════════════
    //  RESET
    // ══════════════════════════════════════════════════════════════════

    private void resetToPickerState() {
        selectedMediaUri = null;
        isVideo          = false;
        layoutPreviewArea.setVisibility(View.GONE);
        layoutProgress.setVisibility(View.GONE);
        layoutResult.setVisibility(View.GONE);
        btnAnalyse.setEnabled(false);
        ivMediaPreview.setImageURI(null);
        progressConfidence.setProgress(0);
    }

    // ══════════════════════════════════════════════════════════════════
    //  HELPERS
    // ══════════════════════════════════════════════════════════════════

    private File copyUriToTempFile(Uri uri) {
        try {
            String ext = isVideo ? ".mp4" : ".jpg";
            File tmp = File.createTempFile("garuda_df_", ext, getCacheDir());
            try (InputStream  in  = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            }
            return tmp;
        } catch (Exception e) {
            android.util.Log.e(TAG, "Failed to copy URI to temp file", e);
            return null;
        }
    }

    private String[] getFileInfo(Uri uri) {
        String name = "Unknown file", size = "? KB";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = c.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0) name = c.getString(ni);
                if (si >= 0) {
                    long bytes = c.getLong(si);
                    size = bytes < 1_048_576
                            ? String.format("%.1f KB", bytes / 1024f)
                            : String.format("%.1f MB", bytes / 1_048_576f);
                }
            }
        } catch (Exception ignored) {}
        return new String[]{name, size};
    }

    // ══════════════════════════════════════════════════════════════════
    //  DATA CLASS
    // ══════════════════════════════════════════════════════════════════

    private static class AnalysisOutcome {
        boolean success = false;
        int     score   = 0;
        String  status  = "";
        String  error   = null;
    }
}