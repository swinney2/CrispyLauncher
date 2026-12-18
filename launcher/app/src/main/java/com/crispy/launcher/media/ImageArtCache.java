package com.crispy.launcher.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight, dependency-free async artwork loader and in-memory LruCache for
 * Continue Watching posters (https://, http://, content://) and game artwork.
 * Coalesces concurrent requests for the same URI and notifies every waiting callback.
 */
public final class ImageArtCache {

    public interface Callback {
        void onLoaded(String uri, Bitmap bitmap);
    }

    private static final String TAG = "Crispy.ArtCache";
    private static final int MAX_DIM_PX = 640;
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<String, List<Callback>> PENDING = new HashMap<>();

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(16 * 1024) {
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
        if (uriString == null || uriString.isEmpty()) return;
        Bitmap cached = getCached(uriString);
        if (cached != null) {
            if (callback != null) callback.onLoaded(uriString, cached);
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

        Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Bitmap decoded = null;
            try {
                decoded = fetchAndDecode(appCtx, uriString);
                if (decoded != null) {
                    CACHE.put(uriString, decoded);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed loading " + uriString + ": " + e);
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

    private static Bitmap fetchAndDecode(Context context, String uriString) throws Exception {
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
            HttpURLConnection conn = (HttpURLConnection) new URL(uriString).openConnection();
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CrispyLauncher/1.0");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(true);
            try (InputStream is = conn.getInputStream()) {
                return decodeDownsampled(is);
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

    private static Bitmap decodeDownsampled(InputStream is) {
        Bitmap raw = BitmapFactory.decodeStream(is);
        if (raw == null) return null;
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= MAX_DIM_PX && h <= MAX_DIM_PX) return raw;
        float scale = Math.min((float) MAX_DIM_PX / w, (float) MAX_DIM_PX / h);
        Bitmap scaled = Bitmap.createScaledBitmap(raw, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
        if (scaled != raw) raw.recycle();
        return scaled;
    }
}
