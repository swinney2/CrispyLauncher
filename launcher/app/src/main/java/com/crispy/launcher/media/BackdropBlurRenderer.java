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

import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Renders finished full-screen backdrop pictures off the UI thread:
 * - Downsamples cropped 16:9 art to 320x180.
 * - Latest-only coalescing queue skips stale slider requests when holding Left/Right.
 * - Cache-hit and render callbacks both post via MAIN (never synchronous recursion).
 * - Pipeline (0..1 float RGB):
 *   1. Grayscale detection & lifted platform tinting (Game Boy art).
 *   2. Auto-brightness gain from mean luminance.
 *   3. Gaussian blur -> saturation -> brightness -> shadow deepen.
 *   4. Bloom from half-blur copy -> smoothstep cutoff -> spread blur -> saturation -> bloom -> screen blend.
 *   5. Optional console tint blend (Home > Games console tiles).
 *   6. BackdropComposer: enlarge, dark overlay, noise, and the only rounding to 8 bits.
 */
public final class BackdropBlurRenderer {

    public interface Callback {
        void onReady(String key, Bitmap blurred);
    }

    private static final class RenderRequest {
        final long token;
        final String key;
        final String filterKey;
        final Bitmap source;
        final BackdropParams params;
        final BackdropOverlay.Profile profile;
        final int width;
        final int height;
        final Callback callback;

        RenderRequest(long token, String key, String filterKey, Bitmap source, BackdropParams params,
                      BackdropOverlay.Profile profile, int width, int height, Callback callback) {
            this.token = token;
            this.key = key;
            this.filterKey = filterKey;
            this.source = source;
            this.params = params;
            this.profile = profile;
            this.width = width;
            this.height = height;
            this.callback = callback;
        }
    }

    private static final String TAG = "Crispy.Backdrop";
    private static final int SAMPLE_W = 320;
    private static final int SAMPLE_H = 180;
    private static final float GRAYSCALE_CHROMA_THRESHOLD = 0.06f;

    /** Rows composed at a time, so a render needs no full-screen array. */
    private static final int STRIP_ROWS = 60;

    /** Finished full-screen pictures. They are large (8 MB at 1080p), so only the latest few stay. */
    private static final int FINISHED_COUNT = 3;
    /** Small filtered pictures, from which a finished one is quick to remake. */
    private static final int FILTERED_COUNT = 12;

