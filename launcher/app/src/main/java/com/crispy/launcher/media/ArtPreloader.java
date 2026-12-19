package com.crispy.launcher.media;

import android.content.Context;
import android.graphics.Bitmap;

import com.crispy.launcher.games.GameCatalog;
import com.crispy.launcher.games.GameEntry;

import java.util.List;

/**
 * Seamless background artwork scraper and preloader:
 * - Immediately loads high-priority focused/visible game Card and Backdrop art
 * - Respects per-game, per-slot overrides (AUTO / NONE / PINNED)
 * - Silently preloads a sliding window (+/-8 cards) around focus in Console Libraries
 * - Silently warms the entire scanned library in the background after ROM scans and on cold start
 *   using ImageArtCache's low-priority 2-thread pool so UI scrolling stays locked at 60fps.
 */
public final class ArtPreloader {

    public interface GameArtCallback {
        void onArtReady(GameEntry game, String artKey, Bitmap bitmap);
    }

    private ArtPreloader() {}

    /** High-priority load for a single visible or focused game Card slot. */
    public static void loadGameArt(Context context, GameEntry game, GameArtCallback callback) {
        loadGameSlot(context, game, ArtworkSlot.CARD, false, callback);
    }

    /** High-priority load for a single visible or focused game Backdrop slot. */
    public static void loadGameBackdrop(Context context, GameEntry game, GameArtCallback callback) {
        loadGameSlot(context, game, ArtworkSlot.BACKDROP, false, callback);
    }

    /**
     * High-priority load for a game's Auto artwork (ignores per-game Card/Backdrop overrides).
     * Used for Home → Games console tiles so a per-game pin never alters the console backdrop.
     */
    public static void loadAutoGameArt(Context context, GameEntry game, GameArtCallback callback) {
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

    private static void loadGameSlot(
            Context context,
            GameEntry game,
            ArtworkSlot slot,
            boolean lowPriority,
            GameArtCallback callback
    ) {
        if (context == null || game == null || slot == null) return;
        String key = GameArtFetcher.cacheKeyFor(context, game, slot);
        if (key == null) {
            if (callback != null) callback.onArtReady(game, null, null);
            return;
        }
        Bitmap cached = ImageArtCache.getCached(key);
        if (cached != null) {
            if (callback != null) callback.onArtReady(game, key, cached);
            return;
        }
        List<String> candidates = GameArtFetcher.resolveCandidatesFor(context, game, slot);
        if (candidates.isEmpty()) {
            if (callback != null) callback.onArtReady(game, null, null);
            return;
        }
        ImageArtCache.loadCandidates(context, key, candidates, lowPriority, (k, bmp) -> {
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
        for (int dist = 1; dist <= Math.min(radius, n / 2); dist++) {
            boolean lowPriority = dist > 2;
            int right = (clamped + dist) % n;
            int left = (clamped - dist + n) % n;
            enqueueGame(context, games.get(right), lowPriority, callback);
            if (left != right) enqueueGame(context, games.get(left), lowPriority, callback);
        }
    }

    /**
     * Silent background library warmer (called on ROM scan completion and Home cold start).
     * Never blocks UI or steals threads from focused foreground art.
     */
    public static void warmLibraryInBackground(Context context, List<GameEntry> games) {
        if (context == null || games == null || games.isEmpty()) return;
        Context appCtx = context.getApplicationContext();
        List<GameEntry> batch = new java.util.ArrayList<>(games);
        GameCatalog.warm(appCtx, batch, () -> warmIndexedGames(appCtx, batch));
    }

    private static void warmIndexedGames(Context appCtx, List<GameEntry> games) {
        for (GameEntry g : games) {
            if (g == null) continue;
            String key = GameArtFetcher.cacheKeyFor(appCtx, g, ArtworkSlot.CARD);
            if (key == null) continue;
            if (ImageArtCache.getCached(key) != null || ImageArtCache.isDiskCached(appCtx, key)) {
                continue;
            }
            List<String> candidates = GameArtFetcher.resolveCandidatesFor(appCtx, g, ArtworkSlot.CARD);
            if (!candidates.isEmpty()) {
                ImageArtCache.loadCandidates(appCtx, key, candidates, true, null);
            }
        }
    }

    private static void enqueueGame(Context context, GameEntry game, boolean lowPriority, GameArtCallback callback) {
        if (game == null) return;
        loadGameSlot(context, game, ArtworkSlot.CARD, lowPriority, callback);
    }
}
