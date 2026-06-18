package com.nexux.garuda_secure;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.Target;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RealOrFakeGameFragment — Firebase Realtime DB edition
 * ──────────────────────────────────────────────────────
 * DB URL read automatically from google-services.json via FirebaseDatabase.getInstance().
 * Cards are disabled until BOTH images finish loading.
 * Scoring: +20 correct | −5 wrong | +5 streak bonus per answer after 3×
 */
public class RealOrFakeGameFragment extends Fragment {

    private static final int PTS_CORRECT      = 20;
    private static final int PTS_WRONG        = -5;
    private static final int STREAK_BONUS     = 5;
    private static final int STREAK_THRESHOLD = 3;

    private static class ImagePair {
        final String fakeUrl;
        final String realUrl;
        ImagePair(String fakeUrl, String realUrl) {
            this.fakeUrl = fakeUrl;
            this.realUrl = realUrl;
        }
    }

    // ── State ─────────────────────────────────────────────────────────────────
    private final List<ImagePair> allPairs  = new ArrayList<>();
    private final List<ImagePair> remaining = new ArrayList<>();

    private boolean[] currentIsReal = new boolean[2];
    private String[]  currentUrls   = new String[2];
    private int       imagesLoaded  = 0;

    private int       questionIndex   = 0;
    private int       totalQuestions  = 0;
    private int       sessionScore    = 0;
    private int       correctStreak   = 0;
    private int       correctThisGame = 0;
    private int       wrongThisGame   = 0;
    private boolean   questionActive  = false;
    private GameScore gameScore       = null;

    // ── Firebase ──────────────────────────────────────────────────────────────
    private DatabaseReference userRef;
    private DatabaseReference imagesRef;

    // ── Views ─────────────────────────────────────────────────────────────────
    private LinearLayout     layoutLoading, layoutError, layoutContent;
    private TextView         tvError;
    private MaterialButton   btnRetry;
    private TextView         tvRofScore, tvRofQuestionLabel;
    private TextView         tvRofInstruction, tvRofStreakBadge, tvRofCategory;
    private MaterialCardView cardRofLeft, cardRofRight;
    private ImageView        imgRofLeft, imgRofRight;
    private View             shimmerLeft, shimmerRight;
    private TextView         tvRofLeftLabel, tvRofRightLabel;
    private TextView         tvLoadingHint;
    private MaterialCardView cardRofResult;
    private TextView         tvRofResultIcon, tvRofResultTitle, tvRofPointsEarned;
    private TextView         tvRofResultDetail, tvRofHints, tvRofBadgeUpgrade;
    private MaterialCardView cardRofHints, layoutRofBadgeUpgrade;
    private MaterialButton   btnRofNext, btnRofFinish;
    private View             viewRofProgress;

    // ─────────────────────────────────────────────────────────────────────────
    //  Lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_real_or_fake_game, container, false);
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
        layoutLoading         = root.findViewById(R.id.layoutRofLoading);
        layoutError           = root.findViewById(R.id.layoutRofError);
        layoutContent         = root.findViewById(R.id.layoutRofContent);
        tvError               = root.findViewById(R.id.tvRofError);
        btnRetry              = root.findViewById(R.id.btnRofRetry);
        tvRofScore            = root.findViewById(R.id.tvRofScore);
        tvRofQuestionLabel    = root.findViewById(R.id.tvRofQuestionLabel);
        tvRofInstruction      = root.findViewById(R.id.tvRofInstruction);
        tvRofStreakBadge      = root.findViewById(R.id.tvRofStreakBadge);
        tvRofCategory         = root.findViewById(R.id.tvRofCategory);
        cardRofLeft           = root.findViewById(R.id.cardRofLeft);
        cardRofRight          = root.findViewById(R.id.cardRofRight);
        imgRofLeft            = root.findViewById(R.id.imgRofLeft);
        imgRofRight           = root.findViewById(R.id.imgRofRight);
        shimmerLeft           = root.findViewById(R.id.shimmerRofLeft);
        shimmerRight          = root.findViewById(R.id.shimmerRofRight);
        tvRofLeftLabel        = root.findViewById(R.id.tvRofLeftLabel);
        tvRofRightLabel       = root.findViewById(R.id.tvRofRightLabel);
        tvLoadingHint         = root.findViewById(R.id.tvRofLoadingHint);
        cardRofResult         = root.findViewById(R.id.cardRofResult);
        tvRofResultIcon       = root.findViewById(R.id.tvRofResultIcon);
        tvRofResultTitle      = root.findViewById(R.id.tvRofResultTitle);
        tvRofPointsEarned     = root.findViewById(R.id.tvRofPointsEarned);
        tvRofResultDetail     = root.findViewById(R.id.tvRofResultDetail);
        cardRofHints          = root.findViewById(R.id.cardRofHints);
        tvRofHints            = root.findViewById(R.id.tvRofHints);
        layoutRofBadgeUpgrade = root.findViewById(R.id.layoutRofBadgeUpgrade);
        tvRofBadgeUpgrade     = root.findViewById(R.id.tvRofBadgeUpgrade);
        btnRofNext            = root.findViewById(R.id.btnRofNext);
        btnRofFinish          = root.findViewById(R.id.btnRofFinish);
        viewRofProgress       = root.findViewById(R.id.viewRofProgress);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Firebase: user game data
    // ─────────────────────────────────────────────────────────────────────────