    private static final class AndroidState {
        static final Handler MAIN = new Handler(Looper.getMainLooper());
        static final LruCache<String, Bitmap> FINISHED = new LruCache<>(FINISHED_COUNT);
        static final LruCache<String, BackdropComposer.Image> FILTERED = new LruCache<>(FILTERED_COUNT);
        /** Worker thread only. */
        static String maskKey = "";
        static float[] mask;
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CrispyBackdrop");
        return t;
    });
    /** Leaves one of the TV's four cores free for the interface. */
    private static final int COMPOSER_THREADS = 3;
    private static final ExecutorService COMPOSERS = Executors.newFixedThreadPool(COMPOSER_THREADS,
            r -> new Thread(r, "CrispyBackdropRows"));
    private static final Object LOCK = new Object();
    private static final AtomicLong SEQ = new AtomicLong(0L);
    private static final AtomicBoolean WORKER_RUNNING = new AtomicBoolean(false);
    private static RenderRequest pendingRequest = null;

    private BackdropBlurRenderer() {}

    /** Identifies a finished picture; a null source means the plain params.tintColor. */
    public static String cacheKey(String uri, Bitmap source, BackdropParams params, BackdropOverlay.Profile profile) {
        return filterKey(uri, source, params) + "|" + maskKey(params, profile);
    }

    private static String filterKey(String uri, Bitmap source, BackdropParams params) {
        if (source == null) return "plain" + Integer.toHexString(params.tintColor);
        String id = uri != null ? uri : String.valueOf(System.identityHashCode(source));
        return id + "|" + params.filterCacheKey();
    }

    private static String maskKey(BackdropParams params, BackdropOverlay.Profile profile) {
        return profile.name() + "|" + params.overlayCacheKey();
    }

    /** Renders width x height pixels from the artwork, or from params.tintColor when source is null. */
    public static void render(String uri, Bitmap source, BackdropParams params, BackdropOverlay.Profile profile,
                              int width, int height, Callback callback) {
        final String key = cacheKey(uri, source, params, profile);
        final long token = SEQ.incrementAndGet();
        final RenderRequest request = new RenderRequest(token, key, filterKey(uri, source, params), source, params,
                profile, width, height, callback);

        Bitmap cached = AndroidState.FINISHED.get(key);
        synchronized (LOCK) {
            pendingRequest = cached == null ? request : null;
        }
        if (cached != null) deliver(request, cached);
        else scheduleWorker();
    }

    private static void deliver(RenderRequest request, Bitmap picture) {
        AndroidState.MAIN.post(() -> {
            if (request.token == SEQ.get()) request.callback.onReady(request.key, picture);
        });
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
                    if (req.source != null && req.source.isRecycled()) continue;

                    long startMs = SystemClock.elapsedRealtime();
                    BackdropComposer.Image image = filteredImage(req);
                    long filteredMs = SystemClock.elapsedRealtime();
                    if (req.token != SEQ.get()) continue;
                    Bitmap picture = compose(req, image);
                    Log.d(TAG, "Rendered " + req.key + " in " + (filteredMs - startMs) + "ms filter + "
                            + (SystemClock.elapsedRealtime() - filteredMs) + "ms full size");

                    AndroidState.FINISHED.put(req.key, picture);
                    deliver(req, picture);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Backdrop render failed", t);
                WORKER_RUNNING.set(false);
            } finally {
                // Handle race where a new request arrived right as we exited the loop
                boolean more;
                synchronized (LOCK) {
                    more = pendingRequest != null;
                }
                if (more) scheduleWorker();
            }
        });
    }

    private static BackdropComposer.Image filteredImage(RenderRequest req) {
        if (req.source == null) return BackdropComposer.Image.solid(req.params.tintColor);
        BackdropComposer.Image cached = AndroidState.FILTERED.get(req.filterKey);
        if (cached != null) return cached;

        BackdropCrop crop = new BackdropCrop(req.source.getWidth(), req.source.getHeight());
        Rect src = new Rect(crop.left, crop.top, crop.left + crop.width, crop.top + crop.height);
        Bitmap small = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888);
        new Canvas(small).drawBitmap(req.source, src, new Rect(0, 0, SAMPLE_W, SAMPLE_H),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] pixels = new int[SAMPLE_W * SAMPLE_H];
        small.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H);
        small.recycle();

        BackdropComposer.Image image = new BackdropComposer.Image(SAMPLE_W, SAMPLE_H,
                processPixels(pixels, SAMPLE_W, SAMPLE_H, req.params));
        AndroidState.FILTERED.put(req.filterKey, image);
        return image;
    }

    private static Bitmap compose(RenderRequest req, BackdropComposer.Image image) throws Exception {
        String maskKey = maskKey(req.params, req.profile);
        if (!maskKey.equals(AndroidState.maskKey)) {
            AndroidState.mask = BackdropOverlay.mask(req.profile, req.params);
            AndroidState.maskKey = maskKey;
        }
        final float[] mask = AndroidState.mask;
        final Bitmap picture = Bitmap.createBitmap(req.width, req.height, Bitmap.Config.ARGB_8888);
        final AtomicInteger nextTop = new AtomicInteger(0);
        Callable<Void> strips = () -> {
            int[] strip = new int[req.width * STRIP_ROWS];
            int top;
            while ((top = nextTop.getAndAdd(STRIP_ROWS)) < req.height) {
                int rows = Math.min(STRIP_ROWS, req.height - top);
                BackdropComposer.composeRows(image, mask, BackdropOverlay.MASK_W, BackdropOverlay.MASK_H,
                        req.width, req.height, top, top + rows, strip);
                synchronized (picture) {
                    picture.setPixels(strip, 0, req.width, 0, top, req.width, rows);
                }
            }
            return null;
        };
        for (Future<Void> done : COMPOSERS.invokeAll(Collections.nCopies(COMPOSER_THREADS, strips))) {
            done.get();
        }
        // Upload to the GPU here, so the first frame that shows it does not wait for 8 MB.
        Bitmap onGpu = picture.copy(Bitmap.Config.HARDWARE, false);
        if (onGpu == null) return picture;
        picture.recycle();
        return onGpu;
    }

    /**
     * Pure JVM-testable atmospheric backdrop filter pipeline.
     * Returns 0..1 float red, green, and blue planes.
     */
    static float[][] processPixels(int[] argb, int w, int h, BackdropParams params) {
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

        return new float[][]{baseR, baseG, baseB};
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
}
