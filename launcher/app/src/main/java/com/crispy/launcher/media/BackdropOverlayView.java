package com.crispy.launcher.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.util.LruCache;
import android.view.View;

/**
 * Procedural atmospheric dark overlay (#04070D) replacing static crispy_backdrop_scrim:
 *   alpha = 1 - (1 - e) * (1 - k) * (1 - t)
 * Cached once per (profile, edge/clear/bars/title), dithered to 8-bit alpha, and overlaid
 * with subtle screen-resolution static monochrome grain to eliminate 8-bit gradient banding.
 */
public final class BackdropOverlayView extends View {

    public enum Profile {
        LIBRARY(
                0.5f, 0.44f, 1.84f, 2.0f,
                0.04f, 0.20f, 0.52f, 0.74f,
                0.5f, 0.345f, 0.24f, 0.13f
        ),
        HOME(
                0.5f, 0.42f, 1.84f, 2.0f,
                0.04f, 0.18f, 0.48f, 0.70f,
                0.5f, 0.32f, 0.27f, 0.16f
        ),
        DETAILS(
                0.34f, 0.48f, 1.70f, 2.0f,
                0.04f, 0.16f, 0.72f, 0.88f,
                0.68f, 0.44f, 0.30f, 0.24f
        );

        public final float edgeCx, edgeCy, edgeSx, edgeSy;
        public final float topStart, topEnd, botStart, botEnd;
        public final float titleCx, titleCy, titleRx, titleRy;

        Profile(
                float edgeCx, float edgeCy, float edgeSx, float edgeSy,
                float topStart, float topEnd, float botStart, float botEnd,
                float titleCx, float titleCy, float titleRx, float titleRy
        ) {
            this.edgeCx = edgeCx;
            this.edgeCy = edgeCy;
            this.edgeSx = edgeSx;
            this.edgeSy = edgeSy;
            this.topStart = topStart;
            this.topEnd = topEnd;
            this.botStart = botStart;
            this.botEnd = botEnd;
            this.titleCx = titleCx;
            this.titleCy = titleCy;
            this.titleRx = titleRx;
            this.titleRy = titleRy;
        }
    }

    private static final int OVERLAY_RGB = 0x04070D;
    private static final int MASK_W = 480;
    private static final int MASK_H = 270;
    private static final int GRAIN_SIZE = 128;
    private static final int GRAIN_ALPHA = 7; // subtle 1:1 static grain to mask banding

    private static final float[][] BAYER_4X4 = {
            {0f / 16f, 8f / 16f, 2f / 16f, 10f / 16f},
            {12f / 16f, 4f / 16f, 14f / 16f, 6f / 16f},
            {3f / 16f, 11f / 16f, 1f / 16f, 9f / 16f},
            {15f / 16f, 7f / 16f, 13f / 16f, 5f / 16f}
    };

    private static final LruCache<String, Bitmap> MASK_CACHE = new LruCache<String, Bitmap>(6 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private static BitmapShader grainShader;

    private final Paint maskPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint grainPaint = new Paint();
    private final Rect dstRect = new Rect();

    private Profile activeProfile = Profile.LIBRARY;
    private String activeKey = "";
    private Bitmap activeMask;

    public BackdropOverlayView(Context context) {
        super(context);
        init();
    }

    public BackdropOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BackdropOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        ensureGrainShader();
        grainPaint.setShader(grainShader);
        grainPaint.setAlpha(GRAIN_ALPHA);
        configure(Profile.LIBRARY, BackdropParams.fromLook(BackdropLook.CINEMATIC, 0, 0f));
    }

    public void configure(Profile profile, BackdropParams params) {
        Profile safeProfile = profile != null ? profile : Profile.LIBRARY;
        BackdropParams safeParams = params != null
                ? params
                : BackdropParams.fromLook(BackdropLook.CINEMATIC, 0, 0f);
        String key = safeProfile.name() + "|" + safeParams.overlayCacheKey();
        if (key.equals(activeKey) && activeMask != null && !activeMask.isRecycled()) {
            return;
        }
        activeProfile = safeProfile;
        activeKey = key;
        activeMask = getOrCreateMask(safeProfile, safeParams, key);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        dstRect.set(0, 0, w, h);
        if (activeMask != null && !activeMask.isRecycled()) {
            canvas.drawBitmap(activeMask, null, dstRect, maskPaint);
        }
        // Static grain drawn at native screen pixel resolution (1:1 tile)
        if (grainShader != null) {
            canvas.drawRect(0f, 0f, w, h, grainPaint);
        }
    }

    /** Pure JVM-testable overlay alpha formula: 1 - (1 - e) * (1 - k) * (1 - t). */
    public static float computeAlpha(
            Profile p,
            float x,
            float y,
            float edge,
            float clear,
            float bars,
            float title
    ) {
        float dxEdge = (x - p.edgeCx) * p.edgeSx;
        float dyEdge = (y - p.edgeCy) * p.edgeSy;
        float dist = (float) Math.hypot(dxEdge, dyEdge);
        float e = clamp01(edge) * smoothstep(clear * 0.45f, clear * 1.25f, dist);

        float topBar = 1f - smoothstep(p.topStart, p.topEnd, y);
        float botBar = smoothstep(p.botStart, p.botEnd, y);
        float k = clamp01(bars) * Math.max(topBar, botBar);

        float dxTitle = (x - p.titleCx) / p.titleRx;
        float dyTitle = (y - p.titleCy) / p.titleRy;
        float t = clamp01(title) * (float) Math.exp(-(dxTitle * dxTitle + dyTitle * dyTitle));

        return clamp01(1f - (1f - e) * (1f - k) * (1f - t));
    }

    private static Bitmap getOrCreateMask(Profile profile, BackdropParams params, String key) {
        Bitmap cached = MASK_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        int[] pixels = new int[MASK_W * MASK_H];
        float invW = 1f / (MASK_W - 1);
        float invH = 1f / (MASK_H - 1);
        for (int y = 0; y < MASK_H; y++) {
            float ny = y * invH;
            float[] bayerRow = BAYER_4X4[y & 3];
            int row = y * MASK_W;
            for (int x = 0; x < MASK_W; x++) {
                float nx = x * invW;
                float a = computeAlpha(profile, nx, ny, params.edge, params.clear, params.bars, params.title);
                float dither = (bayerRow[x & 3] - 0.5f) / 255f;
                int ai = Math.max(0, Math.min(255, Math.round((a + dither) * 255f)));
                pixels[row + x] = (ai << 24) | OVERLAY_RGB;
            }
        }
        Bitmap mask = Bitmap.createBitmap(MASK_W, MASK_H, Bitmap.Config.ARGB_8888);
        mask.setPixels(pixels, 0, MASK_W, 0, 0, MASK_W, MASK_H);
        MASK_CACHE.put(key, mask);
        return mask;
    }

    private static synchronized void ensureGrainShader() {
        if (grainShader != null) return;
        int[] pix = new int[GRAIN_SIZE * GRAIN_SIZE];
        int seed = 0x5A3C9E17;
        for (int i = 0; i < pix.length; i++) {
            // Deterministic xorshift32 monochrome noise
            seed ^= seed << 13;
            seed ^= seed >>> 17;
            seed ^= seed << 5;
            int v = seed & 0xFF;
            pix[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        Bitmap grain = Bitmap.createBitmap(GRAIN_SIZE, GRAIN_SIZE, Bitmap.Config.ARGB_8888);
        grain.setPixels(pix, 0, GRAIN_SIZE, 0, 0, GRAIN_SIZE, GRAIN_SIZE);
        grainShader = new BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1f : 0f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
