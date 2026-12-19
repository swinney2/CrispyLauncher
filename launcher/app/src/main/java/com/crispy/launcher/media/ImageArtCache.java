package com.crispy.launcher.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import java.io.File;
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
 * Dependency-free async artwork loader with:
 * - 24 MiB RGB_565 in-memory LruCache
 * - Bounded disk cache in cacheDir/art/ (downsampled JPEG)
 * - Persistent negative-miss cache for confirmed HTTP 404/410 misses (never caches transient network errors)
 * - Request coalescing so concurrent callers for the same URI all get notified
 */
public final class ImageArtCache {

    public interface Callback {
        void onLoaded(String uri, Bitmap bitmap);
    }

    private static final String TAG = "Crispy.ArtCache";
    private static final int MAX_DIM_PX = 480;
    private static final long MAX_DISK_BYTES = 48L * 1024L * 1024L;
    private static final String PREFS_MISSES = "crispy_art_misses";
    private static final String KEY_MISS_SET = "confirmed_404_uris";

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);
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

    public static Bitmap getCached(String uri) {
        if (uri == null || uri.isEmpty()) return null;
        Bitmap bmp = CACHE.get(uri);
        return (bmp != null && !bmp.isRecycled()) ? bmp : null;
    }

    public static void load(Context context, String uriString, Callback callback) {
        if (context == null || uriString == null || uriString.isEmpty()) return;
        Bitmap cached = getCached(uriString);
        if (cached != null) {
            if (callback != null) callback.onLoaded(uriString, cached);
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (isConfirmedMiss(appCtx, uriString)) {
            return;
        }

        boolean shouldStart;
        synchronized (PENDING) {
            List<Callback> waiters = PENDING.get(uriString);
            if (waiters != null) {
                if (callback != null) waiters.add(callback);
                shouldStart = false;
            } else {
                List<Callback> list = new ArrayList<>();
                if (callback != null) list.add(callback);
                PENDING.put(uriString, list);
                shouldStart = true;
            }
        }
        if (!shouldStart) return;

        EXECUTOR.execute(() -> {
            Bitmap decoded = null;
            try {
                File diskFile = diskFileFor(appCtx, uriString);
                if (diskFile != null && diskFile.isFile() && diskFile.length() > 0L) {
                    decoded = decodeDiskFile(diskFile);
                    if (decoded != null) {
                        diskFile.setLastModified(System.currentTimeMillis());
                    }
                }
                if (decoded == null) {
                    decoded = fetchAndDecode(appCtx, uriString);
                    if (decoded != null && diskFile != null) {
                        writeDiskCache(diskFile, decoded);
                    }
                }
                if (decoded != null) {
                    CACHE.put(uriString, decoded);
                }
            } catch (ConfirmedMissException miss) {
                recordConfirmedMiss(appCtx, uriString);
            } catch (Exception e) {
                Log.w(TAG, "Failed loading " + uriString + ": " + e.getMessage());
            }

            List<Callback> waiters;
            synchronized (PENDING) {
                waiters = PENDING.remove(uriString);
            }
            if (decoded != null && waiters != null && !waiters.isEmpty()) {
                Bitmap result = decoded;
                MAIN.post(() -> {
                    for (Callback cb : waiters) {
                        cb.onLoaded(uriString, result);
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
                    return null;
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
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
    }

    private static Bitmap decodeDownsampled(InputStream is) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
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

    private static File diskFileFor(Context context, String uriString) {
        File dir = new File(context.getCacheDir(), "art");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, sha256Hex(uriString) + ".jpg");
    }

    private static void writeDiskCache(File dest, Bitmap bmp) {
        File tmp = new File(dest.getParentFile(), dest.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos);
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

    private static synchronized boolean isConfirmedMiss(Context context, String uri) {
        if (confirmedMisses == null) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_MISSES, Context.MODE_PRIVATE);
            Set<String> saved = prefs.getStringSet(KEY_MISS_SET, Collections.emptySet());
            confirmedMisses = new HashSet<>(saved);
        }
        return confirmedMisses.contains(uri);
    }

    private static synchronized void recordConfirmedMiss(Context context, String uri) {
        if (confirmedMisses == null) {
            isConfirmedMiss(context, uri);
        }
        if (confirmedMisses.add(uri)) {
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
