package com.crispy.launcher.media;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single cached downsampled atmospheric backdrop renderer:
 * - Downsamples cropped 16:9 art to 320x180 off the UI thread.
 * - Latest-only coalescing queue skips stale slider requests when holding Left/Right.
 * - Cache-hit and render callbacks both post via MAIN (never synchronous recursion).
 * - Pipeline (0..1 float RGB):
 *   1. Grayscale detection & lifted platform tinting (Game Boy art).
 *   2. Auto-brightness gain from mean luminance.
 *   3. Gaussian blur -> saturation -> brightness -> shadow deepen.
 *   4. Bloom from half-blur copy -> smoothstep cutoff -> spread blur -> saturation -> bloom -> screen blend.
 *   5. Optional console tint blend (Home > Games console tiles).
 *   6. Ordered 4x4 Bayer dithering to 8-bit ARGB_8888 before upscaling.
 */
public final class BackdropBlurRenderer {

    public interface Callback {
        void onReady(String key, Bitmap blurred);
    }

    private static final class RenderRequest {
        final long token;
        final String key;
        final Bitmap source;
        final BackdropParams params;
        final Callback callback;

        RenderRequest(long token, String key, Bitmap source, BackdropParams params, Callback callback) {
            this.token = token;
            this.key = key;
            this.source = source;
            this.params = params;
            this.callback = callback;
        }
    }

    private static final String TAG = "Crispy.Backdrop";
    private static final int SAMPLE_W = 320;
    private static final int SAMPLE_H = 180;
    private static final int LIGHT_W = 160;
    private static final int LIGHT_H = 90;
    private static final float LIGHT_BLUR_PCT = 4.0f;
    private static final float GRAYSCALE_CHROMA_THRESHOLD = 0.06f;

    private static final float[][] BAYER_4X4 = {
            {0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f},
            {12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f},
            {3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f},
            {15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f}
    };

    private static final class CachedPair {
        final Bitmap backdrop;
        final Bitmap glassLight;

        CachedPair(Bitmap backdrop, Bitmap glassLight) {
            this.backdrop = backdrop;
            this.glassLight = glassLight;
        }
    }

