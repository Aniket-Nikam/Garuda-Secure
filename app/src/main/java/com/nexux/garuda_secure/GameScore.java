package com.nexux.garuda_secure;

import java.util.HashMap;
import java.util.Map;

/**
 * Firebase model stored at:  users/{uid}/gameData
 *
 * Schema written to Firebase Realtime Database:
 * ─────────────────────────────────────────────
 * users/
 *   {uid}/
 *     gameData/
 *       totalScore             : int
 *       gamesPlayed            : int
 *       correctIdentifications : int
 *       wrongSelections        : int
 *       badge                  : String   e.g. "gold"
 *       lastPlayed             : long     epoch ms
 */
public class GameScore {

    // ── Badge tier thresholds ─────────────────────────────────────────────────
    public static final int THRESHOLD_SILVER    =   150;
    public static final int THRESHOLD_GOLD      =   400;
    public static final int THRESHOLD_PLATINUM  =   800;
    public static final int THRESHOLD_DIAMOND   =  1500;
    public static final int THRESHOLD_ACE       =  3000;
    public static final int THRESHOLD_CONQUEROR =  6000;

    // Badge key constants
    public static final String BADGE_BRONZE    = "bronze";
    public static final String BADGE_SILVER    = "silver";
    public static final String BADGE_GOLD      = "gold";
    public static final String BADGE_PLATINUM  = "platinum";
    public static final String BADGE_DIAMOND   = "diamond";
    public static final String BADGE_ACE       = "ace";
    public static final String BADGE_CONQUEROR = "conqueror";

    // ── Firebase fields (public for deserialisation) ──────────────────────────
    public int    totalScore             = 0;
    public int    gamesPlayed            = 0;
    public int    correctIdentifications = 0;
    public int    wrongSelections        = 0;
    public String badge                  = BADGE_BRONZE;
    public long   lastPlayed             = 0;

    /** Required no-arg constructor for Firebase. */
    public GameScore() {}

    // ── Static helpers ────────────────────────────────────────────────────────

    public static String badgeForScore(int score) {
        if (score >= THRESHOLD_CONQUEROR) return BADGE_CONQUEROR;
        if (score >= THRESHOLD_ACE)       return BADGE_ACE;
        if (score >= THRESHOLD_DIAMOND)   return BADGE_DIAMOND;
        if (score >= THRESHOLD_PLATINUM)  return BADGE_PLATINUM;
        if (score >= THRESHOLD_GOLD)      return BADGE_GOLD;
        if (score >= THRESHOLD_SILVER)    return BADGE_SILVER;
        return BADGE_BRONZE;
    }

    /** Returns points needed to reach the next tier, or -1 at max rank. */
    public static int pointsToNextTier(int score) {
        if (score < THRESHOLD_SILVER)    return THRESHOLD_SILVER    - score;
        if (score < THRESHOLD_GOLD)      return THRESHOLD_GOLD      - score;
        if (score < THRESHOLD_PLATINUM)  return THRESHOLD_PLATINUM  - score;
        if (score < THRESHOLD_DIAMOND)   return THRESHOLD_DIAMOND   - score;
        if (score < THRESHOLD_ACE)       return THRESHOLD_ACE       - score;
        if (score < THRESHOLD_CONQUEROR) return THRESHOLD_CONQUEROR - score;
        return -1;
    }

    public static String displayName(String key) {
        if (key == null) return "Bronze";
        switch (key) {
            case BADGE_SILVER:    return "Silver";
            case BADGE_GOLD:      return "Gold";
            case BADGE_PLATINUM:  return "Platinum";
            case BADGE_DIAMOND:   return "Diamond";
            case BADGE_ACE:       return "Ace";
            case BADGE_CONQUEROR: return "Conqueror";
            default:              return "Bronze";
        }
    }

    public static String emoji(String key) {
        if (key == null) return "🥉";
        switch (key) {
            case BADGE_SILVER:    return "🥈";
            case BADGE_GOLD:      return "🥇";
            case BADGE_PLATINUM:  return "💿";
            case BADGE_DIAMOND:   return "💎";
            case BADGE_ACE:       return "🏆";
            case BADGE_CONQUEROR: return "👑";
            default:              return "🥉";
        }
    }

    /** ARGB colour for badge tier — used to tint the rank card accent. */
    public static int color(String key) {
        if (key == null) return 0xFFCD7F32;
        switch (key) {
            case BADGE_SILVER:    return 0xFF9E9E9E;
            case BADGE_GOLD:      return 0xFFFFC107;
            case BADGE_PLATINUM:  return 0xFF90CAF9;
            case BADGE_DIAMOND:   return 0xFF29B6F6;
            case BADGE_ACE:       return 0xFFFF7043;
            case BADGE_CONQUEROR: return 0xFFAB47BC;
            default:              return 0xFFCD7F32; // bronze
        }
    }

    /**
     * Builds a surgical Firebase update map so only gameData is patched
     * and no other user fields are touched.
     */
    public Map<String, Object> toUpdateMap() {
        Map<String, Object> m = new HashMap<>();
        m.put("gameData/totalScore",             totalScore);
        m.put("gameData/gamesPlayed",            gamesPlayed);
        m.put("gameData/correctIdentifications", correctIdentifications);
        m.put("gameData/wrongSelections",        wrongSelections);
        m.put("gameData/badge",                  badge);
        m.put("gameData/lastPlayed",             lastPlayed);
        return m;
    }
}