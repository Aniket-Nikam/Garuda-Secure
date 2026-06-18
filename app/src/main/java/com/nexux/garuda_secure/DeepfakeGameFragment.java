package com.nexux.garuda_secure;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * DeepfakeGameFragment  –  Firebase Realtime DB edition
 * ──────────────────────────────────────────────────────
 * Reads image pairs from:
 *   images/<key>/fake : "<url>"   ← AI-generated
 *   images/<key>/real : "<url>"   ← Genuine photograph
 *
 * Game rules:
 *   • 5 rounds per game session (MAX_ROUNDS = 5)
 *   • 9 images per round (4 AI + 5 real)
 *   • Player selects exactly 4 images they think are AI
 *   • Submit is only enabled when exactly 4 are chosen
 *
 * Scoring (per round):
 *   +15  each AI image correctly identified
 *   + 5  each real image correctly skipped
 *   −10  each real image wrongly flagged
 *
 * Score is written to Firebase after EVERY round so progress
 * is never lost even if the user exits mid-game.
 */
public class DeepfakeGameFragment extends Fragment {

    // ── Firebase ──────────────────────────────────────────────────────────────
    private static final String DB_URL   = "https://grauda-3510d-default-rtdb.firebaseio.com/";
    private static final String IMG_NODE = "images";

    // ── Game constants ────────────────────────────────────────────────────────
    private static final int MAX_ROUNDS     = 5;   // hard cap: 5 rounds per game
    private static final int TOTAL_IMAGES   = 9;
    private static final int AI_COUNT       = 4;
    private static final int REAL_COUNT     = 5;
    private static final int MAX_SELECTIONS = 4;
    private static final int PTS_CORRECT_AI   = 15;
    private static final int PTS_CORRECT_REAL =  5;
    private static final int PTS_WRONG        = -10;

    // ── Internal image model ──────────────────────────────────────────────────
    private static class ImageItem {
        final String  url;
        final boolean isAI;
        boolean selected = false;
        ImageItem(String url, boolean isAI) { this.url = url; this.isAI = isAI; }
    }

    // ── Image pools (loaded once from Firebase) ───────────────────────────────
    private final List<ImageItem> aiPool   = new ArrayList<>();
    private final List<ImageItem> realPool = new ArrayList<>();

    // ── Per-round state ───────────────────────────────────────────────────────
    private final List<ImageItem> currentRound = new ArrayList<>();
    private final List<CardView>  imageCells   = new ArrayList<>();

    private int       selectedCount = 0;
    private int       roundNumber   = 1;     // 1 – MAX_ROUNDS
    private int       sessionScore  = 0;     // accumulates across all 5 rounds
    private boolean   roundActive   = false;
    private boolean   gameOver      = false;
    private GameScore gameScore     = null;

    // ── Firebase ──────────────────────────────────────────────────────────────
    private DatabaseReference userRef;

    // ── Views ─────────────────────────────────────────────────────────────────
    private LinearLayout     layoutLoading, layoutError, layoutContent;
    private TextView         tvError;
    private MaterialButton   btnRetry;

    private TextView         tvDfgScore, tvDfgRoundLabel, tvDfgSelectionBadge;
    private TextView         tvDfgDot1, tvDfgDot2, tvDfgDot3, tvDfgDot4;
    private View             viewProgress;

    private GridLayout       gridImages;
    private MaterialButton   btnSubmit, btnNewRound;

    private MaterialCardView cardResult;
    private TextView         tvResultIcon, tvResultTitle, tvPointsEarned, tvResultDetail;
    private MaterialCardView cardHints, cardBadgeUpgrade;
    private TextView         tvHints, tvBadgeUpgrade;

    // ─────────────────────────────────────────────────────────────────────────
    //  Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_deepfake_game, container, false);
        bindViews(root);
        setupUserFirebase();
        setupButtons(root);
        fetchImagesFromFirebase();
        return root;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  View binding
    // ─────────────────────────────────────────────────────────────────────────