    private static final class AndroidState {
        static final Handler MAIN = new Handler(Looper.getMainLooper());
        static final LruCache<String, CachedPair> CACHE = new LruCache<String, CachedPair>(10 * 1024) {
            @Override
            protected int sizeOf(String key, CachedPair value) {
                int bytes = 0;
                if (value.backdrop != null) bytes += value.backdrop.getByteCount();
                if (value.glassLight != null) bytes += value.glassLight.getByteCount();
                return Math.max(1, bytes / 1024);
            }
        };
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CrispyBackdrop");
        return t;
    });
    private static final Object LOCK = new Object();
    private static final AtomicLong SEQ = new AtomicLong(0L);
    private static final AtomicBoolean WORKER_RUNNING = new AtomicBoolean(false);
    private static RenderRequest pendingRequest = null;

    private BackdropBlurRenderer() {}

    public static String cacheKey(String uri, Bitmap source, BackdropParams params) {
        String id = uri != null ? uri : (source != null ? String.valueOf(System.identityHashCode(source)) : "none");
        BackdropParams p = params != null ? params : BackdropParams.fromLook(BackdropLook.CINEMATIC, 0, 0f);
        return id + "|" + p.filterCacheKey();
    }

    /** Fast O(1) lookup for the pre-overlay blurred glass-light bitmap matching cacheKey. */
    public static Bitmap getCachedGlassLight(String cacheKey) {
        if (cacheKey == null) return null;
        CachedPair pair = AndroidState.CACHE.get(cacheKey);
        if (pair == null || pair.glassLight == null || pair.glassLight.isRecycled()) return null;
        return pair.glassLight;
    }

    public static void render(String uri, Bitmap source, BackdropParams params, Callback callback) {
        if (source == null || source.isRecycled() || callback == null) return;
        final BackdropParams safeParams = params != null
                ? params
                : BackdropParams.fromLook(BackdropLook.CINEMATIC, 0, 0f);
        final String key = cacheKey(uri, source, safeParams);
        final long token = SEQ.incrementAndGet();

        CachedPair cached = AndroidState.CACHE.get(key);
        if (cached != null && cached.backdrop != null && !cached.backdrop.isRecycled()) {
            final Bitmap hit = cached.backdrop;
            synchronized (LOCK) {
                pendingRequest = null;
            }
            AndroidState.MAIN.post(() -> {
                if (token == SEQ.get() && !hit.isRecycled()) {
                    callback.onReady(key, hit);
                }
            });
            return;
        }

        synchronized (LOCK) {
            pendingRequest = new RenderRequest(token, key, source, safeParams, callback);
        }
        scheduleWorker();
    }

    private static void scheduleWorker() {
        if (!WORKER_RUNNING.compareAndSet(false, true)) return;
        EXECUTOR.execute(() -> {
            try {
                while (true) {
                    RenderRequest req;
                    synchronized (LOCK) {
                        req = pendingRequest;
                        pendingRequest = null;
                        if (req == null) {
                            WORKER_RUNNING.set(false);
                            return;
                        }
                    }
                    // Skip stale requests immediately
                    if (req.token != SEQ.get()) continue;
                    if (req.source.isRecycled()) continue;

                    CachedPair cached = AndroidState.CACHE.get(req.key);
                    if (cached != null && cached.backdrop != null && !cached.backdrop.isRecycled()) {
                        final Bitmap hit = cached.backdrop;
                        if (req.token == SEQ.get()) {
                            final RenderRequest done = req;
                            AndroidState.MAIN.post(() -> {
                                if (done.token == SEQ.get() && !hit.isRecycled()) {
                                    done.callback.onReady(done.key, hit);
                                }
                            });
                        }
                        continue;
                    }

                    long startMs = SystemClock.elapsedRealtime();
                    BackdropCrop crop = new BackdropCrop(req.source.getWidth(), req.source.getHeight());
                    Rect src = new Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height);
                    Bitmap small = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
                    new Canvas(small).drawBitmap(req.source, src, new Rect(0, 0, SAMPLE_W, SAMPLE_H),
                            new Paint(Paint.FILTER_BITMAP_FLAG));

                    int[] inPix = new int[SAMPLE_W * SAMPLE_H];
                    small.getPixels(inPix, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
                    small.recycle();

                    int[] outPix = processPixels(inPix, SAMPLE_W, SAMPLE_H, req.params);
                    Bitmap out = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
                    out.setPixels(outPix, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);

                    int[] lightPix = processGlassLightPixels(outPix, SAMPLE_W, SAMPLE_H, LIGHT_W, LIGHT_H);
                    Bitmap light = Bitmap.createBitmap(LIGHT_W, LIGHT_H, Bitmap.Config.ARGB_8888);
                    light.setPixels(lightPix, 0, LIGHT_W, 0, 0, LIGHT_W, LIGHT_H);

                    long elapsedMs = SystemClock.elapsedRealtime() - startMs;
                    Log.d(TAG, "Rendered " + req.key + " in " + elapsedMs + "ms");

                    AndroidState.CACHE.put(req.key, new CachedPair(out, light));
                    if (req.token == SEQ.get()) {
                        final RenderRequest done = req;
                        AndroidState.MAIN.post(() -> {
                            if (done.token == SEQ.get() && !out.isRecycled()) {
                                done.callback.onReady(done.key, out);
                            }
                        });
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "Backdrop render failed", t);
                WORKER_RUNNING.set(false);
            } finally {
                // Handle race where a new request arrived right as we exited the loop
                boolean more;
                synchronized (LOCK) {
                    more = pendingRequest != null;
                    if (!more) WORKER_RUNNING.set(false);
                }
                if (more && WORKER_RUNNING.compareAndSet(false, true)) {
                    scheduleWorker();
                }
            }
        });
    }

    /**
     * Pure JVM-testable atmospheric backdrop filter pipeline operating on 0..1 float RGB.
     */
    static int[] processPixels(int[] argb, int w, int h, BackdropParams params) {
        int n = w * h;
        float[] srcR = new float[n];
        float[] srcG = new float[n];
        float[] srcB = new float[n];

        double chromaSum = 0.0;
        for (int i = 0; i < n; i++) {
            int c = argb[i];
            float r = ((c >> 16) & 0xFF) / 255f;
            float g = ((c >> 8) & 0xFF) / 255f;
            float b = (c & 0xFF) / 255f;
            srcR[i] = r;
            srcG[i] = g;
            srcB[i] = b;
            float maxC = Math.max(r, Math.max(g, b));
            float minC = Math.min(r, Math.min(g, b));
            chromaSum += (maxC - minC);
        }

        // Step A: Tint nearly grayscale art (e.g. Game Boy screenshots) with a visible lifted platform hue
        float meanChroma = (float) (chromaSum / Math.max(1, n));
        if (meanChroma < GRAYSCALE_CHROMA_THRESHOLD && params.tintColor != 0) {
            float[] tint = liftTintColor(params.tintColor, 0.48f, 1.0f);
            for (int i = 0; i < n; i++) {
                float lum = luma(srcR[i], srcG[i], srcB[i]);
                srcR[i] = lum * tint[0];
                srcG[i] = lum * tint[1];
                srcB[i] = lum * tint[2];
            }
        }

        // Step B: Auto-brightness gain from mean luminance
        double lumaSum = 0.0;
        for (int i = 0; i < n; i++) {
            lumaSum += luma(srcR[i], srcG[i], srcB[i]);
        }
        float meanLuma = (float) (lumaSum / Math.max(1, n));
        float gain = computeAutoGain(meanLuma, params.auto);
        float effBright = params.bright * gain;
        float effBloom = params.bloom * gain;

        // Step C: Main Gaussian approximation blur (sigma = blurPct % of image width)
        float blurSigma = params.blurPct * 0.01f * w;
        float[] baseR = srcR.clone();
        float[] baseG = srcG.clone();
        float[] baseB = srcB.clone();
        if (blurSigma > 0.05f) {
            gaussianBlurInPlace(baseR, baseG, baseB, w, h, blurSigma);
        }

        // Step D: Saturation -> multiply by effBright -> deepen shadows
        for (int i = 0; i < n; i++) {
            float r = baseR[i];
            float g = baseG[i];
            float b = baseB[i];
            float lum = luma(r, g, b);
            r = Math.max(0f, lum + (r - lum) * params.color) * effBright;
            g = Math.max(0f, lum + (g - lum) * params.color) * effBright;
            b = Math.max(0f, lum + (b - lum) * params.color) * effBright;
            float maxC = Math.max(r, Math.max(g, b));
            float shadow = mix(1f, smoothstep(0f, 0.6f, maxC), 0.45f);
            baseR[i] = clamp01(r * shadow);
            baseG[i] = clamp01(g * shadow);
            baseB[i] = clamp01(b * shadow);
        }

        // Step E: Bloom from half-blur copy -> smoothstep cutoff -> spread blur -> saturation -> effBloom -> screen blend
        if (effBloom > 0.001f) {
            float[] glowR = srcR.clone();
            float[] glowG = srcG.clone();
            float[] glowB = srcB.clone();
            float halfSigma = blurSigma * 0.5f;
            if (halfSigma > 0.05f) {
                gaussianBlurInPlace(glowR, glowG, glowB, w, h, halfSigma);
            }
            float cutLo = params.cutoff;
            float cutHi = cutLo + 0.30f;
            for (int i = 0; i < n; i++) {
                float maxC = Math.max(glowR[i], Math.max(glowG[i], glowB[i]));
                float m = smoothstep(cutLo, cutHi, maxC);
                glowR[i] *= m;
                glowG[i] *= m;
                glowB[i] *= m;
            }
            float spreadSigma = params.spreadPct * 0.01f * w;
            if (spreadSigma > 0.05f) {
                gaussianBlurInPlace(glowR, glowG, glowB, w, h, spreadSigma);
            }
            for (int i = 0; i < n; i++) {
                float r = glowR[i];
                float g = glowG[i];
                float b = glowB[i];
                float lum = luma(r, g, b);
                r = clamp01(Math.max(0f, lum + (r - lum) * params.color) * effBloom);
                g = clamp01(Math.max(0f, lum + (g - lum) * params.color) * effBloom);
                b = clamp01(Math.max(0f, lum + (b - lum) * params.color) * effBloom);
                // Screen blend on top of base
                baseR[i] = screenBlend(baseR[i], r);
                baseG[i] = screenBlend(baseG[i], g);
                baseB[i] = screenBlend(baseB[i], b);
            }
        }

        // Step F: Optional console tint blend (keeps Home > Games consoles colored by platform)
        if (params.consoleTintBlend > 0f && params.tintColor != 0) {
            float[] cTint = liftTintColor(params.tintColor, 0.72f, 0.95f);
            float blend = params.consoleTintBlend;
            for (int i = 0; i < n; i++) {
                float lum = Math.max(0.18f, luma(baseR[i], baseG[i], baseB[i]));
                float tr = clamp01(cTint[0] * lum);
                float tg = clamp01(cTint[1] * lum);
                float tb = clamp01(cTint[2] * lum);
                baseR[i] = mix(baseR[i], tr, blend);
                baseG[i] = mix(baseG[i], tg, blend);
                baseB[i] = mix(baseB[i], tb, blend);
            }
        }

        // Step G: Ordered 4x4 Bayer dithering when converting float RGB to 8-bit ARGB
        int[] out = new int[n];
        for (int y = 0; y < h; y++) {
            float[] bayerRow = BAYER_4X4[y & 3];
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int i = row + x;
                float dither = (bayerRow[x & 3] - 0.5f) / 255f;
                int ri = toByte(baseR[i] + dither);
                int gi = toByte(baseG[i] + dither);
                int bi = toByte(baseB[i] + dither);
                out[i] = 0xFF000000 | (ri << 16) | (gi << 8) | bi;
            }
        }
        return out;
    }

    /**
     * Pure JVM-testable companion pass: derives the soft pre-overlay light map for glass surfaces.
     * Downsamples the filtered backdrop (before BackdropOverlayView), blurs further by ~4% of width,
     * applies a hue-preserving peak cap (<= 0.78), and Bayer-dithers back to 8-bit ARGB.
     */
    static int[] processGlassLightPixels(int[] filteredArgb, int srcW, int srcH, int dstW, int dstH) {
        int n = dstW * dstH;
        float[] r = new float[n];
        float[] g = new float[n];
        float[] b = new float[n];
        for (int y = 0; y < dstH; y++) {
            int sy0 = (y * srcH) / dstH;
            int sy1 = Math.max(sy0 + 1, ((y + 1) * srcH) / dstH);
            sy1 = Math.min(srcH, sy1);
            for (int x = 0; x < dstW; x++) {
                int sx0 = (x * srcW) / dstW;
                int sx1 = Math.max(sx0 + 1, ((x + 1) * srcW) / dstW);
                sx1 = Math.min(srcW, sx1);
                float sr = 0f, sg = 0f, sb = 0f;
                int count = 0;
                for (int sy = sy0; sy < sy1; sy++) {
                    int row = sy * srcW;
                    for (int sx = sx0; sx < sx1; sx++) {
                        int c = filteredArgb[row + sx];
                        sr += ((c >> 16) & 0xFF) / 255f;
                        sg += ((c >> 8) & 0xFF) / 255f;
                        sb += (c & 0xFF) / 255f;
                        count++;
                    }
                }
                int idx = y * dstW + x;
                float inv = 1f / Math.max(1, count);
                r[idx] = sr * inv;
                g[idx] = sg * inv;
                b[idx] = sb * inv;
            }
        }

        float sigma = LIGHT_BLUR_PCT * 0.01f * dstW;
        if (sigma > 0.05f) {
            gaussianBlurInPlace(r, g, b, dstW, dstH, sigma);
        }

        int[] out = new int[n];
        float cap = GlassContrastMath.GLASS_LIGHT_PEAK_CAP;
        for (int y = 0; y < dstH; y++) {
            float[] bayerRow = BAYER_4X4[y & 3];
            int row = y * dstW;
            for (int x = 0; x < dstW; x++) {
                int i = row + x;
                // Gentle lift for rich glossy glass lighting, then hue-preserving peak cap
                float rr = r[i] * 1.22f;
                float gg = g[i] * 1.22f;
                float bb = b[i] * 1.22f;
                float maxC = Math.max(rr, Math.max(gg, bb));
                if (maxC > cap) {
                    float scale = cap / maxC;
                    rr *= scale;
                    gg *= scale;
                    bb *= scale;
                }
                float dither = (bayerRow[x & 3] - 0.5f) / 255f;
                out[i] = 0xFF000000
                        | (toByte(rr + dither) << 16)
                        | (toByte(gg + dither) << 8)
                        | toByte(bb + dither);
            }
        }
        return out;
    }

    /** Computes gain = mix(1, clamp(0.2 / meanLuma, 0.35, 1.8), auto). */
    public static float computeAutoGain(float meanLuma, float auto) {
        float safeLuma = Math.max(meanLuma, 0.001f);
        float target = clamp(0.2f / safeLuma, 0.35f, 1.8f);
        return mix(1f, target, clamp01(auto));
    }

    /** Preserves hue from a dark ARGB tint color while lifting saturation and value so it reads clearly. */
    public static float[] liftTintColor(int argb, float targetSaturation, float targetValue) {
        float r = ((argb >> 16) & 0xFF) / 255f;
        float g = ((argb >> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float maxC = Math.max(r, Math.max(g, b));
        float minC = Math.min(r, Math.min(g, b));
        float delta = maxC - minC;
        if (delta < 0.001f) {
            return new float[]{targetValue, targetValue, targetValue};
        }
        // Normalize hue direction to [0..1]
        float nr = (r - minC) / delta;
        float ng = (g - minC) / delta;
        float nb = (b - minC) / delta;
        // Blend white -> pure hue according to targetSaturation, then scale by targetValue
        float sr = mix(1f, nr, clamp01(targetSaturation)) * targetValue;
        float sg = mix(1f, ng, clamp01(targetSaturation)) * targetValue;
        float sb = mix(1f, nb, clamp01(targetSaturation)) * targetValue;
        return new float[]{clamp01(sr), clamp01(sg), clamp01(sb)};
    }

    /**
     * O(N) 3-pass separable box blur approximating a Gaussian of the given sigma
     * via the exact variance-matching formula wIdeal = sqrt(12 * sigma^2 / 3 + 1).
     */
    private static void gaussianBlurInPlace(float[] r, float[] g, float[] b, int w, int h, float sigma) {
        int[] radii = boxRadiiForGaussian(sigma);
        int n = w * h;
        float[] tr = new float[n];
        float[] tg = new float[n];
        float[] tb = new float[n];
        for (int pass = 0; pass < 3; pass++) {
            int rad = radii[pass];
            if (rad <= 0) continue;
            boxBlurH(r, g, b, tr, tg, tb, w, h, rad);
            boxBlurV(tr, tg, tb, r, g, b, w, h, rad);
        }
    }

    private static int[] boxRadiiForGaussian(float sigma) {
        double wIdeal = Math.sqrt((12.0 * sigma * sigma / 3.0) + 1.0);
        int wl = (int) Math.floor(wIdeal);
        if ((wl & 1) == 0) wl--;
        wl = Math.max(1, wl);
        int wu = wl + 2;
        double mIdeal = (12.0 * sigma * sigma - 3.0 * wl * wl - 12.0 * wl - 9.0) / (-4.0 * wl - 4.0);
        int m = (int) Math.round(mIdeal);
        int[] radii = new int[3];
        for (int i = 0; i < 3; i++) {
            int boxW = (i < m ? wl : wu);
            radii[i] = Math.max(0, (boxW - 1) / 2);
        }
        return radii;
    }

    private static void boxBlurH(float[] sr, float[] sg, float[] sb, float[] dr, float[] dg, float[] db, int w, int h, int rad) {
        float inv = 1f / (2 * rad + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            float sumR = 0f, sumG = 0f, sumB = 0f;
            for (int i = -rad; i <= rad; i++) {
                int idx = row + clampInt(i, 0, w - 1);
                sumR += sr[idx];
                sumG += sg[idx];
                sumB += sb[idx];
            }
            for (int x = 0; x < w; x++) {
                int dst = row + x;
                dr[dst] = sumR * inv;
                dg[dst] = sumG * inv;
                db[dst] = sumB * inv;
                int addIdx = row + clampInt(x + rad + 1, 0, w - 1);
                int subIdx = row + clampInt(x - rad, 0, w - 1);
                sumR += sr[addIdx] - sr[subIdx];
                sumG += sg[addIdx] - sg[subIdx];
                sumB += sb[addIdx] - sb[subIdx];
            }
        }
    }

    private static void boxBlurV(float[] sr, float[] sg, float[] sb, float[] dr, float[] dg, float[] db, int w, int h, int rad) {
        float inv = 1f / (2 * rad + 1);
        for (int x = 0; x < w; x++) {
            float sumR = 0f, sumG = 0f, sumB = 0f;
            for (int i = -rad; i <= rad; i++) {
                int idx = clampInt(i, 0, h - 1) * w + x;
                sumR += sr[idx];
                sumG += sg[idx];
                sumB += sb[idx];
            }
            for (int y = 0; y < h; y++) {
                int dst = y * w + x;
                dr[dst] = sumR * inv;
                dg[dst] = sumG * inv;
                db[dst] = sumB * inv;
                int addIdx = clampInt(y + rad + 1, 0, h - 1) * w + x;
                int subIdx = clampInt(y - rad, 0, h - 1) * w + x;
                sumR += sr[addIdx] - sr[subIdx];
                sumG += sg[addIdx] - sg[subIdx];
                sumB += sb[addIdx] - sb[subIdx];
            }
        }
    }

    static float screenBlend(float base, float glow) {
        return 1f - (1f - clamp01(base)) * (1f - clamp01(glow));
    }

    static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1f : 0f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    static float luma(float r, float g, float b) {
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static float clamp01(float v) {
        return clamp(v, 0f, 1f);
    }

    private static int clampInt(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private static int toByte(float v) {
        return clampInt(Math.round(v * 255f), 0, 255);
    }
}
