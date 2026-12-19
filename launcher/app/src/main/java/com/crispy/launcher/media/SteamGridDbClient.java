package com.crispy.launcher.media;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

import com.crispy.launcher.games.GameEntry;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Opt-in SteamGridDB API v2 client for the Artwork Picker ONLY.
 * Never called during ROM scans, scrolling, or background preloading.
 * Never logs the API key or Authorization header.
 */
public final class SteamGridDbClient {

    public enum ErrorKind {
        NONE,
        NO_KEY,
        UNAUTHORIZED,
        RATE_LIMITED,
        NETWORK,
        NO_RESULTS
    }

    public interface SearchCallback {
        void onResult(ErrorKind error, SteamGridDbMatcher.MatchDecision decision);
    }

    public interface AssetsCallback {
        void onResult(ErrorKind error, List<GameArtFetcher.ArtCandidate> candidates);
    }

    private static final String TAG = "Crispy.SGDB";
    private static final String API_BASE = "https://www.steamgriddb.com/api/v2";
    private static final long CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L;
    private static final int MAX_PAGES = 2;

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "CrispySgdb");
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private SteamGridDbClient() {}

    public static void searchAndDecide(
            Context context,
            GameEntry game,
            int expectedYear,
            AtomicBoolean cancelled,
            SearchCallback callback
    ) {
        if (context == null || game == null || callback == null) return;
        Context appCtx = context.getApplicationContext();
        String apiKey = SteamGridDbKeyStore.getKey(appCtx);
        if (apiKey.isEmpty()) {
            postSearch(cancelled, callback, ErrorKind.NO_KEY, new SteamGridDbMatcher.MatchDecision(null, Collections.emptyList(), false));
            return;
        }
        String query = SteamGridDbMatcher.cleanSearchQuery(game);
        if (query.isEmpty()) {
            postSearch(cancelled, callback, ErrorKind.NO_RESULTS, new SteamGridDbMatcher.MatchDecision(null, Collections.emptyList(), false));
            return;
        }

        EXEC.execute(() -> {
            if (cancelled != null && cancelled.get()) return;
            try {
                String json = fetchSearchJson(appCtx, apiKey, query);
                List<SteamGridDbMatcher.SearchMatch> matches = SteamGridDbMatcher.parseSearchResponse(json);
                if (matches.isEmpty()) {
                    String alt = SteamGridDbMatcher.alternateSearchQuery(query);
                    if (!alt.isEmpty() && !alt.equalsIgnoreCase(query)) {
                        String altJson = fetchSearchJson(appCtx, apiKey, alt);
                        matches = SteamGridDbMatcher.parseSearchResponse(altJson);
                    }
                }
                if (matches.isEmpty()) {
                    postSearch(cancelled, callback, ErrorKind.NO_RESULTS,
                            new SteamGridDbMatcher.MatchDecision(null, Collections.emptyList(), false));
                    return;
                }
                SteamGridDbMatcher.MatchDecision decision =
                        SteamGridDbMatcher.decideMatch(query, expectedYear, game.platform, matches);
                postSearch(cancelled, callback, ErrorKind.NONE, decision);
            } catch (SgdbHttpException e) {
                Log.w(TAG, "Search failed: " + e.error);
                postSearch(cancelled, callback, e.error,
                        new SteamGridDbMatcher.MatchDecision(null, Collections.emptyList(), false));
            } catch (Exception e) {
                Log.w(TAG, "Search network error");
                postSearch(cancelled, callback, ErrorKind.NETWORK,
                        new SteamGridDbMatcher.MatchDecision(null, Collections.emptyList(), false));
            }
        });
    }

    public static void fetchAssets(
            Context context,
            int sgdbGameId,
            ArtworkSlot slot,
            AtomicBoolean cancelled,
            AssetsCallback callback
    ) {
        if (context == null || sgdbGameId <= 0 || slot == null || callback == null) return;
        Context appCtx = context.getApplicationContext();
        String apiKey = SteamGridDbKeyStore.getKey(appCtx);
        if (apiKey.isEmpty()) {
            postAssets(cancelled, callback, ErrorKind.NO_KEY, Collections.emptyList());
            return;
        }

        EXEC.execute(() -> {
            if (cancelled != null && cancelled.get()) return;
            try {
                List<GameArtFetcher.ArtCandidate> combined = new ArrayList<>();
                Set<String> seen = new LinkedHashSet<>();
                for (int page = 0; page < MAX_PAGES; page++) {
                    if (cancelled != null && cancelled.get()) return;
                    String path = slot == ArtworkSlot.BACKDROP
                            ? "/heroes/game/" + sgdbGameId + "?types=static&nsfw=false&humor=false&epilepsy=false&page=" + page
                            : "/grids/game/" + sgdbGameId + "?dimensions=920x430,460x215&types=static&nsfw=false&humor=false&epilepsy=false&page=" + page;
                    String json = fetchCachedGet(appCtx, apiKey, "asset_" + slot.key + "_" + sgdbGameId + "_p" + page, path);
                    List<GameArtFetcher.ArtCandidate> pageItems = SteamGridDbMatcher.parseAssetsResponse(json, slot);
                    for (GameArtFetcher.ArtCandidate c : pageItems) {
                        if (seen.add(ArtworkPickerModel.canonicalUriKey(c.uri))) {
                            combined.add(c);
                        }
                    }
                    // SteamGridDB returns 50 items per full page; stop early on partial pages.
                    if (rawDataCount(json) < 50) break;
                }
                postAssets(cancelled, callback, combined.isEmpty() ? ErrorKind.NO_RESULTS : ErrorKind.NONE, combined);
            } catch (SgdbHttpException e) {
                Log.w(TAG, "Asset fetch failed: " + e.error);
                postAssets(cancelled, callback, e.error, Collections.emptyList());
            } catch (Exception e) {
                Log.w(TAG, "Asset fetch network error");
                postAssets(cancelled, callback, ErrorKind.NETWORK, Collections.emptyList());
            }
        });
    }

    private static int rawDataCount(String json) {
        Object parsed = SteamGridDbJson.parse(json);
        return SteamGridDbJson.asArray(SteamGridDbJson.asObject(parsed).get("data")).size();
    }

    private static String fetchSearchJson(Context ctx, String apiKey, String query) throws Exception {
        String encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20");
        return fetchCachedGet(ctx, apiKey, "search_" + sha256Hex(query.toLowerCase()), "/search/autocomplete/" + encoded);
    }

    private static String fetchCachedGet(Context ctx, String apiKey, String cacheName, String apiPath) throws Exception {
        File cacheFile = cacheFileFor(ctx, cacheName);
        if (cacheFile != null && cacheFile.isFile()
                && System.currentTimeMillis() - cacheFile.lastModified() < CACHE_TTL_MS) {
            String cached = readUtf8File(cacheFile);
            if (cached != null && !cached.isEmpty()) return cached;
        }
        String body = httpGet(apiBaseUrl(apiPath), apiKey);
        if (cacheFile != null && body != null && !body.isEmpty()) {
            writeUtf8File(cacheFile, body);
        }
        return body;
    }

    private static String apiBaseUrl(String apiPath) {
        return API_BASE + apiPath;
    }

    private static String httpGet(String urlString, String apiKey) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlString).openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization", "Bearer " + apiKey);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "CrispyLauncher/1.0 (Android TV)");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(8000);
        conn.setInstanceFollowRedirects(true);
        try {
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SgdbHttpException(ErrorKind.UNAUTHORIZED);
            }
            if (code == 429) {
                throw new SgdbHttpException(ErrorKind.RATE_LIMITED);
            }
            if (code < 200 || code >= 300) {
                throw new SgdbHttpException(ErrorKind.NETWORK);
            }
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > 2 * 1024 * 1024) throw new IOException("Response too large");
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static File cacheFileFor(Context ctx, String name) {
        File dir = new File(ctx.getCacheDir(), "sgdb_cache_v1");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, name + ".json");
    }

    private static String readUtf8File(File file) {
        try (InputStream is = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeUtf8File(File file, String content) {
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(file)) tmp.delete();
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static void postSearch(
            AtomicBoolean cancelled,
            SearchCallback callback,
            ErrorKind error,
            SteamGridDbMatcher.MatchDecision decision
    ) {
        if (cancelled != null && cancelled.get()) return;
        MAIN.post(() -> {
            if (cancelled == null || !cancelled.get()) {
                callback.onResult(error, decision);
            }
        });
    }

    private static void postAssets(
            AtomicBoolean cancelled,
            AssetsCallback callback,
            ErrorKind error,
            List<GameArtFetcher.ArtCandidate> candidates
    ) {
        if (cancelled != null && cancelled.get()) return;
        MAIN.post(() -> {
            if (cancelled == null || !cancelled.get()) {
                callback.onResult(error, candidates);
            }
        });
    }

    private static final class SgdbHttpException extends Exception {
        final ErrorKind error;
        SgdbHttpException(ErrorKind error) {
            this.error = error;
        }
    }
}