    private void setupUserFirebase() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) { gameScore = new GameScore(); return; }
        userRef = FirebaseDatabase.getInstance()
                .getReference("users").child(user.getUid());
        userRef.child("gameData").addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snap) {
                gameScore = snap.exists() ? snap.getValue(GameScore.class) : new GameScore();
                if (gameScore == null) gameScore = new GameScore();
                refreshScoreChip();
            }
            @Override public void onCancelled(@NonNull DatabaseError e) { gameScore = new GameScore(); }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Firebase: load images
    // ─────────────────────────────────────────────────────────────────────────

    private void fetchImagesFromFirebase() {
        showState(State.LOADING);
        imagesRef = FirebaseDatabase.getInstance().getReference("images");
        imagesRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists() || !snapshot.hasChildren()) {
                    showError("No images found in database.");
                    return;
                }

                allPairs.clear();
                HashMap<String, String> fakeMap = new HashMap<>();
                HashMap<String, String> realMap = new HashMap<>();

                for (DataSnapshot child : snapshot.getChildren()) {
                    String key = child.getKey();
                    if (key == null) continue;
                    if (child.hasChildren()) {
                        String fakeUrl = child.child("fake").getValue(String.class);
                        String realUrl = child.child("real").getValue(String.class);
                        if (fakeUrl != null && !fakeUrl.isEmpty()
                                && realUrl != null && !realUrl.isEmpty()) {
                            allPairs.add(new ImagePair(fakeUrl, realUrl));
                        }
                    } else {
                        String url = child.getValue(String.class);
                        if (url == null || url.isEmpty()) continue;
                        if (key.endsWith("fake"))
                            fakeMap.put(key.substring(0, key.length() - 4), url);
                        else if (key.endsWith("real"))
                            realMap.put(key.substring(0, key.length() - 4), url);
                    }
                }

                for (String prefix : fakeMap.keySet()) {
                    if (realMap.containsKey(prefix))
                        allPairs.add(new ImagePair(fakeMap.get(prefix), realMap.get(prefix)));
                }

                if (allPairs.isEmpty()) {
                    showError("No valid image pairs found.\nCheck keys end with 'fake' / 'real'.");
                    return;
                }

                Collections.shuffle(allPairs);
                remaining.addAll(allPairs);
                totalQuestions = allPairs.size();
                questionIndex  = 0;
                showState(State.CONTENT);
                nextQuestion();

                if (remaining.size() > 1 && getContext() != null) {
                    ImagePair second = remaining.get(1);
                    Glide.with(requireContext()).load(second.fakeUrl).preload();
                    Glide.with(requireContext()).load(second.realUrl).preload();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                showError("Database error: " + error.getMessage());
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI States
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
    //  Buttons
    // ─────────────────────────────────────────────────────────────────────────

    private void setupButtons(View root) {
        root.findViewById(R.id.btnRofBack)
                .setOnClickListener(v -> requireActivity().onBackPressed());
        btnRetry.setOnClickListener(v -> {
            allPairs.clear();
            remaining.clear();
            fetchImagesFromFirebase();
        });
        btnRofNext.setOnClickListener(v -> { questionIndex++; nextQuestion(); });
        btnRofFinish.setOnClickListener(v -> resetAndRestart());
    }

    private void resetAndRestart() {
        questionIndex   = 0;
        sessionScore    = 0;
        correctStreak   = 0;
        correctThisGame = 0;
        wrongThisGame   = 0;
        remaining.clear();
        remaining.addAll(allPairs);
        Collections.shuffle(remaining);
        cardRofResult.setVisibility(View.GONE);
        nextQuestion();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Game flow
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressLint("SetTextI18n")
    private void nextQuestion() {
        if (!isAdded()) return;

        if (questionIndex >= remaining.size()) {
            if (gameScore != null) {
                gameScore.gamesPlayed++;
                gameScore.lastPlayed = System.currentTimeMillis();
                saveToFirebase();
            }
            showFinalResult();
            return;
        }

        questionActive = true;
        imagesLoaded   = 0;
        cardRofResult.setVisibility(View.GONE);
        btnRofNext.setVisibility(View.GONE);
        btnRofFinish.setVisibility(View.GONE);

        setCardsEnabled(false);
        if (tvLoadingHint != null) tvLoadingHint.setVisibility(View.VISIBLE);

        ImagePair pair     = remaining.get(questionIndex);
        boolean realOnLeft = Math.random() < 0.5;
        if (realOnLeft) {
            currentUrls[0] = pair.realUrl; currentIsReal[0] = true;
            currentUrls[1] = pair.fakeUrl; currentIsReal[1] = false;
        } else {
            currentUrls[0] = pair.fakeUrl; currentIsReal[0] = false;
            currentUrls[1] = pair.realUrl; currentIsReal[1] = true;
        }

        resetCard(cardRofLeft);
        resetCard(cardRofRight);
        tvRofLeftLabel.setVisibility(View.GONE);
        tvRofRightLabel.setVisibility(View.GONE);

        if (correctStreak >= STREAK_THRESHOLD) {
            tvRofStreakBadge.setVisibility(View.VISIBLE);
            tvRofStreakBadge.setText("🔥 " + correctStreak + "× streak!");
        } else {
            tvRofStreakBadge.setVisibility(View.GONE);
        }

        loadImage(imgRofLeft,  shimmerLeft,  currentUrls[0], this::onImageLoaded);
        loadImage(imgRofRight, shimmerRight, currentUrls[1], this::onImageLoaded);

        tvRofQuestionLabel.setText("Question " + (questionIndex + 1) + " / " + totalQuestions);
        tvRofInstruction.setText("Which photo is REAL? 📷");
        updateProgress();
        refreshScoreChip();
    }

    private void onImageLoaded() {
        imagesLoaded++;
        if (imagesLoaded >= 2) {
            setCardsEnabled(true);
            if (tvLoadingHint != null) tvLoadingHint.setVisibility(View.GONE);
        }
    }

    private void setCardsEnabled(boolean enabled) {
        cardRofLeft.setClickable(enabled);
        cardRofRight.setClickable(enabled);
        cardRofLeft.setAlpha(enabled ? 1f : 0.7f);
        cardRofRight.setAlpha(enabled ? 1f : 0.7f);
        if (enabled) {
            cardRofLeft .setOnClickListener(v -> { if (questionActive) onPicked(0); });
            cardRofRight.setOnClickListener(v -> { if (questionActive) onPicked(1); });
        } else {
            cardRofLeft .setOnClickListener(null);
            cardRofRight.setOnClickListener(null);
        }
    }

    @SuppressLint("SetTextI18n")
    private void onPicked(int idx) {
        questionActive = false;
        setCardsEnabled(false);
        preloadNextPair();

        boolean correct = currentIsReal[idx];
        if (gameScore == null) gameScore = new GameScore();

        int pts;
        if (correct) {
            correctStreak++;
            int bonus = (correctStreak >= STREAK_THRESHOLD) ? STREAK_BONUS : 0;
            pts = PTS_CORRECT + bonus;
            correctThisGame++;
            gameScore.correctIdentifications++;
        } else {
            correctStreak = 0;
            pts = PTS_WRONG;
            wrongThisGame++;
            gameScore.wrongSelections++;
        }

        sessionScore        += pts;
        gameScore.totalScore = Math.max(0, gameScore.totalScore + pts);
        gameScore.badge      = GameScore.badgeForScore(gameScore.totalScore);
        refreshScoreChip();
        revealCards(idx, correct);

        String ptsLabel = pts >= 0 ? "+" + pts + " pts" : pts + " pts";
        if (correct) {
            String streakMsg = (correctStreak >= STREAK_THRESHOLD)
                    ? "  🔥 +" + STREAK_BONUS + " streak bonus!" : "";
            showQuestionFeedback(true, ptsLabel + streakMsg,
                    "Real photos have natural pores, asymmetry, and organic lighting.");
        } else {
            showQuestionFeedback(false, ptsLabel,
                    "AI images often show too-perfect skin, blurred edges, or odd backgrounds.");
        }

        boolean isLast = (questionIndex >= remaining.size() - 1);
        if (isLast) {
            gameScore.gamesPlayed++;
            gameScore.lastPlayed = System.currentTimeMillis();
            saveToFirebase();
            new Handler(Looper.getMainLooper()).postDelayed(this::showFinalResult, 1200);
        } else {
            btnRofNext.setVisibility(View.VISIBLE);
            animatePop(btnRofNext);
        }
    }

    private void revealCards(int pickedIdx, boolean correct) {
        if (!isAdded()) return;
        float dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < 2; i++) {
            MaterialCardView card = (i == 0) ? cardRofLeft : cardRofRight;
            TextView chip        = (i == 0) ? tvRofLeftLabel : tvRofRightLabel;
            int strokeColor = (i == pickedIdx)
                    ? (correct ? 0xFF43A047 : 0xFFE53935)
                    : (currentIsReal[i] ? 0xFF43A047 : 0xFFE53935);
            card.setStrokeWidth((int)(4 * dp));
            card.setStrokeColor(strokeColor);
            chip.setText(currentIsReal[i] ? "📷 Real" : "🤖 AI");
            chip.setBackgroundColor(currentIsReal[i] ? 0xCC2E7D32 : 0xCC3949AB);
            chip.setVisibility(View.VISIBLE);
        }
    }

    private void resetCard(MaterialCardView card) {
        card.setStrokeWidth(0);
        card.setStrokeColor(0);
    }

    @SuppressLint("SetTextI18n")
    private void showQuestionFeedback(boolean correct, String ptsText, String hint) {
        cardRofResult.setVisibility(View.VISIBLE);
        animatePop(cardRofResult);
        tvRofResultIcon .setText(correct ? "✅" : "❌");
        tvRofResultTitle.setText(correct ? "Got it!" : "Not quite!");
        tvRofPointsEarned.setText(ptsText);
        tvRofPointsEarned.setTextColor(correct
                ? requireContext().getColor(R.color.purple_primary) : 0xFFE53935);
        tvRofResultDetail.setText("💡 " + hint);
        cardRofHints.setVisibility(View.GONE);
        layoutRofBadgeUpgrade.setVisibility(View.GONE);
        btnRofFinish.setVisibility(View.GONE);
    }

    @SuppressLint("SetTextI18n")
    private void showFinalResult() {
        if (!isAdded()) return;
        cardRofResult.setVisibility(View.VISIBLE);
        btnRofNext.setVisibility(View.GONE);
        btnRofFinish.setVisibility(View.VISIBLE);

        String title;
        if (sessionScore > totalQuestions * PTS_CORRECT * 0.8) title = "Outstanding! 🎯";
        else if (sessionScore > 0)                               title = "Good work! 👍";
        else                                                     title = "Keep practising! 💪";

        tvRofResultIcon .setText("🏆");
        tvRofResultTitle.setText(title);
        String sign = sessionScore >= 0 ? "+" : "";
        tvRofPointsEarned.setText(sign + sessionScore + " pts this game");
        tvRofPointsEarned.setTextColor(sessionScore >= 0
                ? requireContext().getColor(R.color.purple_primary) : 0xFFE53935);

        if (gameScore != null) {
            tvRofResultDetail.setText(
                    "✅  " + correctThisGame + " correct\n"
                            + "❌  " + wrongThisGame + " wrong\n"
                            + "\n🏅  Total score: " + gameScore.totalScore
                            + "\n🎖  Rank: " + GameScore.emoji(gameScore.badge)
                            + " " + GameScore.displayName(gameScore.badge));
            layoutRofBadgeUpgrade.setVisibility(View.GONE);
        }

        cardRofHints.setVisibility(View.VISIBLE);
        tvRofHints.setText(
                "🔍 AI tells to look for:\n"
                        + "• Too-smooth, pore-less skin\n"
                        + "• Asymmetric or blurred ears\n"
                        + "• Odd hair at the edges\n"
                        + "• Mismatched eye reflections\n"
                        + "• Unnatural background merging");
        animatePop(cardRofResult);
    }

    private void saveToFirebase() {
        if (userRef == null || gameScore == null) return;
        Map<String, Object> updates = gameScore.toUpdateMap();
        userRef.updateChildren(updates)
                .addOnFailureListener(e ->
                        Toast.makeText(getContext(), "Could not save score", Toast.LENGTH_SHORT).show());
    }

    @SuppressLint("SetTextI18n")
    private void refreshScoreChip() {
        if (!isAdded() || gameScore == null) return;
        tvRofScore.setText("⭐  " + gameScore.totalScore);
    }

    private void updateProgress() {
        if (viewRofProgress == null || totalQuestions == 0) return;
        viewRofProgress.post(() -> {
            if (!isAdded()) return;
            View parent = (View) viewRofProgress.getParent();
            int filled = (int) ((questionIndex / (float) totalQuestions) * parent.getWidth());
            ViewGroup.LayoutParams lp = viewRofProgress.getLayoutParams();
            lp.width = Math.max(0, filled);
            viewRofProgress.setLayoutParams(lp);
        });
    }

    private void preloadNextPair() {
        int next = questionIndex + 1;
        if (getContext() == null || next >= remaining.size()) return;
        ImagePair n = remaining.get(next);
        Glide.with(requireContext()).load(n.fakeUrl).preload();
        Glide.with(requireContext()).load(n.realUrl).preload();
    }

    private void loadImage(ImageView iv, View shimmer, String url, Runnable onLoaded) {
        if (getContext() == null) return;
        shimmer.setVisibility(View.VISIBLE);
        iv.setImageDrawable(null);
        Glide.with(this)
                .load(url)
                .apply(new RequestOptions()
                        .placeholder(new ColorDrawable(0xFFDDDDDD))
                        .error(new ColorDrawable(0xFFFFCDD2)))
                .transition(DrawableTransitionOptions.withCrossFade(300))
                .listener(new RequestListener<android.graphics.drawable.Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                Target<android.graphics.drawable.Drawable> target,
                                                boolean isFirstResource) {
                        shimmer.setVisibility(View.GONE);
                        if (onLoaded != null) onLoaded.run();
                        return false;
                    }
                    @Override
                    public boolean onResourceReady(android.graphics.drawable.Drawable resource,
                                                   Object model,
                                                   Target<android.graphics.drawable.Drawable> target,
                                                   DataSource dataSource, boolean isFirstResource) {
                        shimmer.setVisibility(View.GONE);
                        if (onLoaded != null) onLoaded.run();
                        return false;
                    }
                })
                .into(iv);
    }

    private void animatePop(View v) {
        v.setScaleX(0.85f); v.setScaleY(0.85f); v.setAlpha(0f);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(
                ObjectAnimator.ofFloat(v, "scaleX", 0.85f, 1f),
                ObjectAnimator.ofFloat(v, "scaleY", 0.85f, 1f),
                ObjectAnimator.ofFloat(v, "alpha",  0f,    1f));
        set.setDuration(250);
        set.start();
    }
}