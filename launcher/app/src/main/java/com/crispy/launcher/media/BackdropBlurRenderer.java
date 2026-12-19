package com.crispy.launcher.media;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single cached downsampled blurred backdrop renderer (Phase 8).
 * Never runs per-card live blur passes: downsamples artwork to a small 160x90 canvas off the UI
 * thread, applies a fast 3-pass separable box blur, and caches the result keyed by uri + radius.
 */
public final class BackdropBlurRenderer {

    public interface Callback {
        void onReady(String key, Bitmap blurred);
    }

    private static final int SAMPLE_W = 160;
    private static final int SAMPLE_H = 90;
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(8 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private BackdropBlurRenderer() {}

    public static void render(String uri, Bitmap source, int radius, Callback callback) {
        if (source == null || source.isRecycled() || callback == null) return;
        String key = (uri != null ? uri : String.valueOf(System.identityHashCode(source))) + "@r" + radius;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            callback.onReady(key, cached);
            return;
        }

        EXECUTOR.execute(() -> {
            Bitmap small = Bitmap.createScaledBitmap(source, SAMPLE_W, SAMPLE_H, true);
            Bitmap out = (radius <= 0) ? small : fastBoxBlur(small, Math.max(2, Math.round(radius * 0.75f)));
            if (out != small) small.recycle();
            CACHE.put(key, out);
            MAIN.post(() -> callback.onReady(key, out));
        });
    }

    /** Fast 3-pass separable box blur on a 160x90 bitmap (true Gaussian approximation, ~2ms on TV CPU). */
    static Bitmap fastBoxBlur(Bitmap src, int radius) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pix = new int[w * h];
        int[] tmp = new int[w * h];
        src.getPixels(pix, 0, w, 0, 0, w, h);

        for (int pass = 0; pass < 3; pass++) {
            blurHorizontal(pix, tmp, w, h, radius);
            blurVertical(tmp, pix, w, h, radius);
        }

        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(pix, 0, w, 0, 0, w, h);
        return out;
    }

    private static void blurHorizontal(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[row + clamp(i, 0, w - 1)];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int addC = in[row + clamp(x + r + 1, 0, w - 1)];
                int subC = in[row + clamp(x - r, 0, w - 1)];
                rSum += ((addC >> 16) & 0xFF) - ((subC >> 16) & 0xFF);
                gSum += ((addC >> 8) & 0xFF) - ((subC >> 8) & 0xFF);
                bSum += (addC & 0xFF) - (subC & 0xFF);
            }
        }
    }

    private static void blurVertical(int[] in, int[] out, int w, int h, int r) {
        int div = 2 * r + 1;
        for (int x = 0; x < w; x++) {
            int rSum = 0, gSum = 0, bSum = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[clamp(i, 0, h - 1) * w + x];
                rSum += (c >> 16) & 0xFF;
                gSum += (c >> 8) & 0xFF;
                bSum += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = 0xFF000000 | ((rSum / div) << 16) | ((gSum / div) << 8) | (bSum / div);
                int addC = in[clamp(y + r + 1, 0, h - 1) * w + x];
                int subC = in[clamp(y - r, 0, h - 1) * w + x];
                rSum += ((addC >> 16) & 0xFF) - ((subC >> 16) & 0xFF);
                gSum += ((addC >> 8) & 0xFF) - ((subC >> 8) & 0xFF);
                bSum += (addC & 0xFF) - (subC & 0xFF);
            }
        }
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }
}
