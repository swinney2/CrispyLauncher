package com.crispy.launcher.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.util.LruCache;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dependency-free async artwork loader & cache:
 * - 24 MiB ARGB_8888 in-memory LruCache (smooth gradients, zero 565 banding)
 * - Bounded 48 MiB disk cache in cacheDir/art_v2/ (downsampled card-sized JPEG)
 * - Multi-candidate fallback loading (local sidecar -> GitHub raw Snaps -> Boxarts)
 * - Persistent negative-miss cache ONLY when all candidates confirm HTTP 404/410
 * - Coalesces concurrent waiters for the same key
 */
public final class ImageArtCache {

    public interface Callback {
        void onLoaded(String key, Bitmap bitmap);
    }

    private static final String TAG = "Crispy.ArtCache";
    private static final int MAX_DIM_PX = 480;
    private static final long MAX_DISK_BYTES = 48L * 1024L * 1024L;
    private static final String PREFS_MISSES = "crispy_art_misses_v2";
    private static final String KEY_MISS_SET = "confirmed_404_keys";

    private static final ExecutorService FOREGROUND_EXEC = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "CrispyArtFg");
        return t;
    });

    private static final ExecutorService PRELOAD_EXEC = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST);
            r.run();
        }, "CrispyArtPreload");
        return t;
    });

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, List<Callback>> PENDING = new HashMap<>();
    private static Set<String> confirmedMisses;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private ImageArtCache() {}

    public static Bitmap getCached(String key) {
        if (key == null || key.isEmpty()) return null;
        Bitmap bmp = CACHE.get(key);
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    public static boolean isDiskCached(Context context, String key) {
        if (context == null || key == null || key.isEmpty()) return false;
        File f = diskFileFor(context.getApplicationContext(), key);
        return f != null && f.isFile() && f.length() > 0L;
    }

    public static void load(Context context, String uriString, Callback callback) {
        if (uriString == null || uriString.isEmpty()) return;
        loadCandidates(context, uriString, Collections.singletonList(uriString), false, callback);
    }

    public static void loadCandidates(
            Context context,
            String cacheKey,
            List<String> candidateUris,
            boolean lowPriority,
            Callback callback
    ) {
        if (context == null || cacheKey == null || cacheKey.isEmpty()
                || candidateUris == null || candidateUris.isEmpty()) {
            return;
        }
        Bitmap cached = getCached(cacheKey);
        if (cached != null) {
            if (callback != null) callback.onLoaded(cacheKey, cached);
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (isConfirmedMiss(appCtx, cacheKey)) {
            return;
        }

        boolean shouldStart;
        synchronized (PENDING) {
            List<Callback> waiters = PENDING.get(cacheKey);
            if (waiters != null) {
                if (callback != null) waiters.add(callback);
                shouldStart = false;
            } else {
                List<Callback> list = new ArrayList<>();
                if (callback != null) list.add(callback);
                PENDING.put(cacheKey, list);
                shouldStart = true;
            }
        }
        if (!shouldStart) return;

        ExecutorService exec = lowPriority ? PRELOAD_EXEC : FOREGROUND_EXEC;
        exec.execute(() -> {
            Bitmap decoded = null;
            boolean sawTransientError = false;
            int confirmed404Count = 0;

            try {
                File diskFile = diskFileFor(appCtx, cacheKey);
                if (diskFile != null && diskFile.isFile() && diskFile.length() > 0L) {
                    decoded = decodeDiskFile(diskFile);
                    if (decoded != null) {
                        diskFile.setLastModified(System.currentTimeMillis());
                    }
                }
                if (decoded == null) {
                    for (String uri : candidateUris) {
                        if (uri == null || uri.isEmpty()) continue;
                        try {
                            decoded = fetchAndDecode(appCtx, uri);
                            if (decoded != null) {
                                if (diskFile != null) writeDiskCache(diskFile, decoded);
                                break;
                            }
                        } catch (ConfirmedMissException miss) {
                            confirmed404Count++;
                        } catch (Exception e) {
                            sawTransientError = true;
                            Log.w(TAG, "Transient art error for " + uri + ": " + e.getMessage());
                        }
                    }
                    // Only record permanent miss if every candidate returned 404/410 and zero transient errors occurred
                    if (decoded == null && !sawTransientError && confirmed404Count > 0) {
                        recordConfirmedMiss(appCtx, cacheKey);
                    }
                }
                if (decoded != null) {
                    CACHE.put(cacheKey, decoded);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed loading " + cacheKey + ": " + e.getMessage());
            }

            List<Callback> waiters;
            synchronized (PENDING) {
                waiters = PENDING.remove(cacheKey);
            }
            if (decoded != null && waiters != null && !waiters.isEmpty()) {
                Bitmap result = decoded;
                MAIN.post(() -> {
                    for (Callback cb : waiters) {
                        cb.onLoaded(cacheKey, result);
                    }
                });
            }
        });
    }

    private static final class ConfirmedMissException extends Exception {
        ConfirmedMissException(int code) {
            super("HTTP " + code);
        }
    }

    private static Bitmap fetchAndDecode(Context context, String uriString) throws Exception {
        if (uriString.startsWith("file://")) {
            File f = new File(uriString.substring("file://".length()));
            if (!f.isFile()) return null;
            try (InputStream is = new FileInputStream(f)) {
                return decodeDownsampled(is);
            }
        }
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
            HttpURLConnection conn = (HttpURLConnection) new URL(uriString).openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CrispyLauncher/1.0");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(7000);
            conn.setInstanceFollowRedirects(true);
            try {
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_GONE) {
                    throw new ConfirmedMissException(code);
                }
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException("HTTP " + code);
                }
                try (InputStream is = conn.getInputStream()) {
                    return decodeDownsampled(is);
                }
            } finally {
                conn.disconnect();
            }
        }
        Uri uri = Uri.parse(uriString);
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            return decodeDownsampled(is);
        }
    }

    private static Bitmap decodeDiskFile(File file) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    private static Bitmap decodeDownsampled(InputStream is) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
        if (raw == null) return null;
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= MAX_DIM_PX && h <= MAX_DIM_PX) return raw;
        float scale = Math.min((float) MAX_DIM_PX / w, (float) MAX_DIM_PX / h);
        Bitmap scaled = Bitmap.createScaledBitmap(
                raw,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true
        );
        if (scaled != raw) raw.recycle();
        return scaled;
    }

    private static File diskFileFor(Context context, String key) {
        File dir = new File(context.getCacheDir(), "art_v2");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, sha256Hex(key) + ".jpg");
    }

    private static void writeDiskCache(File dest, Bitmap bmp) {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos);
            fos.flush();
        } catch (Exception e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(dest)) {
            tmp.delete();
        }
        trimDiskCacheIfNeeded(dest.getParentFile());
    }

    private static void trimDiskCacheIfNeeded(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null || files.length < 40) return;
        long total = 0L;
        for (File f : files) total += f.length();
        if (total <= MAX_DISK_BYTES) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        long target = (MAX_DISK_BYTES * 3L) / 4L;
        for (File f : files) {
            if (total <= target) break;
            long len = f.length();
            if (f.delete()) total -= len;
        }
    }

    private static synchronized boolean isConfirmedMiss(Context context, String key) {
        if (confirmedMisses == null) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_MISSES, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet(KEY_MISS_SET, Collections.emptySet());
            confirmedMisses = new HashSet<>(saved);
        }
        return confirmedMisses.contains(key);
    }

    private static synchronized void recordConfirmedMiss(Context context, String key) {
        if (confirmedMisses == null) {
            isConfirmedMiss(context, key);
        }
        if (confirmedMisses.add(key)) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_MISSES, Context.MODE_PRIVATE);
            prefs.edit().putStringSet(KEY_MISS_SET, new HashSet<>(confirmedMisses)).apply();
        }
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
}