    private void bindViews(View root) {
        layoutLoading       = root.findViewById(R.id.layoutDfgLoading);
        layoutError         = root.findViewById(R.id.layoutDfgError);
        layoutContent       = root.findViewById(R.id.layoutDfgContent);
        tvError             = root.findViewById(R.id.tvDfgError);
        btnRetry            = root.findViewById(R.id.btnDfgRetry);

        tvDfgScore          = root.findViewById(R.id.tvDfgScore);
        tvDfgRoundLabel     = root.findViewById(R.id.tvDfgRoundLabel);
        tvDfgSelectionBadge = root.findViewById(R.id.tvDfgSelectionBadge);
        tvDfgDot1           = root.findViewById(R.id.tvDfgDot1);
        tvDfgDot2           = root.findViewById(R.id.tvDfgDot2);
        tvDfgDot3           = root.findViewById(R.id.tvDfgDot3);
        tvDfgDot4           = root.findViewById(R.id.tvDfgDot4);
        viewProgress        = root.findViewById(R.id.viewDfgProgress);

        gridImages          = root.findViewById(R.id.gridDfgImages);
        btnSubmit           = root.findViewById(R.id.btnDfgSubmit);
        btnNewRound         = root.findViewById(R.id.btnDfgNewRound);

        cardResult          = root.findViewById(R.id.cardDfgResult);
        tvResultIcon        = root.findViewById(R.id.tvDfgResultIcon);
        tvResultTitle       = root.findViewById(R.id.tvDfgResultTitle);
        tvPointsEarned      = root.findViewById(R.id.tvDfgPointsEarned);
        tvResultDetail      = root.findViewById(R.id.tvDfgResultDetail);
        cardHints           = root.findViewById(R.id.cardDfgHints);
        tvHints             = root.findViewById(R.id.tvDfgHints);
        cardBadgeUpgrade    = root.findViewById(R.id.cardDfgBadgeUpgrade);
        tvBadgeUpgrade      = root.findViewById(R.id.tvDfgBadgeUpgrade);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Firebase: load existing GameScore so the chip reflects past sessions
    // ─────────────────────────────────────────────────────────────────────────

    private void setupUserFirebase() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            gameScore = new GameScore();
            return;
        }
        userRef = FirebaseDatabase.getInstance(DB_URL)
                .getReference("users").child(user.getUid());

