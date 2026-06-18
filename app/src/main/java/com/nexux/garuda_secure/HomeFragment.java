package com.nexux.garuda_secure;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HomeFragment extends Fragment {

    private static final String TAG = "HomeFragment";
    private static final int SKELETON_DELAY = 1000;

    // ── Static in-memory cache ────────────────────────────────────────────────
    // These survive configuration changes AND the show/hide tab switches.
    // They are populated once per app session (cleared on process death).
    // If MainActivity uses the show/hide pattern this cache is only ever used
    // as a safety net (e.g. after process restore). With show/hide the fragment
    // is never destroyed between tab switches, so data is always in instance
    // lists already.
    private static final List<Post>          sCachedAllPosts     = new ArrayList<>();
    private static final Map<String, String> sCachedUserRoles    = new HashMap<>();
    private static final Map<String, String> sCachedBadgeUrls    = new HashMap<>();
    private static boolean                    sCacheReady         = false;   // true once first load completes

    // ─────────────────────────────────────────────────────────────────────────

    // Views
    private RecyclerView recyclerImportantPosts;
    private RecyclerView recyclerTrendingPosts;
    private RecyclerView recyclerCategories;
    private LinearLayout skeletonLoading;
    private LinearLayout emptyStateHome;
    private TextView btnViewAllPosts;
    private TextView btnViewTrending;
    private TextView sectionTitle;
    private TextView emptyStateMessage;
    private ImageView btnNotifications;
    private TextView tvTipIcon;
    private TextView tvTipText;

    // Adapters
    private PostCompactAdapter  postAdapter;
    private TrendingPostAdapter trendingAdapter;
    private CategoryAdapter     categoryAdapter;

    // Data lists — these are the live working lists for the adapters.
    // On first load they are populated from Firebase; on subsequent visits
    // (show/hide) they already contain data because the fragment was never
    // destroyed.
    private final List<Post>          importantPostList = new ArrayList<>();
    private final List<Post>          trendingPostList  = new ArrayList<>();
    private final List<Post>          allPostsList      = new ArrayList<>();
    private final List<Category>      categoryList      = new ArrayList<>();
    private final Map<String, String> userRoles         = new HashMap<>();
    private final Map<String, String> badgeImageUrls    = new HashMap<>();

    // Firebase
    private DatabaseReference postsRef;
    private DatabaseReference usersRef;
    private DatabaseReference badgesRef;

    // The persistent listener — kept so we can remove it in onDestroyView
    // and avoid leaking it when the fragment view is torn down.
    private ValueEventListener postsListener;

    // State
    private boolean isDataLoaded    = false;
    private long    loadStartTime;
    private String  currentCategory = "all";

    // ─────────────────────────────────────────────────────────────────────────

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        initializeViews(view);
        initializeFirebase();
        setupCategories();
        setupRecyclerViews();
        setupClickListeners();
        loadStats();

        // ── Fast path: serve cached data immediately, then attach listener ──
        if (sCacheReady) {
            // Populate instance lists from static cache instantly — no flicker.
            syncFromCache();
            filterPosts();
            loadTrendingPosts();
            // Show content right away, skeleton is never shown for cached data.
            isDataLoaded = true;
            updateUI();
            Log.d(TAG, "Served " + allPostsList.size() + " posts from static cache instantly");
        }

        // Always attach the Firebase listener. For the first load this fetches
        // data; for subsequent loads it acts as a background refresh so content
        // stays up-to-date without blocking the UI.
        attachPostsListener();

        return view;
    }

    // ── Cache helpers ─────────────────────────────────────────────────────────

    /** Copy static cache → instance lists. */
    private void syncFromCache() {
        allPostsList.clear();
        allPostsList.addAll(sCachedAllPosts);

        userRoles.clear();
        userRoles.putAll(sCachedUserRoles);

        badgeImageUrls.clear();
        badgeImageUrls.putAll(sCachedBadgeUrls);
    }

    /** Copy instance lists → static cache. */
    private void syncToCache() {
        sCachedAllPosts.clear();
        sCachedAllPosts.addAll(allPostsList);

        sCachedUserRoles.clear();
        sCachedUserRoles.putAll(userRoles);

        sCachedBadgeUrls.clear();
        sCachedBadgeUrls.putAll(badgeImageUrls);

        sCacheReady = true;
    }

    /**
     * Call this from a logout flow to ensure stale data from the previous
     * user is not shown to the next one.
     */
    public static void clearStaticCache() {
        sCachedAllPosts.clear();
        sCachedUserRoles.clear();
        sCachedBadgeUrls.clear();
        sCacheReady = false;
    }

    // ── Initialisation ────────────────────────────────────────────────────────

    private void initializeViews(View view) {
        recyclerImportantPosts = view.findViewById(R.id.recyclerImportantPosts);
        recyclerTrendingPosts  = view.findViewById(R.id.recyclerTrendingPosts);
        recyclerCategories     = view.findViewById(R.id.recyclerCategories);
        skeletonLoading        = view.findViewById(R.id.skeletonLoading);
        emptyStateHome         = view.findViewById(R.id.emptyStateHome);
        btnViewAllPosts        = view.findViewById(R.id.btnViewAllPosts);
        btnViewTrending        = view.findViewById(R.id.btnViewTrending);
        sectionTitle           = view.findViewById(R.id.sectionTitle);
        emptyStateMessage      = view.findViewById(R.id.emptyStateMessage);
        btnNotifications       = view.findViewById(R.id.btnNotifications);
        tvTipIcon              = view.findViewById(R.id.tvTipIcon);
        tvTipText              = view.findViewById(R.id.tvTipText);
    }

    private void initializeFirebase() {
        postsRef  = FirebaseDatabase.getInstance().getReference("community_posts");
        usersRef  = FirebaseDatabase.getInstance().getReference("users");
        badgesRef = FirebaseDatabase.getInstance().getReference("badges");
    }

    private void setupCategories() {
        categoryList.clear();
        categoryList.add(new Category("all",           "All Posts",     "✨"));
        categoryList.add(new Category("notice",        "Notice",        "📢"));
        categoryList.add(new Category("advisory",      "Advisory",      "📋"));
        categoryList.add(new Category("awareness",     "Awareness",     "🚨"));
        categoryList.add(new Category("scam",          "Scam Alert",    "⚠️"));
        categoryList.add(new Category("security_risk", "Security",      "🛡️"));
        categoryList.add(new Category("new_fraud",     "New Fraud",     "🔥"));
        categoryList.add(new Category("question",      "Question",      "❓"));
    }

    private void setupRecyclerViews() {
        // Categories (horizontal)
        LinearLayoutManager catLM = new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false);
        recyclerCategories.setLayoutManager(catLM);
        categoryAdapter = new CategoryAdapter(categoryList, requireContext(),
                (categoryKey, position) -> {
                    currentCategory = categoryKey;
                    filterPosts();
                    updateSectionTitle();
                });
        recyclerCategories.setAdapter(categoryAdapter);

        // Trending (horizontal)
        LinearLayoutManager trendLM = new LinearLayoutManager(
                requireContext(), LinearLayoutManager.HORIZONTAL, false);
        recyclerTrendingPosts.setLayoutManager(trendLM);
        trendingAdapter = new TrendingPostAdapter(trendingPostList, requireContext(), userRoles);
        trendingAdapter.setOnPostClickListener(this::openPostDetail);
        recyclerTrendingPosts.setAdapter(trendingAdapter);

        // Important posts (vertical compact)
        recyclerImportantPosts.setLayoutManager(new LinearLayoutManager(requireContext()));
        postAdapter = new PostCompactAdapter(importantPostList, requireContext(), userRoles, badgeImageUrls);
        postAdapter.setOnPostClickListener(this::openPostDetail);
        recyclerImportantPosts.setAdapter(postAdapter);
    }

    private void setupClickListeners() {
        btnViewAllPosts.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) navigateToCommunity();
        });
        btnViewTrending.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) navigateToCommunity();
        });
        btnNotifications.setOnClickListener(v ->
                Toast.makeText(requireContext(), "Notifications coming soon!", Toast.LENGTH_SHORT).show());
    }

    // ── Firebase listener ─────────────────────────────────────────────────────

    /**
     * Attaches a persistent Firebase listener.
     *
     * • First call (cold start): shows skeleton → loads data → hides skeleton.
     * • Subsequent calls after cached data is shown: updates silently in
     *   background without showing the skeleton again.
     */
    private void attachPostsListener() {
        // Show skeleton only if we have nothing to show yet
        if (!sCacheReady) {
            loadStartTime = System.currentTimeMillis();
            isDataLoaded  = false;
            showSkeleton();
        }

        postsListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                List<Post> tempList = new ArrayList<>();

                for (DataSnapshot postSnapshot : snapshot.getChildren()) {
                    try {
                        Post post = postSnapshot.getValue(Post.class);
                        if (post != null) {
                            post.setPostId(postSnapshot.getKey());
                            tempList.add(post);
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error parsing post", e);
                    }
                }

                Collections.sort(tempList, (p1, p2) ->
                        Long.compare(p2.getTimestamp(), p1.getTimestamp()));

                allPostsList.clear();
                allPostsList.addAll(tempList);

                loadUserRoles(() -> {
                    isDataLoaded = true;
                    loadBadgeImageUrls(() -> {
                        // Write back to the static cache so next visit is instant
                        syncToCache();
                        filterPosts();
                        loadTrendingPosts();
                        hideSkeleton(); // no-op if skeleton is already hidden
                    });
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "Failed to load posts: " + error.getMessage());
                isDataLoaded = true;
                hideSkeleton();
            }
        };

        postsRef.orderByChild("timestamp")
                .limitToLast(100)
                .addValueEventListener(postsListener);
    }

    // ── Data processing ───────────────────────────────────────────────────────

    private void filterPosts() {
        importantPostList.clear();

        List<Post> govPosts = new ArrayList<>();
        for (Post post : allPostsList) {
            String role = userRoles.get(post.getUserId());
            if ("government".equals(role) || "cybersec".equals(role) || "admin".equals(role)) {
                if (currentCategory.equals("all") || currentCategory.equals(post.getCategory())) {
                    govPosts.add(post);
                }
            }
        }

        Collections.sort(govPosts, (p1, p2) ->
                Long.compare(p2.getTimestamp(), p1.getTimestamp()));

        for (int i = 0; i < Math.min(5, govPosts.size()); i++) {
            importantPostList.add(govPosts.get(i));
        }

        postAdapter.notifyDataSetChanged();
        updateUI();

        Log.d(TAG, "Filtered gov posts for category: " + currentCategory
                + ", count: " + importantPostList.size());
    }

    private void loadTrendingPosts() {
        trendingPostList.clear();

        long sevenDaysAgo = System.currentTimeMillis() - (7L * 24 * 60 * 60 * 1000L);
        List<Post> recentPosts = new ArrayList<>();
        for (Post post : allPostsList) {
            if (post.getTimestamp() >= sevenDaysAgo) recentPosts.add(post);
        }

        Collections.sort(recentPosts, (p1, p2) ->
                Long.compare(p2.getLikeCount(), p1.getLikeCount()));

        for (int i = 0; i < Math.min(5, recentPosts.size()); i++) {
            trendingPostList.add(recentPosts.get(i));
        }

        trendingAdapter.notifyDataSetChanged();

        View trendingEmptyState = getView() != null
                ? getView().findViewById(R.id.trendingEmptyState) : null;
        if (trendingEmptyState != null) {
            trendingEmptyState.setVisibility(
                    trendingPostList.isEmpty() ? View.VISIBLE : View.GONE);
            recyclerTrendingPosts.setVisibility(
                    trendingPostList.isEmpty() ? View.GONE : View.VISIBLE);
        }

        Log.d(TAG, "Loaded trending posts: " + trendingPostList.size());
    }

    private void loadUserRoles(Runnable onComplete) {
        if (allPostsList.isEmpty()) { onComplete.run(); return; }

        final int[] loadedCount  = {0};
        final int   totalPosts   = allPostsList.size();

        for (Post post : allPostsList) {
            String userId = post.getUserId();

            if (userRoles.containsKey(userId)) {
                loadedCount[0]++;
                if (loadedCount[0] == totalPosts) onComplete.run();
                continue;
            }

            usersRef.child(userId).child("role")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String role = snapshot.getValue(String.class);
                            userRoles.put(userId, role != null ? role : "user");
                            loadedCount[0]++;
                            if (loadedCount[0] == totalPosts) onComplete.run();
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            userRoles.put(userId, "user");
                            loadedCount[0]++;
                            if (loadedCount[0] == totalPosts) onComplete.run();
                        }
                    });
        }
    }

    private void loadBadgeImageUrls(Runnable onComplete) {
        String[] roles          = {"government", "admin", "cybersec"};
        final int[] loadedCount = {0};

        for (String role : roles) {
            badgesRef.child(role).child("imageUrl")
                    .addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot snapshot) {
                            String imageUrl = snapshot.getValue(String.class);
                            if (imageUrl != null) {
                                for (Map.Entry<String, String> entry : userRoles.entrySet()) {
                                    if (role.equals(entry.getValue())) {
                                        badgeImageUrls.put(entry.getKey(), imageUrl);
                                    }
                                }
                            }
                            loadedCount[0]++;
                            if (loadedCount[0] == roles.length) onComplete.run();
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            Log.e(TAG, "Failed to load badge for role: " + role);
                            loadedCount[0]++;
                            if (loadedCount[0] == roles.length) onComplete.run();
                        }
                    });
        }
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private void showSkeleton() {
        skeletonLoading.setVisibility(View.VISIBLE);
        recyclerImportantPosts.setVisibility(View.GONE);
        emptyStateHome.setVisibility(View.GONE);
    }

    private void hideSkeleton() {
        // If the skeleton is already hidden (cached data was shown), do nothing.
        if (skeletonLoading.getVisibility() != View.VISIBLE) return;

        long elapsedTime    = System.currentTimeMillis() - loadStartTime;
        long remainingTime  = Math.max(0, SKELETON_DELAY - elapsedTime);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isDataLoaded && getView() != null) {
                skeletonLoading.setVisibility(View.GONE);
                updateUI();
            }
        }, remainingTime);
    }

    private void updateUI() {
        if (importantPostList.isEmpty()) {
            recyclerImportantPosts.setVisibility(View.GONE);
            emptyStateHome.setVisibility(View.VISIBLE);
            emptyStateMessage.setText(currentCategory.equals("all")
                    ? "Check back later for important security updates and community alerts."
                    : "No posts found in this category. Try selecting a different category.");
        } else {
            recyclerImportantPosts.setVisibility(View.VISIBLE);
            emptyStateHome.setVisibility(View.GONE);
        }
        Log.d(TAG, "Displaying " + importantPostList.size() + " posts");
    }

    private void updateSectionTitle() {
        if (currentCategory.equals("all")) {
            sectionTitle.setText("Important Articles");
        } else {
            sectionTitle.setText(getCategoryName(currentCategory));
        }
    }

    private String getCategoryName(String key) {
        for (Category category : categoryList) {
            if (category.getKey().equals(key)) return category.getName();
        }
        return "Posts";
    }

    private void openPostDetail(Post post) {
        Intent intent = new Intent(requireContext(), PostDetailActivity.class);
        intent.putExtra("POST_ID", post.getPostId());
        startActivity(intent);
    }

    // ── Security Tips ─────────────────────────────────────────────────────────

    private void loadStats() {
        int index = (int) (Math.random() * SECURITY_TIPS.length);
        tvTipIcon.setText(SECURITY_TIPS[index][0]);
        tvTipText.setText(SECURITY_TIPS[index][1]);
    }

    private static final String[][] SECURITY_TIPS = {
            {"🔒", "Never share your OTP or PIN with anyone, including people claiming to be bank or government officials."},
            {"📱", "Install apps only from the official Play Store or App Store. Avoid APK files from unknown sources."},
            {"🔗", "Do not click on links in SMS or WhatsApp from unknown numbers. Always verify the sender first."},
            {"💳", "Check your bank statements regularly. Report any unauthorized transaction within 24 hours."},
            {"🛡️", "Enable two-factor authentication (2FA) on all your important accounts including email and banking."},
            {"📞", "No government agency or bank will ever ask for your password or full card number over a call."},
            {"🌐", "Always check for HTTPS and a padlock icon before entering any personal or financial information online."},
            {"🔑", "Use a different password for each account. A password manager can help you manage them securely."},
            {"📧", "Be suspicious of emails offering prizes, jobs, or urgent account warnings. These are often scams."},
            {"👁️", "Cover your screen when entering a PIN at ATMs or POS machines to avoid shoulder surfing."},
            {"📲", "Regularly update your phone's operating system and apps. Updates often contain critical security patches."},
            {"🚫", "Avoid using public Wi-Fi for banking or shopping. If you must, use a trusted VPN."},
            {"🧹", "Clear your browser history and cookies regularly, especially on shared or public computers."},
            {"🖥️", "Lock your screen whenever you step away from your computer, even for a short time."},
            {"🗂️", "Do not store passwords in plain text files or notes apps. Use a dedicated password manager."},
            {"📷", "Be cautious about what personal information you share on social media — scammers use it for targeted attacks."},
            {"🎣", "Phishing emails often mimic trusted brands. Look closely at the sender's email address for misspellings."},
            {"💰", "If someone promises quick money or returns that sound too good to be true, it is almost certainly a scam."},
            {"🏧", "Inspect ATMs for unusual attachments or card skimmers before inserting your card."},
            {"🔔", "Enable transaction alerts on your bank account so you are notified immediately of any activity."},
            {"👤", "Never give remote access to your device to anyone who contacts you unsolicited."},
            {"🧩", "Use strong passwords with a mix of uppercase, lowercase, numbers, and symbols. Aim for 12+ characters."},
            {"📬", "Shred physical documents containing personal or financial information before discarding them."},
            {"🌍", "Be cautious of job offers or romantic interests from people you have only met online."},
            {"⚠️", "Government agencies like IT Department or police never demand payment via gift cards or cryptocurrency."},
            {"🔐", "Biometric authentication (fingerprint or face unlock) is safer than a simple 4-digit PIN."},
            {"🛒", "Shop only on verified websites. Look for reviews and check the return policy before paying."},
            {"📡", "Turn off Bluetooth and Wi-Fi when not in use to prevent unauthorized connections."},
            {"🧾", "Always take your card receipt and transaction slip after a payment. Never leave them behind."},
            {"👨‍💻", "If you receive a call from 'tech support' saying your computer has a virus, hang up. It is a scam."},
            {"🏦", "Register your mobile number with your bank so you receive real-time SMS alerts for transactions."},
            {"🔄", "Change your passwords every 3–6 months, especially for email and banking accounts."},
            {"📌", "Never save your card details on websites or apps you use infrequently."},
            {"🎭", "Scammers often impersonate family members in distress. Always verify by calling them directly."},
            {"🔍", "Before donating to a charity online, verify it is legitimate through official government portals."},
            {"💬", "Do not respond to unsolicited messages asking you to confirm your account or personal details."},
            {"🏠", "Secure your home Wi-Fi with a strong password and WPA3 encryption. Change the default router password."},
            {"📰", "Verify news or viral messages before forwarding them. Misinformation is often used in scams."},
            {"🧠", "Scammers create urgency to make you act fast. Slow down, verify, and never rush a financial decision."},
            {"💼", "Legitimate employers never ask for money upfront for training, equipment, or background checks."},
            {"🖨️", "Dispose of old hard drives and phones securely. Factory reset is not always enough — use data wipe tools."},
            {"🔓", "Avoid reusing the same password across multiple sites. One breach can compromise all your accounts."},
            {"📍", "Disable location sharing on apps that do not need it. Your location data can be misused."},
            {"🚨", "If you suspect fraud, immediately call your bank's official helpline to freeze your account."},
            {"🤝", "Be wary of unsolicited friend requests from strangers on social media — they may be scam profiles."},
            {"🎁", "Lottery or prize scams ask for a fee to claim winnings. Real lotteries never require upfront payment."},
            {"🧾", "Keep digital backups of your important documents — Aadhaar, PAN, passport — in a secure cloud folder."},
            {"🔭", "Regularly Google your own name to check if your personal information has been exposed online."},
            {"💡", "Educate elderly family members about common scams. They are frequent targets for fraud."},
            {"🛑", "If your SIM suddenly stops working, contact your carrier immediately. You may be a victim of SIM swap fraud."},
            {"🔐", "Enable SIM lock on your phone to prevent unauthorized SIM usage if your device is stolen."},
            {"🧾", "Regularly check if your email has been part of a data breach using trusted breach-check services."},
            {"📦", "Avoid scanning random QR codes in public places. They can redirect you to malicious websites."},
            {"🖲️", "Disable auto-connect to open Wi-Fi networks to prevent automatic connection to rogue hotspots."},
            {"📤", "Be cautious when sharing screenshots — they may expose OTPs, account numbers, or personal details."},
            {"🗳️", "Verify UPI IDs carefully before sending money. A small spelling difference can lead to fraud."},
            {"📵", "Do not allow unknown apps accessibility permissions. These can read your screen and steal data."},
            {"🧬", "Use app permissions wisely. Deny camera, microphone, or contacts access unless absolutely necessary."},
            {"💻", "Install antivirus or endpoint protection software on your computer and keep it updated."},
            {"📂", "Encrypt sensitive files and folders on your laptop to protect data in case of theft."},
            {"🧑‍🏫", "Always download software from the official website of the company, not third-party download sites."},
            {"📞", "If you receive a missed call from an international unknown number, avoid calling back immediately."},
            {"🔎", "Hover over links in emails to preview the actual URL before clicking."},
            {"📢", "Report phishing websites and scam numbers to official cybercrime portals immediately."},
            {"🧱", "Use a firewall on your home router and computer for an extra layer of protection."},
            {"🧳", "Avoid using shared computers for accessing banking, email, or important accounts."},
            {"📅", "Schedule automatic backups of your important files to prevent data loss from ransomware."},
            {"🔁", "Review connected third-party apps on your Google or Facebook account and remove unused ones."},
            {"📡", "Disable file sharing features like AirDrop or Nearby Share when not in use."},
            {"🧑‍💼", "Verify payment requests from colleagues or bosses through a direct phone call before transferring money."},
            {"🎯", "Targeted phishing (spear phishing) uses personal details. Be cautious even if the message seems personalized."},
            {"🪪", "Mask sensitive ID numbers when sharing documents online unless full details are required."},
            {"🔐", "Use hardware security keys for critical accounts if possible."},
            {"📱", "Set your phone to automatically lock after 30 seconds of inactivity."},
            {"🧨", "Be cautious of screen-sharing requests during customer support calls."},
            {"📄", "Do not upload sensitive documents to random websites for format conversion or editing."},
            {"🛜", "Change your router firmware regularly to patch security vulnerabilities."},
            {"🧑‍⚖️", "Use official government websites ending in .gov.in for services in India."},
            {"📲", "Avoid storing sensitive photos or ID documents in your gallery without encryption."},
            {"🔔", "Enable login alerts for new device sign-ins on email and social media accounts."},
            {"🧮", "Double-check beneficiary details before approving high-value bank transfers."},
            {"🎧", "Be cautious of deepfake voice scams pretending to be family members or officials."},
            {"📌", "Regularly review privacy settings on social media platforms to limit public exposure."},
            {"🧑‍🔬", "Understand that AI-generated videos and messages can be used for fraud. Always verify the source."},
            {"🔒", "Disable USB debugging on Android when not actively developing apps."},
            {"📶", "Use mobile data instead of public Wi-Fi for financial transactions whenever possible."},
            {"📋", "Immediately unlink your bank account from apps you no longer use."},
            {"🛠️", "Keep your browser extensions minimal. Remove extensions you do not actively use."},
            {"📷", "Turn off camera and microphone permissions for browser websites after use."},
            {"🚪", "Log out from accounts after using them on shared or borrowed devices."},
            {"🧾", "Do not forward OTPs even if someone claims it was sent to you by mistake. It is often a scam attempt."},
            {"🔐", "Use app lock for banking, UPI, and payment apps to add an extra layer of security."},
            {"📲", "Disable SMS preview on your lock screen to prevent OTP exposure."},
            {"💳", "Set lower daily transaction limits on UPI and debit cards to reduce fraud risk."},
            {"🧿", "Immediately block your debit or credit card if you lose it — do not wait."},
            {"📦", "Avoid using the same UPI PIN as your ATM PIN."},
            {"🛑", "Never share your Aadhaar, PAN, or passport copy without masking sensitive numbers."},
            {"📡", "Turn off NFC when not in use to prevent unauthorized contactless access."},
            {"🧑‍💻", "Avoid downloading cracked software, movies, or games — they often contain malware."},
            {"📤", "Do not store sensitive documents in your email inbox permanently. Download and delete them."},
            {"🔍", "Check website URLs carefully for small spelling changes like paytm-secure.com instead of paytm.com."},
            {"📥", "Be cautious of attachments with extensions like .exe, .scr, .bat, or unknown file types."},
            {"🔑", "Use passphrases instead of simple passwords — for example: BlueTiger@Sky2026!"},
            {"📶", "Disable auto-backup of sensitive chat apps if they contain confidential information."},
            {"📞", "If someone pressures you to keep a call secret, it is likely a scam tactic."},
            {"🧾", "Always verify QR code payments — remember: receiving money never requires scanning a QR code."},
            {"📊", "Monitor your credit score periodically to detect identity misuse."},
            {"🖥️", "Keep your laptop camera covered when not in use to prevent spyware surveillance."},
            {"🛠️", "Regularly review installed apps and uninstall those you no longer use."},
            {"📌", "Avoid posting your boarding pass online — it contains scannable personal data."},
            {"🧑‍⚖️", "Check for digital signatures in official government emails before trusting them."},
            {"📲", "Enable 'Find My Device' on Android or iPhone to remotely lock or wipe your device if lost."},
            {"🧱", "Disable macros in Microsoft Office files unless absolutely necessary."},
            {"📁", "Avoid connecting unknown USB drives to your computer — they may contain malware."},
            {"🔔", "Set up account recovery options with a secure secondary email, not just a phone number."},
            {"📢", "Report cyber fraud immediately to the national helpline 1930 to increase recovery chances."},
            {"🎭", "Beware of fake customer care numbers listed in search results — always verify from official websites."},
            {"📡", "Use WPA3 or at least WPA2 encryption for your Wi-Fi network."},
            {"🔄", "Reboot your router once a month to clear potential malicious temporary sessions."},
            {"📱", "Avoid jailbreaking or rooting your phone — it removes built-in security protections."},
            {"🧾", "Do not allow delivery agents to photograph your ID documents unless officially required."},
            {"📊", "Check app reviews carefully — fake apps often have poor grammar and low ratings."},
            {"🧑‍💼", "Verify invoice payment change requests from vendors through a separate communication channel."},
            {"🛡️", "Enable device encryption on both smartphones and laptops."},
            {"📧", "Use separate email accounts for banking, social media, and shopping."},
            {"📵", "Disable automatic file downloads in messaging apps like WhatsApp or Telegram."},
            {"🔐", "Use time-based OTP authenticator apps instead of SMS-based OTP when available."},
            {"📍", "Turn off 'Live Location' sharing after you reach your destination."},
            {"💬", "Be cautious of investment tips shared in WhatsApp or Telegram groups."},
            {"📈", "Avoid installing unknown trading or loan apps that promise instant approval."},
            {"🔍", "Search online reviews before downloading any finance-related mobile app."},
            {"🚫", "Never send money to 'unlock' a frozen account — legitimate banks do not charge this way."},
            {"🧠", "Take cybersecurity awareness seriously — human error is the biggest security vulnerability."},
            {"📷", "Blur background details in photos before posting online to avoid exposing sensitive information."},
            {"📦", "Do not reuse old passwords when resetting accounts after a breach."},
            {"🛜", "Disable WPS (Wi-Fi Protected Setup) on your router for better security."},
            {"📱", "Avoid charging your phone at public USB charging stations — use your own adapter."},
            {"🧾", "Keep screenshots of suspicious transactions as evidence when reporting fraud."},
            {"🔐", "Use private browsing mode on shared devices to prevent saving login sessions."},
            {"🔐", "Do not use personal information like your birthdate or name in your passwords."},
            {"📧", "Never reply to emails asking you to 'verify your account' unless you manually visit the official website."},
            {"📱", "Turn off auto-fill for credit card details in browsers to prevent accidental exposure."},
            {"💬", "Avoid sharing travel plans publicly on social media — burglars monitor such posts."},
            {"🛑", "If a website forces an immediate download, close it. Legitimate sites do not pressure users."},
            {"📡", "Rename your home Wi-Fi network so it does not reveal your name or flat number."},
            {"🧾", "Opt out of unnecessary data sharing when installing new apps."},
            {"🔎", "Search the company name + 'scam' before responding to unknown job offers."},
            {"🖥️", "Use a standard user account for daily work instead of an administrator account."},
            {"📲", "Enable automatic screen lock with biometric protection for payment apps."},
            {"💻", "Do not disable your system's built-in security tools to install unknown software."},
            {"📂", "Store sensitive backups offline (external hard drive) to protect against ransomware."},
            {"📦", "Avoid oversharing personal milestones like new job, salary, or investments publicly."},
            {"📧", "Check email headers if you suspect phishing — fake emails often fail authentication checks."},
            {"🧠", "If an offer triggers strong emotions like fear or excitement, pause and verify first."},
            {"🔗", "Type website addresses manually for banking instead of clicking links from messages."},
            {"📵", "Disable unnecessary background app activity to reduce data leaks."},
            {"🧾", "Immediately report lost ID documents to prevent identity misuse."},
            {"📡", "Avoid connecting smart home devices to the same network as your work laptop."},
            {"🧑‍💼", "Use official apps for banking instead of accessing services via random browser pop-ups."},
            {"🔔", "Enable fraud detection or spending insights features provided by your bank."},
            {"📲", "Keep Bluetooth visibility hidden instead of discoverable in public places."},
            {"💳", "Do not let merchants take your card out of sight during payment."},
            {"🛑", "Ignore messages claiming your parcel is stuck unless you verify from the official courier website."},
            {"📁", "Scan USB drives with antivirus before opening any files."},
            {"📧", "Avoid using the same recovery questions across multiple accounts."},
            {"🔒", "Use separate PINs for ATM, UPI, and device unlock."},
            {"📊", "Regularly audit your social media friend list and remove unknown contacts."},
            {"📦", "Disable auto-login on browsers for financial websites."},
            {"🛜", "Use a guest Wi-Fi network for visitors instead of sharing your main network password."},
            {"📵", "Do not click on shortened URLs without expanding them first."},
            {"💬", "Verify crowdfunding campaigns before donating money online."},
            {"🧾", "Avoid keeping photocopies of ID cards in easily accessible places at home."},
            {"📲", "Turn off developer options on your phone unless required."},
            {"🖥️", "Avoid installing unknown browser plugins promising quick downloads or conversions."},
            {"🔑", "Use multi-factor authentication for cloud storage accounts."},
            {"📞", "If someone asks you to share your screen during a bank call, refuse immediately."},
            {"📧", "Do not forward chain emails or suspicious attachments to others."},
            {"📡", "Change your Wi-Fi password immediately if you suspect unauthorized access."},
            {"🧑‍⚖️", "Verify legal notices by contacting the organization directly using official numbers."},
            {"💳", "Use virtual debit/credit cards for online shopping when available."},
            {"📁", "Restrict file sharing permissions in Google Drive or cloud folders."},
            {"🧠", "Remember: urgency + secrecy + money request = high scam probability."},
            {"📷", "Disable geotagging in your camera settings to prevent location leaks."},
            {"📱", "Avoid installing financial apps that ask for unnecessary permissions."},
            {"🔄", "Log out of banking sessions before closing the browser."},
            {"🧾", "Keep your SIM card registered in your own name to avoid misuse."},
            {"📦", "Avoid using the same username across all platforms to reduce traceability."},
            {"🔔", "Enable security notifications for password changes and recovery attempts."},
            {"🔐", "Do not keep the same lock pattern on your phone for years — change it periodically."},
            {"📩", "If an email says your account will be deleted today, verify directly on the official website before acting."},
            {"📱", "Disable app installation from 'Unknown Sources' in your phone settings."},
            {"💳", "Turn off international transactions on your debit/credit card if not required."},
            {"📡", "Avoid using public computers for printing sensitive documents like bank statements."},
            {"🧾", "Do not share your salary slips or financial statements over unsecured messaging apps."},
            {"🔎", "Search customer care numbers directly from official company websites, not ads."},
            {"🖥️", "Enable BitLocker (Windows) or FileVault (Mac) to encrypt your laptop storage."},
            {"📲", "Disable call forwarding unless you specifically enabled it."},
            {"📧", "Avoid clicking on email unsubscribe links from unknown senders — it confirms your email is active."},
            {"🛑", "If a QR code is pasted over another QR code in public places, do not scan it."},
            {"📂", "Do not store sensitive documents in your Downloads folder permanently."},
            {"🔑", "Use a password length of at least 14 characters for critical accounts."},
            {"📡", "Turn off automatic Bluetooth pairing requests."},
            {"🧠", "Fraudsters may pretend to help you recover money lost in scams — verify before trusting them."},
            {"📞", "Banks never ask you to transfer money to a 'safe account' — it is a scam."},
            {"📲", "Enable SIM change alerts from your bank to detect SIM swap attempts."},
            {"💻", "Avoid using pirated antivirus software — it may contain malware itself."},
            {"📊", "Regularly review bank-linked auto-debit subscriptions and cancel unused ones."},
            {"🧾", "Do not upload ID proofs to random KYC links received via SMS."},
            {"📵", "Disable auto-join for unknown Wi-Fi networks in crowded areas."},
            {"🔗", "Be cautious of links that use URL shorteners in financial or banking messages."},
            {"📧", "Do not trust emails with poor grammar claiming to be from multinational companies."},
            {"🖨️", "Clear printer memory if you printed confidential documents at work."},
            {"🔐", "Set a strong passcode on your voicemail to prevent hijacking."},
            {"📡", "Use DNS filtering services to block malicious websites."},
            {"📲", "Disable auto-backup of OTP SMS messages to cloud services."},
            {"💬", "Scammers may send small money first to gain trust before requesting larger amounts."},
            {"📂", "Keep your operating system set to automatic security updates."},
            {"🧾", "Never send a selfie holding your ID card unless absolutely required by verified institutions."},
            {"📞", "Verify courier delivery OTP requests before sharing — they may be fake delivery scams."},
            {"🔔", "Enable alerts for failed login attempts on important accounts."},
            {"📡", "Separate your work and personal browsing using different browsers or profiles."},
            {"🧑‍💼", "Verify salary account change requests in your company through official HR channels."},
            {"💳", "Disable tap-and-pay feature if you rarely use contactless payments."},
            {"📲", "Install apps with high download counts and verified developer badges."},
            {"🔎", "Check app developer name carefully before installing finance or banking apps."},
            {"🛜", "Disable remote router management unless absolutely necessary."},
            {"📁", "Use read-only mode when sharing sensitive documents for review."},
            {"🧠", "If someone discourages you from contacting authorities, it is likely fraud."},
            {"📷", "Avoid sharing photos of your home entrance — it can reveal security weaknesses."},
            {"📩", "Ignore SMS claiming electricity or SIM will be disconnected without verification."},
            {"🔐", "Use separate browser profiles for banking and general browsing."},
            {"📲", "Set up emergency contacts who can help secure your accounts if needed."},
            {"💻", "Do not reuse office passwords for personal accounts."},
            {"📊", "Audit connected devices in your Google or Apple account settings regularly."},
            {"🧾", "Do not store clear photos of debit/credit cards in your gallery."},
            {"📡", "Turn off automatic Wi-Fi hotspot sharing."},
            {"🔑", "Use passkeys where supported instead of traditional passwords."},
            {"📞", "Record scam call details and report them to cybercrime authorities immediately."},
    };

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        // Remove the Firebase listener when the view is torn down to avoid
        // callbacks arriving on a detached fragment.
        if (postsListener != null) {
            postsRef.orderByChild("timestamp")
                    .limitToLast(100)
                    .removeEventListener(postsListener);
            postsListener = null;
        }
        Log.d(TAG, "HomeFragment view destroyed (data retained in static cache)");
    }

    public void navigateToCommunity() {
        // With the show/hide pattern in MainActivity, switching tabs is handled
        // by MainActivity's BottomNavigationView listener.
        if (getActivity() instanceof MainActivity) {
            getActivity().findViewById(R.id.bottom_navigation)
                    .performClick(); // triggers nav_community selection
        }
    }
}