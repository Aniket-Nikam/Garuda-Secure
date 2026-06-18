package com.nexux.garuda_secure;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/**
 * GamesFragment
 * ─────────────
 * Hub screen that lists all games.
 *
 * Layout:  res/layout/fragment_games.xml
 *
 * Firebase read path:  users/{uid}/gameData  (read-only here)
 *
 * Navigation:
 *   • "Spot the Deepfake"  → DeepfakeGameFragment
 *   • "Real or Fake?"      → RealOrFakeGameFragment
 *
 *   ⚠️ Replace R.id.fragment_container with your actual container ID.
 */
public class GamesFragment extends Fragment {

    // ── Firebase ──────────────────────────────────────────────────────────────
    private DatabaseReference gameDataRef;
    private ValueEventListener gameDataListener;

    // ── Views ─────────────────────────────────────────────────────────────────
    private TextView    tvRankEmoji, tvRankName, tvNextTier, tvTotalScore;
    private TextView    tvGamesPlayed, tvCorrectIds, tvWrongSelections;
    private ProgressBar progressNextTier;

    // ─────────────────────────────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {

        View root = inflater.inflate(R.layout.fragment_games, container, false);
        bindViews(root);
        setupNavigation(root);
        attachFirebaseListener();
        return root;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (gameDataRef != null && gameDataListener != null) {
            gameDataRef.removeEventListener(gameDataListener);
        }
    }

    // ── View binding ──────────────────────────────────────────────────────────

    private void bindViews(View root) {
        tvRankEmoji       = root.findViewById(R.id.tvRankEmoji);
        tvRankName        = root.findViewById(R.id.tvRankName);
        tvNextTier        = root.findViewById(R.id.tvNextTier);
        tvTotalScore      = root.findViewById(R.id.tvTotalScore);
        tvGamesPlayed     = root.findViewById(R.id.tvGamesPlayed);
        tvCorrectIds      = root.findViewById(R.id.tvCorrectIds);
        tvWrongSelections = root.findViewById(R.id.tvWrongSelections);
        progressNextTier  = root.findViewById(R.id.progressNextTier);
    }

    // ── Navigation ────────────────────────────────────────────────────────────

    private void setupNavigation(View root) {
        // "Spot the Deepfake" — existing game
        root.findViewById(R.id.rowDeepfake).setOnClickListener(v ->
                navigateTo(new DeepfakeGameFragment(), "deepfake_game")
        );

        // "Real or Fake?" — new game
        root.findViewById(R.id.rowRealOrFake).setOnClickListener(v ->
                navigateTo(new RealOrFakeGameFragment(), "real_or_fake_game")
        );
    }

    /** Slides to a new Fragment and adds it to the back stack. */
    private void navigateTo(Fragment fragment, String tag) {
        getParentFragmentManager()
                .beginTransaction()
                .setCustomAnimations(
                        android.R.anim.slide_in_left,
                        android.R.anim.slide_out_right,
                        android.R.anim.slide_in_left,
                        android.R.anim.slide_out_right)
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(tag)
                .commit();
    }

    // ── Firebase ──────────────────────────────────────────────────────────────

    private void attachFirebaseListener() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        gameDataRef = FirebaseDatabase
                .getInstance("https://grauda-3510d-default-rtdb.firebaseio.com/")
                .getReference("users")
                .child(user.getUid())
                .child("gameData");

        gameDataListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                GameScore score = snapshot.exists()
                        ? snapshot.getValue(GameScore.class)
                        : new GameScore();
                if (score == null) score = new GameScore();
                updateRankUI(score);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                updateRankUI(new GameScore());
            }
        };

        gameDataRef.addValueEventListener(gameDataListener);
    }

    // ── UI refresh ────────────────────────────────────────────────────────────

    @SuppressLint("SetTextI18n")
    private void updateRankUI(GameScore score) {
        if (!isAdded()) return;

        String badge = score.badge != null ? score.badge : GameScore.BADGE_BRONZE;

        tvRankEmoji.setText(GameScore.emoji(badge));
        tvRankName.setText(GameScore.displayName(badge));
        tvTotalScore.setText(String.valueOf(score.totalScore));

        int toNext = GameScore.pointsToNextTier(score.totalScore);
        if (toNext == -1) {
            tvNextTier.setText("Maximum rank reached 👑");
            progressNextTier.setProgress(100);
        } else {
            String nextName = GameScore.displayName(
                    GameScore.badgeForScore(score.totalScore + toNext));
            tvNextTier.setText(toNext + " pts to " + nextName);
            progressNextTier.setProgress(calcTierProgress(score.totalScore));
        }

        tvGamesPlayed.setText(String.valueOf(score.gamesPlayed));
        tvCorrectIds.setText(String.valueOf(score.correctIdentifications));
        tvWrongSelections.setText(String.valueOf(score.wrongSelections));
    }

    private int calcTierProgress(int totalScore) {
        int low, high;
        if      (totalScore < GameScore.THRESHOLD_SILVER)    { low = 0;                          high = GameScore.THRESHOLD_SILVER; }
        else if (totalScore < GameScore.THRESHOLD_GOLD)      { low = GameScore.THRESHOLD_SILVER;  high = GameScore.THRESHOLD_GOLD; }
        else if (totalScore < GameScore.THRESHOLD_PLATINUM)  { low = GameScore.THRESHOLD_GOLD;    high = GameScore.THRESHOLD_PLATINUM; }
        else if (totalScore < GameScore.THRESHOLD_DIAMOND)   { low = GameScore.THRESHOLD_PLATINUM;high = GameScore.THRESHOLD_DIAMOND; }
        else if (totalScore < GameScore.THRESHOLD_ACE)       { low = GameScore.THRESHOLD_DIAMOND; high = GameScore.THRESHOLD_ACE; }
        else if (totalScore < GameScore.THRESHOLD_CONQUEROR) { low = GameScore.THRESHOLD_ACE;     high = GameScore.THRESHOLD_CONQUEROR; }
        else return 100;

        return (int) (((totalScore - low) / (float)(high - low)) * 100);
    }
}