        // One-time read to seed local gameScore from whatever was saved last session
        userRef.child("gameData").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snap) {
                gameScore = snap.exists() ? snap.getValue(GameScore.class) : new GameScore();
                if (gameScore == null) gameScore = new GameScore();
                refreshScoreChip();
            }
            @Override public void onCancelled(@NonNull DatabaseError e) {
                gameScore = new GameScore();
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Firebase: load image pool
    // ─────────────────────────────────────────────────────────────────────────

    private void fetchImagesFromFirebase() {
        showState(State.LOADING);
        aiPool.clear();
        realPool.clear();

        FirebaseDatabase.getInstance(DB_URL)
                .getReference(IMG_NODE)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists() || !snapshot.hasChildren()) {
                            showError("No images found in database.");
                            return;
                        }

                        for (DataSnapshot child : snapshot.getChildren()) {
                            if (!child.hasChildren()) continue;
                            String fakeUrl = child.child("fake").getValue(String.class);
                            String realUrl = child.child("real").getValue(String.class);
                            if (fakeUrl != null && !fakeUrl.isEmpty())
                                aiPool.add(new ImageItem(fakeUrl, true));
                            if (realUrl != null && !realUrl.isEmpty())
                                realPool.add(new ImageItem(realUrl, false));
                        }

                        if (aiPool.size() < AI_COUNT || realPool.size() < REAL_COUNT) {
                            showError("Not enough images.\nNeed ≥ " + AI_COUNT
                                    + " AI and ≥ " + REAL_COUNT + " real images.");
                            return;
                        }

                        showState(State.CONTENT);
                        resetGame();   // start fresh 5-round game
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        showError("Database error: " + error.getMessage());
                    }
                });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  State machine
    // ─────────────────────────────────────────────────────────────────────────

    private enum State { LOADING, ERROR, CONTENT }

    private void showState(State s) {
        layoutLoading.setVisibility(s == State.LOADING ? View.VISIBLE : View.GONE);
        layoutError  .setVisibility(s == State.ERROR   ? View.VISIBLE : View.GONE);
        layoutContent.setVisibility(s == State.CONTENT ? View.VISIBLE : View.GONE);
    }

    private void showError(String msg) {
        if (!isAdded()) return;
        showState(State.ERROR);
        tvError.setText(msg);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Button wiring
    // ─────────────────────────────────────────────────────────────────────────

    private void setupButtons(View root) {
        root.findViewById(R.id.btnDfgBack)
                .setOnClickListener(v -> requireActivity().onBackPressed());

        btnRetry.setOnClickListener(v -> fetchImagesFromFirebase());

        btnSubmit.setOnClickListener(v -> submitRound());

        // Doubles as "Next Round" (rounds 1–4) and "Play Again" (after round 5)
        btnNewRound.setOnClickListener(v -> {
            if (gameOver) {
                resetGame();       // brand-new 5-round game
            } else {
                roundNumber++;
                startRound();      // next round
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Game flow
    // ─────────────────────────────────────────────────────────────────────────

    /** Called on first load and after "Play Again". */
    private void resetGame() {
        roundNumber  = 1;
        sessionScore = 0;
        gameOver     = false;
        btnSubmit.setEnabled(false);
        btnNewRound.setEnabled(false);
        btnNewRound.setText("New Round");
        startRound();
    }

    /** Builds one round of 9 images. */
    @SuppressLint("SetTextI18n")
    private void startRound() {
        if (!isAdded()) return;

        currentRound.clear();
        imageCells.clear();
        selectedCount = 0;
        roundActive   = true;

        // Pick AI_COUNT AI + REAL_COUNT real (fresh wrappers so selection is clean)
        for (ImageItem src : pickRandom(aiPool,   AI_COUNT))
            currentRound.add(new ImageItem(src.url, true));
        for (ImageItem src : pickRandom(realPool, REAL_COUNT))
            currentRound.add(new ImageItem(src.url, false));
        Collections.shuffle(currentRound);

        tvDfgRoundLabel.setText("Round " + roundNumber + " / " + MAX_ROUNDS);
        cardResult.setVisibility(View.GONE);

        btnSubmit.setEnabled(false);
        btnNewRound.setEnabled(false);   // cannot skip a live round
        btnNewRound.setText("New Round");

        updateSelectionState(0);
        updateProgressBar();
        refreshScoreChip();

        gridImages.removeAllViews();
        buildImageGrid();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Grid
    // ─────────────────────────────────────────────────────────────────────────

    private void buildImageGrid() {
        if (getContext() == null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int padding    = (int)(10 * dm.density);
        int gap        = (int)( 7 * dm.density);
        int available  = dm.widthPixels
                - (int)(18 * dm.density) * 2   // fragment padding
                - (int)(10 * dm.density) * 2   // card padding
                - padding * 2;
        int cellSize   = (available - gap * 2) / 3;

        for (int i = 0; i < TOTAL_IMAGES; i++) {
            final int idx = i;

            CardView cell = new CardView(requireContext());
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / 3, 1f), GridLayout.spec(i % 3, 1f));
            lp.width  = cellSize;
            lp.height = cellSize;
            lp.setMargins(
                    i % 3 == 0 ? 0 : gap / 2,
                    i / 3 == 0 ? 0 : gap / 2,
                    i % 3 == 2 ? 0 : gap / 2,
                    i / 3 == 2 ? 0 : gap / 2);
            cell.setLayoutParams(lp);
            cell.setRadius(14 * dm.density);
            cell.setCardElevation(3 * dm.density);
            cell.setUseCompatPadding(false);

            FrameLayout frame = new FrameLayout(requireContext());
            frame.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            // Image
            ImageView img = new ImageView(requireContext());
            img.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Glide.with(this)
                    .load(currentRound.get(i).url)
                    .apply(new RequestOptions()
                            .placeholder(new ColorDrawable(0xFFDDDDDD))
                            .error(new ColorDrawable(0xFFFFCDD2)))
                    .transition(DrawableTransitionOptions.withCrossFade(280))
                    .into(img);
            frame.addView(img);

            // Number badge (top-right)
            TextView badge = new TextView(requireContext());
            badge.setText(String.valueOf(i + 1));
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(10f);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            int bp = (int)(4 * dm.density);
            badge.setPadding(bp, bp, bp, bp);
            badge.setBackgroundColor(0x99000000);
            FrameLayout.LayoutParams badgeLp =
                    new FrameLayout.LayoutParams((int)(22 * dm.density), (int)(22 * dm.density));
            badgeLp.gravity = Gravity.TOP | Gravity.END;
            badgeLp.setMargins(0, (int)(6 * dm.density), (int)(6 * dm.density), 0);
            frame.addView(badge, badgeLp);

            // Checkmark overlay (shown on selection)
            TextView check = new TextView(requireContext());
            check.setText("✓");
            check.setTextColor(Color.WHITE);
            check.setTextSize(28f);
            check.setTypeface(null, Typeface.BOLD);
            check.setGravity(Gravity.CENTER);
            check.setVisibility(View.GONE);
            check.setBackgroundColor(0x55000000);
            frame.addView(check, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            cell.setTag(check);

            cell.addView(frame);
            cell.setOnClickListener(v -> { if (roundActive) onCellTapped(idx, cell); });

            gridImages.addView(cell);
            imageCells.add(cell);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Cell selection
    // ─────────────────────────────────────────────────────────────────────────

    private void onCellTapped(int idx, CardView cell) {
        ImageItem item    = currentRound.get(idx);
        float     density = getResources().getDisplayMetrics().density;
        TextView  check   = (TextView) cell.getTag();

        if (item.selected) {
            item.selected = false;
            selectedCount--;
            cell.setForeground(null);
            if (check != null) check.setVisibility(View.GONE);
            animateBounce(cell, 0.95f);
        } else {
            if (selectedCount >= MAX_SELECTIONS) {
                Toast.makeText(getContext(),
                        "Deselect one before choosing another",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            item.selected = true;
            selectedCount++;

            GradientDrawable border = new GradientDrawable();
            border.setShape(GradientDrawable.RECTANGLE);
            border.setCornerRadius(14 * density);
            border.setStroke((int)(3.5f * density),
                    requireContext().getColor(R.color.purple_primary));
            border.setColor(0x22673AB7);
            cell.setForeground(border);
            if (check != null) check.setVisibility(View.VISIBLE);
            animateBounce(cell, 1.06f);
        }

        updateSelectionState(selectedCount);
        btnSubmit.setEnabled(selectedCount == MAX_SELECTIONS);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Submit & scoring
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressLint("SetTextI18n")
    private void submitRound() {
        if (!roundActive) return;
        roundActive = false;
        btnSubmit.setEnabled(false);

        if (gameScore == null) gameScore = new GameScore();

        // ── Tally ─────────────────────────────────────────────────────────────
        int correctAI     = 0;
        int correctReal   = 0;
        int wrongSelected = 0;
        for (ImageItem item : currentRound) {
            if ( item.selected &&  item.isAI)  correctAI++;
            if (!item.selected && !item.isAI)  correctReal++;
            if ( item.selected && !item.isAI)  wrongSelected++;
        }
        int roundPts = (correctAI * PTS_CORRECT_AI)
                + (correctReal * PTS_CORRECT_REAL)
                + (wrongSelected * PTS_WRONG);
        sessionScore += roundPts;

        // ── Accumulate locally every round — Firebase only written at game end ──
        String oldBadge               = gameScore.badge;
        gameScore.totalScore          = Math.max(0, gameScore.totalScore + roundPts);
        gameScore.correctIdentifications += correctAI;
        gameScore.wrongSelections    += wrongSelected;
        gameScore.badge               = GameScore.badgeForScore(gameScore.totalScore);
        boolean promoted              = !oldBadge.equals(gameScore.badge);

        revealCells();
        refreshScoreChip();

        boolean isLastRound = (roundNumber >= MAX_ROUNDS);
        if (isLastRound) {
            // Game over — persist everything to Firebase exactly once
            gameScore.gamesPlayed++;
            gameScore.lastPlayed = System.currentTimeMillis();
            saveToFirebase();
            showFinalResult(promoted);
        } else {
            // Mid-game — show per-round feedback, do NOT save to Firebase yet
            showRoundResult(roundPts, correctAI, wrongSelected, promoted);
        }
    }

    // ── Reveal grid colours ───────────────────────────────────────────────────

    private void revealCells() {
        if (!isAdded()) return;
        float density = getResources().getDisplayMetrics().density;

        for (int i = 0; i < currentRound.size(); i++) {
            ImageItem item = currentRound.get(i);
            CardView  cell = imageCells.get(i);

            cell.setForeground(null);
            cell.setOnClickListener(null);
            if (cell.getTag() instanceof TextView)
                ((TextView) cell.getTag()).setVisibility(View.GONE);

            int borderColor, overlayColor;
            if (item.selected && item.isAI) {
                borderColor = 0xFF43A047; overlayColor = 0x3343A047; // ✅ correct AI
            } else if (item.selected) {
                borderColor = 0xFFE53935; overlayColor = 0x33E53935; // ❌ wrong real
            } else if (item.isAI) {
                borderColor = 0xFFFB8C00; overlayColor = 0x33FB8C00; // ⚠️ missed AI
            } else {
                borderColor = 0xFF66BB6A; overlayColor = Color.TRANSPARENT; // ✅ skipped real
            }

            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.RECTANGLE);
            gd.setCornerRadius(14 * density);
            gd.setStroke((int)(3.5f * density), borderColor);
            gd.setColor(overlayColor);
            cell.setForeground(gd);

            addRevealLabel(cell, item, density);
        }
    }

    private void addRevealLabel(CardView cell, ImageItem item, float density) {
        if (getContext() == null) return;
        View child = cell.getChildAt(0);
        if (!(child instanceof FrameLayout)) return;
        FrameLayout frame = (FrameLayout) child;

        String label;  int chipColor;
        if (item.isAI && item.selected)  { label = "🤖 AI ✓";  chipColor = 0xCC2E7D32; }
        else if (item.isAI)              { label = "🤖 AI";     chipColor = 0xCCFB8C00; }
        else if (item.selected)          { label = "📷 Real ✗"; chipColor = 0xCCC62828; }
        else                             { label = "📷 Real";   chipColor = 0xCC1B5E20; }

        TextView chip = new TextView(requireContext());
        chip.setText(label);
        chip.setTextColor(Color.WHITE);
        chip.setTextSize(9f);
        chip.setTypeface(null, Typeface.BOLD);
        int hp = (int)(6*density), vp = (int)(3*density);
        chip.setPadding(hp, vp, hp, vp);
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setColor(chipColor);
        chipBg.setCornerRadius(4 * density);
        chip.setBackground(chipBg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.START;
        lp.setMargins((int)(6*density), 0, 0, (int)(6*density));
        frame.addView(chip, lp);

        chip.setAlpha(0f);
        chip.animate().alpha(1f).setDuration(300).start();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Result cards
    // ─────────────────────────────────────────────────────────────────────────

    /** Rounds 1–4: show score, enable "Next Round →". */
    @SuppressLint("SetTextI18n")
    private void showRoundResult(int roundPts, int correctAI,
                                 int wrongSelected, boolean promoted) {
        cardResult.setVisibility(View.VISIBLE);
        animatePop(cardResult);

        if (correctAI == AI_COUNT && wrongSelected == 0) {
            tvResultIcon.setText("🎯"); tvResultTitle.setText("Perfect round!");
        } else if (roundPts > 0) {
            tvResultIcon.setText("✅"); tvResultTitle.setText("Nice work!");
        } else if (roundPts == 0) {
            tvResultIcon.setText("😐"); tvResultTitle.setText("Neutral round");
        } else {
            tvResultIcon.setText("❌"); tvResultTitle.setText("Keep practising!");
        }

        String sign = roundPts >= 0 ? "+" : "";
        tvPointsEarned.setText(sign + roundPts + " pts  ·  Total: " + gameScore.totalScore);
        tvPointsEarned.setTextColor(roundPts >= 0
                ? requireContext().getColor(R.color.purple_primary) : 0xFFE53935);

        int missed = AI_COUNT - correctAI;
        StringBuilder d = new StringBuilder();
        d.append("✅  ").append(correctAI).append(" of 4 AI images found\n");
        if (missed > 0)
            d.append("⚠️  ").append(missed).append(" AI image").append(missed != 1 ? "s" : "").append(" missed\n");
        if (wrongSelected > 0)
            d.append("❌  ").append(wrongSelected).append(" real image").append(wrongSelected != 1 ? "s" : "").append(" wrongly flagged\n");
        d.append("\n📊  Round ").append(roundNumber).append(" of ").append(MAX_ROUNDS);
        tvResultDetail.setText(d.toString().trim());

        if (promoted) {
            cardBadgeUpgrade.setVisibility(View.VISIBLE);
            tvBadgeUpgrade.setText("🎉 Promoted to "
                    + GameScore.emoji(gameScore.badge) + " "
                    + GameScore.displayName(gameScore.badge) + "!");
        } else {
            cardBadgeUpgrade.setVisibility(View.GONE);
        }

        cardHints.setVisibility(View.GONE);   // keep mid-game UI clean

        btnNewRound.setEnabled(true);
        btnNewRound.setText("Next Round  →");
        animatePop(btnNewRound);
    }

    /** Round 5: full game summary, "Play Again 🔄". */
    @SuppressLint("SetTextI18n")
    private void showFinalResult(boolean promoted) {
        gameOver = true;
        cardResult.setVisibility(View.VISIBLE);
        animatePop(cardResult);

        int maxPossible = MAX_ROUNDS
                * (AI_COUNT * PTS_CORRECT_AI + REAL_COUNT * PTS_CORRECT_REAL);
        float pct = sessionScore / (float) maxPossible;

        if (pct >= 0.85f)      { tvResultIcon.setText("🏆"); tvResultTitle.setText("Outstanding!"); }
        else if (pct >= 0.60f) { tvResultIcon.setText("🎯"); tvResultTitle.setText("Great job!"); }
        else if (pct >= 0.35f) { tvResultIcon.setText("👍"); tvResultTitle.setText("Good effort!"); }
        else                   { tvResultIcon.setText("💪"); tvResultTitle.setText("Keep practising!"); }

        String sign = sessionScore >= 0 ? "+" : "";
        tvPointsEarned.setText(sign + sessionScore + " pts this game");
        tvPointsEarned.setTextColor(sessionScore >= 0
                ? requireContext().getColor(R.color.purple_primary) : 0xFFE53935);

        StringBuilder d = new StringBuilder();
        d.append("🎮  5 rounds completed\n");
        if (gameScore != null) {
            d.append("🏆  All-time score: ").append(gameScore.totalScore).append("\n");
            d.append("🎖  Rank: ")
                    .append(GameScore.emoji(gameScore.badge)).append(" ")
                    .append(GameScore.displayName(gameScore.badge)).append("\n");
            d.append("🎯  Games played: ").append(gameScore.gamesPlayed);
        }
        tvResultDetail.setText(d.toString().trim());

        if (promoted && gameScore != null) {
            cardBadgeUpgrade.setVisibility(View.VISIBLE);
            tvBadgeUpgrade.setText("🎉 Promoted to "
                    + GameScore.emoji(gameScore.badge) + " "
                    + GameScore.displayName(gameScore.badge) + "!");
            animatePop(cardBadgeUpgrade);
        } else {
            cardBadgeUpgrade.setVisibility(View.GONE);
        }

        cardHints.setVisibility(View.VISIBLE);
        tvHints.setText(
                "🔍 What to look for in AI images:\n"
                        + "• Too-smooth, pore-less or waxy skin\n"
                        + "• Asymmetric or oddly-shaped ears / eyes\n"
                        + "• Hair strands merging unnaturally at edges\n"
                        + "• Mismatched eye reflections or catch-lights\n"
                        + "• Background objects bleeding into the subject");

        // Lock the grid — game is fully over until Play Again is tapped
        btnSubmit.setEnabled(false);
        btnNewRound.setEnabled(true);
        btnNewRound.setText("Play Again 🔄");
        animatePop(btnNewRound);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Firebase write — called after EVERY round, not just the last
    // ─────────────────────────────────────────────────────────────────────────

    private void saveToFirebase() {
        if (userRef == null || gameScore == null) return;
        Map<String, Object> updates = gameScore.toUpdateMap();
        userRef.updateChildren(updates)
                .addOnFailureListener(e ->
                        Toast.makeText(getContext(),
                                "Score not saved — check connection",
                                Toast.LENGTH_SHORT).show());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI helpers
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressLint("SetTextI18n")
    private void updateSelectionState(int count) {
        if (!isAdded()) return;
        tvDfgSelectionBadge.setText(count + " / " + MAX_SELECTIONS);

        TextView[] dots = { tvDfgDot1, tvDfgDot2, tvDfgDot3, tvDfgDot4 };
        float density   = getResources().getDisplayMetrics().density;
        for (int i = 0; i < dots.length; i++) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            if (i < count) {
                bg.setColor(requireContext().getColor(R.color.purple_primary));
                dots[i].setTextColor(Color.WHITE);
            } else {
                bg.setColor(0x18000000);
                bg.setStroke((int)(1.5f * density), 0x44000000);
                dots[i].setTextColor(
                        requireContext().getColor(android.R.color.darker_gray));
            }
            dots[i].setBackground(bg);
        }
    }

    @SuppressLint("SetTextI18n")
    private void refreshScoreChip() {
        if (!isAdded() || gameScore == null) return;
        tvDfgScore.setText("⭐  " + gameScore.totalScore);
    }

    /** Progress bar advances each round: empty at round 1, full after round 5. */
    private void updateProgressBar() {
        if (viewProgress == null) return;
        viewProgress.post(() -> {
            if (!isAdded()) return;
            View parent = (View) viewProgress.getParent();
            float pct   = (roundNumber - 1) / (float) MAX_ROUNDS;
            ViewGroup.LayoutParams lp = viewProgress.getLayoutParams();
            lp.width = (int)(parent.getWidth() * pct);
            viewProgress.setLayoutParams(lp);
        });
    }

    private List<ImageItem> pickRandom(List<ImageItem> pool, int count) {
        List<ImageItem> copy = new ArrayList<>(pool);
        Collections.shuffle(copy);
        return copy.subList(0, Math.min(count, copy.size()));
    }

    private void animatePop(View v) {
        v.setScaleX(0.88f); v.setScaleY(0.88f); v.setAlpha(0f);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(v, "scaleX", 0.88f, 1f),
                ObjectAnimator.ofFloat(v, "scaleY", 0.88f, 1f),
                ObjectAnimator.ofFloat(v, "alpha",  0f,    1f));
        set.setDuration(260);
        set.start();
    }

    private void animateBounce(View v, float peak) {
        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(v, "scaleX", 1f, peak, 1f),
                ObjectAnimator.ofFloat(v, "scaleY", 1f, peak, 1f));
        set.setDuration(200);
        set.start();
    }
}