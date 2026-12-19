package com.crispy.launcher.media;

import android.content.Context;
import android.graphics.Bitmap;

import com.crispy.launcher.games.GameEntry;

import java.util.List;

/**
 * Seamless background artwork scraper and preloader:
 * - Immediately loads high-priority focused/visible game art
 * - Silently preloads a sliding window (+/-8 cards) around focus in Console Libraries
 * - Silently warms the entire scanned library in the background after ROM scans and on cold start
 *   using ImageArtCache's low-priority 2-thread pool so UI scrolling stays locked at 60fps.
 */
public final class ArtPreloader {

    public interface GameArtCallback {
        void onArtReady(GameEntry game, String artKey, Bitmap bitmap);
    }

    private ArtPreloader() {}

    /** High-priority load for a single visible or focused game. */
    public static void loadGameArt(Context context, GameEntry game, GameArtCallback callback) {
        if (context == null || game == null) return;
        String key = GameArtFetcher.primaryKeyFor(game);
        if (key == null) return;
        Bitmap cached = ImageArtCache.getCached(key);
        if (cached != null) {
            if (callback != null) callback.onArtReady(game, key, cached);
            return;
        }
        List<String> candidates = GameArtFetcher.candidateUrlsFor(game);
        if (candidates.isEmpty()) return;
        ImageArtCache.loadCandidates(context, key, candidates, false, (k, bmp) -> {
            if (callback != null) callback.onArtReady(game, k, bmp);
        });
    }

    /**
     * Sliding-window preloader for Console Libraries:
     * Loads centerIndex first (high priority), then +/-2 (high priority), then +/-radius (low priority).
     */
    public static void preloadWindow(
            Context context,
            List<GameEntry> games,
            int centerIndex,
            int radius,
            GameArtCallback callback
    ) {
        if (context == null || games == null || games.isEmpty()) return;
        int n = games.size();
        int clamped = Math.max(0, Math.min(centerIndex, n - 1));

        // Center card first
        loadGameArt(context, games.get(clamped), callback);

        // Expand outward symmetrically: +-1, +-2 at normal priority, +-3..radius at low priority
        for (int dist = 1; dist <= radius; dist++) {
            boolean lowPriority = dist > 2;
            int right = clamped + dist;
            if (right < n) {
                enqueueGame(context, games.get(right), lowPriority, callback);
            }
            int left = clamped - dist;
            if (left >= 0) {
                enqueueGame(context, games.get(left), lowPriority, callback);
            }
        }
    }

    /**
     * Silent background library warmer (called on ROM scan completion and Home cold start).
     * Never blocks UI or steals threads from focused foreground art.
     */
    public static void warmLibraryInBackground(Context context, List<GameEntry> games) {
        if (context == null || games == null || games.isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        for (GameEntry g : games) {
            if (g == null) continue;
            String key = GameArtFetcher.primaryKeyFor(g);
            if (key == null) continue;
            if (ImageArtCache.getCached(key) != null || ImageArtCache.isDiskCached(appCtx, key)) {
                continue;
            }
            List<String> candidates = GameArtFetcher.candidateUrlsFor(g);
            if (!candidates.isEmpty()) {
                ImageArtCache.loadCandidates(appCtx, key, candidates, true, null);
            }
        }
    }

    private static void enqueueGame(Context context, GameEntry game, boolean lowPriority, GameArtCallback callback) {
        if (game == null) return;
        String key = GameArtFetcher.primaryKeyFor(game);
        if (key == null) return;
        Bitmap cached = ImageArtCache.getCached(key);
        if (cached != null) {
            if (callback != null) callback.onArtReady(game, key, cached);
            return;
        }
        List<String> candidates = GameArtFetcher.candidateUrlsFor(game);
        if (candidates.isEmpty()) return;
        ImageArtCache.loadCandidates(context, key, candidates, lowPriority, (k, bmp) -> {
            if (callback != null) callback.onArtReady(game, k, bmp);
        });
    }
}
