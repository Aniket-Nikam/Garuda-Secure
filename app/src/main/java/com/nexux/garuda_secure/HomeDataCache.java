package com.nexux.garuda_secure;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * HomeDataCache
 * ─────────────────────────────────────────────────────────────────────────────
 * Process-lifetime in-memory cache for HomeFragment.
 *
 * Problem solved
 * ──────────────
 * Every time the user navigates away and back to Home, the Fragment is
 * resumed and all three Firebase listeners fire again — skeleton loaders
 * flash, posts disappear for a moment, then reappear. This cache fixes that.
 *
 * How it works
 * ─────────────
 * 1. On first load HomeFragment fetches from Firebase as normal.
 * 2. On successful fetch it calls the corresponding cache.set*() method.
 * 3. On every subsequent onResume() it calls cache.has*() — if true it
 *    skips the Firebase call entirely and calls the adapter directly.
 * 4. Cache is invalidated automatically after CACHE_TTL_MS (default 5 min),
 *    or manually via invalidate() / invalidateAll().
 *
 * Usage in HomeFragment
 * ─────────────────────
 *   // In onViewCreated or loadData():
 *   HomeDataCache cache = HomeDataCache.getInstance();
 *
 *   if (cache.hasPosts()) {
 *       showPosts(cache.getPosts());                 // instant — no Firebase
 *   } else {
 *       fetchPostsFromFirebase(posts -> {
 *           cache.setPosts(posts);                   // store after fetch
 *           showPosts(posts);
 *       });
 *   }
 *
 * Thread safety
 * ─────────────
 * All reads/writes are synchronised. Safe to call from any thread.
 * Adapter updates must still happen on the main thread (as normal).
 *
 * Scope
 * ─────
 * Cache lives as long as the process lives. It is automatically cleared
 * when the app is killed (no disk persistence by design — we always want
 * fresh data on a cold start).
 */
public class HomeDataCache {

    // ── Singleton ─────────────────────────────────────────────────────────────
    private static volatile HomeDataCache instance;

    private HomeDataCache() {}

    public static HomeDataCache getInstance() {
        if (instance == null) {
            synchronized (HomeDataCache.class) {
                if (instance == null) instance = new HomeDataCache();
            }
        }
        return instance;
    }

    // ── TTL (time-to-live) — refresh after this many milliseconds ─────────────
    /** 5 minutes. Change to 0 to disable TTL (cache never auto-expires). */
    private static final long CACHE_TTL_MS = TimeUnit.MINUTES.toMillis(5);

    // ─────────────────────────────────────────────────────────────────────────
    //  Section 1 — Important Posts  (recyclerImportantPosts)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Replace PostModel with whatever class you use for a single post.
     * If your adapter takes DataSnapshot directly, use DataSnapshot here instead.
     */
    private List<Object>  cachedPosts          = null;
    private long          postsTimestamp        = 0;

    public synchronized boolean hasPosts() {
        return cachedPosts != null && !isStaleSince(postsTimestamp);
    }

    @NonNull
    public synchronized List<Object> getPosts() {
        return cachedPosts != null ? new ArrayList<>(cachedPosts) : new ArrayList<>();
    }

    public synchronized void setPosts(@NonNull List<?> posts) {
        cachedPosts     = new ArrayList<>(posts);
        postsTimestamp  = now();
    }

    public synchronized void invalidatePosts() {
        cachedPosts    = null;
        postsTimestamp = 0;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Section 2 — Trending Posts  (recyclerTrendingPosts)
    // ─────────────────────────────────────────────────────────────────────────

    private List<Object>  cachedTrending        = null;
    private long          trendingTimestamp      = 0;
    private boolean       trendingEmpty          = false; // true if Firebase returned 0 results

    public synchronized boolean hasTrending() {
        return cachedTrending != null && !isStaleSince(trendingTimestamp);
    }

    @NonNull
    public synchronized List<Object> getTrending() {
        return cachedTrending != null ? new ArrayList<>(cachedTrending) : new ArrayList<>();
    }

    public synchronized boolean isTrendingEmpty() {
        return trendingEmpty;
    }

    public synchronized void setTrending(@NonNull List<?> trending) {
        cachedTrending    = new ArrayList<>(trending);
        trendingTimestamp = now();
        trendingEmpty     = trending.isEmpty();
    }

    public synchronized void invalidateTrending() {
        cachedTrending    = null;
        trendingTimestamp = 0;
        trendingEmpty     = false;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Section 3 — Categories  (recyclerCategories)
    // ─────────────────────────────────────────────────────────────────────────

    private List<Object>  cachedCategories      = null;
    private long          categoriesTimestamp    = 0;

    public synchronized boolean hasCategories() {
        return cachedCategories != null && !isStaleSince(categoriesTimestamp);
    }

    @NonNull
    public synchronized List<Object> getCategories() {
        return cachedCategories != null ? new ArrayList<>(cachedCategories) : new ArrayList<>();
    }

    public synchronized void setCategories(@NonNull List<?> categories) {
        cachedCategories     = new ArrayList<>(categories);
        categoriesTimestamp  = now();
    }

    public synchronized void invalidateCategories() {
        cachedCategories    = null;
        categoriesTimestamp = 0;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Section 4 — Security Tip  (tvTipIcon + tvTipText)
    // ─────────────────────────────────────────────────────────────────────────

    private String cachedTipIcon  = null;
    private String cachedTipText  = null;
    private long   tipTimestamp   = 0;

    public synchronized boolean hasTip() {
        return cachedTipText != null && !isStaleSince(tipTimestamp);
    }

    @Nullable
    public synchronized String getTipIcon() { return cachedTipIcon; }

    @Nullable
    public synchronized String getTipText() { return cachedTipText; }

    public synchronized void setTip(@NonNull String icon, @NonNull String text) {
        cachedTipIcon  = icon;
        cachedTipText  = text;
        tipTimestamp   = now();
    }

    public synchronized void invalidateTip() {
        cachedTipIcon = null;
        cachedTipText = null;
        tipTimestamp  = 0;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Global controls
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Invalidates ALL cached data.
     * Call this after a pull-to-refresh or when the user creates / deletes a post.
     */
    public synchronized void invalidateAll() {
        invalidatePosts();
        invalidateTrending();
        invalidateCategories();
        invalidateTip();
    }

    /**
     * Returns true if data should be considered stale and re-fetched.
     * If CACHE_TTL_MS == 0 data never expires.
     */
    private boolean isStaleSince(long timestamp) {
        if (CACHE_TTL_MS == 0) return false;
        return (now() - timestamp) > CACHE_TTL_MS;
    }

    private long now() {
        return System.currentTimeMillis();
    }
}