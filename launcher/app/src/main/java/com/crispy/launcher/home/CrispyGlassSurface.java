package com.crispy.launcher.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;

import com.crispy.launcher.media.GlassContrastMath;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

/**
 * Shared dark, glossy OLED-glass material renderer for every card, button, pill,
 * header button, menu row, panel, and overlay in CrispyLauncher.
 *
 * Layer order (bottom -> top), zero allocations inside draw():
 *   a. Cached soft drop shadow (25% black, 24dp blur, +5dp Y, 36dp pad)
 *   b. Screen-aligned pre-overlay blurred backdrop light (or fallback tint color)
 *   c. Deep obsidian tint scaled by Surface opacity + WCAG >= 4.5:1 contrast guard
 *   d. Optional console radial glow centered behind icon (console cards only)
 *   e. Optional facing-edge neighbor console glow tint (carousel glass cards only)
 *   f. Subtle upper-left diagonal glossy reflection streak (~10% white peak, fades before edges & text)
 *   g. Carousel glass cards only: cached 9-slice ~12dp soft-edge alpha mask (no hard cutoff)
 *   h. Focused surface only: crisp 2dp opaque white outline (no border on unfocused surfaces)
 */
public final class CrispyGlassSurface {

    public static final float SHADOW_BLUR_DP = 24f;
    public static final float SHADOW_OFFSET_Y_DP = 5f;
    public static final float SHADOW_PAD_DP = 36f;
    public static final float SOFT_EDGE_FEATHER_DP = 12f;
    private static final int SHADOW_COLOR = 0x40000000; // 25% black

    private static final int CHARCOAL_ARGB = 0xFF000000 | GlassContrastMath.CHARCOAL_RGB;
    private static final int MATTE_ARGB = 0xFF000000 | GlassContrastMath.MATTE_RGB;

    /** Caller-owned scratch buffers & paints so draw() / onDraw() allocates zero objects. */
    public static final class GlassScratch {
        public final Path clipPath = new Path();
        public final Rect srcRect = new Rect();
        public final RectF dstRect = new RectF();
        public final RectF insetRect = new RectF();
        public final RectF shadowDst = new RectF();
        public final Rect src9 = new Rect();
        public final RectF dst9 = new RectF();
        public final Matrix matrix = new Matrix();
        public final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GlassScratch() {
            fillPaint.setStyle(Paint.Style.FILL);
            maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            focusPaint.setStyle(Paint.Style.STROKE);
            focusPaint.setColor(0xFFFFFFFF);
        }
    }

    private static final class ShadowAsset {
        final Bitmap bitmap;
        final float padPx;
        final float radiusPx;
        final int cornerSlicePx;

        ShadowAsset(Bitmap bitmap, float padPx, float radiusPx, int cornerSlicePx) {
            this.bitmap = bitmap;
            this.padPx = padPx;
            this.radiusPx = radiusPx;
            this.cornerSlicePx = cornerSlicePx;
        }
    }

    private static final class MaskAsset {
        final Bitmap bitmap;
        final int cornerSlicePx;

        MaskAsset(Bitmap bitmap, int cornerSlicePx) {
            this.bitmap = bitmap;
            this.cornerSlicePx = cornerSlicePx;
        }
    }

    private static final Object CACHE_LOCK = new Object();
    private static float cachedDensity = -1f;
    private static final SparseArray<ShadowAsset> SHADOW_CACHE = new SparseArray<>();
    private static final SparseArray<MaskAsset> SOFT_MASK_CACHE = new SparseArray<>();
    private static ShadowAsset circleShadowAsset;
    private static Bitmap radialGlowBitmap;
    private static Bitmap glossStreakBitmap;
    private static Bitmap leftEdgeGlowBitmap;
    private static Bitmap rightEdgeGlowBitmap;
    private static final SparseArray<PorterDuffColorFilter> GLOW_FILTERS = new SparseArray<>();

    private CrispyGlassSurface() {}

    /** Legacy helper kept for tests and fallback tint lookups. */
    public static int computeFillColor(boolean frostedEnabled, int surfaceOpacityPct) {
        GlassContrastMath.Tuning t = GlassContrastMath.computeSurfaceTuning(
                frostedEnabled, surfaceOpacityPct, false, 0, 0f);
        int alpha = Math.round(t.charcoalAlpha * 255f);
        int rgb = frostedEnabled ? GlassContrastMath.CHARCOAL_RGB : GlassContrastMath.MATTE_RGB;
        return (alpha << 24) | rgb;
    }

    private static void ensureSharedAssets(float dp) {
        synchronized (CACHE_LOCK) {
            if (Math.abs(cachedDensity - dp) > 0.01f) {
                cachedDensity = dp;
                SHADOW_CACHE.clear();
                SOFT_MASK_CACHE.clear();
                circleShadowAsset = null;
            }
            if (radialGlowBitmap == null) {
                radialGlowBitmap = buildRadialGlowBitmap(128);
            }
            if (glossStreakBitmap == null) {
                glossStreakBitmap = buildGlossStreakBitmap(128, 96);
            }
            if (leftEdgeGlowBitmap == null) {
                leftEdgeGlowBitmap = buildEdgeGlowBitmap(96, 96, true);
            }
            if (rightEdgeGlowBitmap == null) {
                rightEdgeGlowBitmap = buildEdgeGlowBitmap(96, 96, false);
            }
        }
    }

    private static Bitmap buildRadialGlowBitmap(int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] px = new int[size * size];
        float half = (size - 1) * 0.5f;
        for (int y = 0; y < size; y++) {
            float dy = (y - half) / half;
            for (int x = 0; x < size; x++) {
                float dx = (x - half) / half;
                float r = (float) Math.sqrt(dx * dx + dy * dy);
                float t = 1f - Math.max(0f, Math.min(1f, r / 0.96f));
                float alpha = t * t * (3f - 2f * t);
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
                px[y * size + x] = (a << 24) | 0x00FFFFFF;
            }
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size);
        return bmp;
    }

    /**
     * One soft diagonal glossy reflection streak from the upper-left angled down-right.
     * Smooth Gaussian profile fading to 0 well before all 4 edges and above the label zone.
     */
    private static Bitmap buildGlossStreakBitmap(int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        int[] px = new int[w * h];
        // Center in upper-left quadrant, angled ~-30 deg from horizontal
        float cx = 0.28f;
        float cy = 0.22f;
        float cos = (float) Math.cos(Math.toRadians(28.0));
        float sin = (float) Math.sin(Math.toRadians(28.0));
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5f) / h;
            // Fade out cleanly before the bottom text region
            float vMask = 1f - smoothstep(0.42f, 0.72f, v);
            float topEdge = smoothstep(0.0f, 0.08f, v);
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5f) / w;
                float edgeMask = smoothstep(0.0f, 0.10f, u) * (1f - smoothstep(0.76f, 0.98f, u));
                float dx = u - cx;
                float dy = (v - cy) * 1.15f;
                float along = dx * cos + dy * sin;
                float perp = -dx * sin + dy * cos;
                float g = (float) Math.exp(-(along * along) / (2f * 0.28f * 0.28f)
                        - (perp * perp) / (2f * 0.11f * 0.11f));
                float alpha = g * vMask * topEdge * edgeMask;
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
                px[y * w + x] = (a << 24) | 0x00FFFFFF;
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h);
        return bmp;
    }

    /** Soft directional glow hugging the left or right facing edge of a neighbor card. */
    private static Bitmap buildEdgeGlowBitmap(int w, int h, boolean leftEdge) {
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++) {
            float v = (y + 0.5f) / h;
            // Vertically feathered so top/bottom corners stay soft
            float dy = (v - 0.45f) / 0.50f;
            float vFalloff = (float) Math.exp(-dy * dy * 1.9f);
            for (int x = 0; x < w; x++) {
                float u = (x + 0.5f) / w;
                float dist = leftEdge ? u : (1f - u);
                float hFalloff = 1f - smoothstep(0.0f, 0.58f, dist);
                hFalloff *= hFalloff;
                float alpha = hFalloff * vFalloff;
                int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
                px[y * w + x] = (a << 24) | 0x00FFFFFF;
            }
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h);
        return bmp;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - edge0) / Math.max(0.0001f, edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private static PorterDuffColorFilter getGlowFilter(int color) {
        int key = 0xFF000000 | (color & 0x00FFFFFF);
        synchronized (CACHE_LOCK) {
            PorterDuffColorFilter cf = GLOW_FILTERS.get(key);
            if (cf == null) {
                cf = new PorterDuffColorFilter(key, PorterDuff.Mode.SRC_IN);
                GLOW_FILTERS.put(key, cf);
            }
            return cf;
        }
    }

    private static ShadowAsset getRoundedShadow(float radiusDp, float dp) {
        ensureSharedAssets(dp);
        int bucket = Math.round(Math.max(0f, Math.min(40f, radiusDp)));
        synchronized (CACHE_LOCK) {
            ShadowAsset existing = SHADOW_CACHE.get(bucket);
            if (existing != null && !existing.bitmap.isRecycled()) return existing;
            float padPx = Math.round(SHADOW_PAD_DP * dp);
            float blurPx = Math.max(2f, SHADOW_BLUR_DP * dp);
            float rPx = bucket * dp;
            int slice = Math.max(1, (int) Math.ceil(padPx + rPx));
            int size = slice * 2 + 8;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(SHADOW_COLOR);
            p.setMaskFilter(new BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL));
            c.drawRoundRect(padPx, padPx, size - padPx, size - padPx, rPx, rPx, p);
            ShadowAsset asset = new ShadowAsset(bmp, padPx, rPx, slice);
            SHADOW_CACHE.put(bucket, asset);
            return asset;
        }
    }

    private static ShadowAsset getCircleShadow(float dp) {
        ensureSharedAssets(dp);
        synchronized (CACHE_LOCK) {
            if (circleShadowAsset != null && !circleShadowAsset.bitmap.isRecycled()) {
                return circleShadowAsset;
            }
            float padPx = Math.round(SHADOW_PAD_DP * dp);
            float blurPx = Math.max(2f, SHADOW_BLUR_DP * dp);
            float innerR = Math.round(20f * dp);
            int size = (int) Math.ceil((innerR + padPx) * 2f);
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(SHADOW_COLOR);
            p.setMaskFilter(new BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL));
            float center = size * 0.5f;
            c.drawCircle(center, center, innerR, p);
            circleShadowAsset = new ShadowAsset(bmp, padPx, innerR, 0);
            return circleShadowAsset;
        }
    }

    /**
     * Cached 9-slice rounded-rect alpha mask that stays opaque inside and feathers smoothly
     * to 0 over the outer ~12dp so carousel glass cards float with zero hard cutoff.
     */
    private static MaskAsset getSoftEdgeMask(float radiusDp, float dp) {
        ensureSharedAssets(dp);
        int bucket = Math.round(Math.max(0f, Math.min(40f, radiusDp)));
        synchronized (CACHE_LOCK) {
            MaskAsset existing = SOFT_MASK_CACHE.get(bucket);
            if (existing != null && !existing.bitmap.isRecycled()) return existing;
            float featherPx = Math.max(2f, SOFT_EDGE_FEATHER_DP * dp);
            float rPx = bucket * dp;
            int slice = Math.max(2, (int) Math.ceil(rPx + featherPx + 2f));
            int size = slice * 2 + 8;
            int[] px = new int[size * size];
            float half = size * 0.5f;
            float bx = half - rPx;
            float by = half - rPx;
            for (int y = 0; y < size; y++) {
                float qy = Math.abs((y + 0.5f) - half) - by;
                for (int x = 0; x < size; x++) {
                    float qx = Math.abs((x + 0.5f) - half) - bx;
                    float ox = Math.max(qx, 0f);
                    float oy = Math.max(qy, 0f);
                    float outside = (float) Math.sqrt(ox * ox + oy * oy);
                    float inside = Math.min(Math.max(qx, qy), 0f);
                    float sd = outside + inside - rPx; // negative inside, 0 on border
                    float t = Math.max(0f, Math.min(1f, -sd / featherPx));
                    float alpha = t * t * (3f - 2f * t);
                    int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
                    px[y * size + x] = (a << 24) | 0x00FFFFFF;
                }
            }
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            bmp.setPixels(px, 0, size, 0, 0, size, size);
            MaskAsset asset = new MaskAsset(bmp, slice);
            SOFT_MASK_CACHE.put(bucket, asset);
            return asset;
        }
    }

    /** Draw ONLY the cached soft drop shadow for sharp artwork cards (no glass over art). */
    public static void drawShadowOnly(
            Canvas canvas,
            RectF rect,
            float cornerRadiusPx,
            float dp,
            float alpha,
            boolean oval,
            GlassScratch s
    ) {
        if (alpha <= 0.01f || rect.width() <= 1f || rect.height() <= 1f) return;
        float radiusDp = oval ? 0f : (cornerRadiusPx / Math.max(0.5f, dp));
        ShadowAsset asset = oval ? getCircleShadow(dp) : getRoundedShadow(radiusDp, dp);
        float offsetY = SHADOW_OFFSET_Y_DP * dp;
        float padScale = oval ? (rect.width() / Math.max(1f, asset.radiusPx * 2f)) : 1f;
        float pad = asset.padPx * padScale;

        s.shadowDst.set(rect.left - pad, rect.top - pad + offsetY,
                rect.right + pad, rect.bottom + pad + offsetY);
        s.shadowPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alpha))));

        if (oval) {
            s.src9.set(0, 0, asset.bitmap.getWidth(), asset.bitmap.getHeight());
            canvas.drawBitmap(asset.bitmap, s.src9, s.shadowDst, s.shadowPaint);
        } else {
            drawNineSliceBitmap(canvas, asset.bitmap, asset.cornerSlicePx, s.shadowDst, s.shadowPaint, s);
        }
    }

    /** Draw a soft wide ambient halo behind a console card (called before all cards so it spills past edges). */
    public static void drawConsoleSpillGlow(
            Canvas canvas,
            float centerX,
            float centerY,
            float width,
            float height,
            float dp,
            int glowColor,
            float alpha,
            GlassScratch s
    ) {
        if (glowColor == 0 || alpha <= 0.005f || width <= 1f || height <= 1f) return;
        ensureSharedAssets(dp);
        if (radialGlowBitmap == null) return;
        float hw = width * 0.5f;
        float hh = height * 0.5f;
        s.dstRect.set(centerX - hw, centerY - hh, centerX + hw, centerY + hh);
        s.srcRect.set(0, 0, radialGlowBitmap.getWidth(), radialGlowBitmap.getHeight());
        s.glowPaint.setColorFilter(getGlowFilter(glowColor));
        s.glowPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alpha))));
        canvas.drawBitmap(radialGlowBitmap, s.srcRect, s.dstRect, s.glowPaint);
    }

    private static void drawNineSliceBitmap(
            Canvas canvas,
            Bitmap bmp,
            int cs,
            RectF dst,
            Paint paint,
            GlassScratch s
    ) {
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        float dc = Math.min(cs, Math.min(dst.width() * 0.5f, dst.height() * 0.5f));

        int[] sx = {0, cs, bw - cs, bw};
        int[] sy = {0, cs, bh - cs, bh};
        float[] dx = {dst.left, dst.left + dc, dst.right - dc, dst.right};
        float[] dy = {dst.top, dst.top + dc, dst.bottom - dc, dst.bottom};

        for (int row = 0; row < 3; row++) {
            if (dy[row + 1] <= dy[row] + 0.01f) continue;
            for (int col = 0; col < 3; col++) {
                if (dx[col + 1] <= dx[col] + 0.01f) continue;
                s.src9.set(sx[col], sy[row], sx[col + 1], sy[row + 1]);
                s.dst9.set(dx[col], dy[row], dx[col + 1], dy[row + 1]);
                canvas.drawBitmap(bmp, s.src9, s.dst9, paint);
            }
        }
    }

    /** Back-compat overload for buttons, pills, menus, and panels (clean edges, no neighbor glow). */
    public static void drawGlassRect(
            Canvas canvas,
            RectF rect,
            float screenLeft,
            float screenTop,
            float cornerRadiusPx,
            float dp,
            boolean oval,
            GlassLightSource lightSource,
            boolean frostedEnabled,
            int surfaceOpacityPct,
            int fallbackColor,
            boolean focused,
            int consoleGlowColor,
            float requestedGlowAlpha,
            float iconCenterX,
            float iconCenterY,
            float surfaceAlpha,
            boolean drawFocusRing,
            float focusStrokePx,
            GlassScratch s
    ) {
        drawGlassRect(canvas, rect, screenLeft, screenTop, cornerRadiusPx, dp, oval,
                lightSource, frostedEnabled, surfaceOpacityPct, fallbackColor, focused,
                consoleGlowColor, requestedGlowAlpha, iconCenterX, iconCenterY, surfaceAlpha,
                false, 0, 0f, 0, 0f, drawFocusRing, focusStrokePx, s);
    }

    /**
     * Draw the full shared glossy dark-glass stack into canvas with zero allocations.
     */
    public static void drawGlassRect(
            Canvas canvas,
            RectF rect,
            float screenLeft,
            float screenTop,
            float cornerRadiusPx,
            float dp,
            boolean oval,
            GlassLightSource lightSource,
            boolean frostedEnabled,
            int surfaceOpacityPct,
            int fallbackColor,
            boolean focused,
            int consoleGlowColor,
            float requestedGlowAlpha,
            float iconCenterX,
            float iconCenterY,
            float surfaceAlpha,
            boolean softEdges,
            int leftNeighborGlowColor,
            float leftNeighborGlowAlpha,
            int rightNeighborGlowColor,
            float rightNeighborGlowAlpha,
            boolean drawFocusRing,
            float focusStrokePx,
            GlassScratch s
    ) {
        if (rect.width() <= 1f || rect.height() <= 1f) return;
        ensureSharedAssets(dp);

        GlassContrastMath.Tuning t = GlassContrastMath.computeSurfaceTuning(
                frostedEnabled, surfaceOpacityPct, focused, consoleGlowColor, requestedGlowAlpha);

        float sa = Math.max(0f, Math.min(1f, surfaceAlpha));

        // a. Soft wide drop shadow (cached, unmasked)
        drawShadowOnly(canvas, rect, cornerRadiusPx, dp, sa, oval, s);

        if (sa > 0.01f) {
            boolean useSoftMask = softEdges && !oval;
            int saveCount;
            if (useSoftMask) {
                saveCount = canvas.saveLayer(rect, null);
            } else {
                saveCount = canvas.save();
                s.clipPath.reset();
                if (oval) {
                    s.clipPath.addOval(rect, Path.Direction.CW);
                } else {
                    s.clipPath.addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
                }
                canvas.clipPath(s.clipPath);
            }

            // b. Light layer: pre-overlay blurred backdrop aligned to screen position, or fallback color
            if (t.frosted && t.lightAlpha > 0.005f) {
                Bitmap prev = lightSource != null ? lightSource.getPrevLight() : null;
                Bitmap curr = lightSource != null ? lightSource.getCurrLight() : null;
                float prog = lightSource != null ? lightSource.getCrossfadeProgress() : 1f;
                int screenW = lightSource != null ? Math.max(1, lightSource.getScreenWidth()) : 1920;
                int screenH = lightSource != null ? Math.max(1, lightSource.getScreenHeight()) : 1080;

                boolean drewAny = false;
                if (prev != null && prog < 0.999f) {
                    int a = Math.round(255f * t.lightAlpha * (1f - prog) * sa);
                    if (a > 0) {
                        drawLightSlice(canvas, prev, screenLeft, screenTop, rect, screenW, screenH, a, s);
                        drewAny = true;
                    }
                }
                if (curr != null && prog > 0.001f) {
                    int a = Math.round(255f * t.lightAlpha * prog * sa);
                    if (a > 0) {
                        drawLightSlice(canvas, curr, screenLeft, screenTop, rect, screenW, screenH, a, s);
                        drewAny = true;
                    }
                }
                if (!drewAny) {
                    int fb = fallbackColor != 0 ? fallbackColor
                            : (lightSource != null ? lightSource.getFallbackColor() : 0xFF1F2735);
                    s.fillPaint.setColor(0xFF000000 | (fb & 0x00FFFFFF));
                    s.fillPaint.setAlpha(Math.round(255f * t.lightAlpha * 0.65f * sa));
                    canvas.drawRect(rect, s.fillPaint);
                }
            }

            // c. Deep obsidian tint (or opaque matte charcoal when Frosted glass is Off)
            s.fillPaint.setColor(t.frosted ? CHARCOAL_ARGB : MATTE_ARGB);
            s.fillPaint.setAlpha(Math.round(255f * t.charcoalAlpha * sa));
            canvas.drawRect(rect, s.fillPaint);

            // d. Console radial glow centered behind icon (console cards only)
            if (consoleGlowColor != 0 && t.effectiveGlowAlpha > 0.005f && radialGlowBitmap != null) {
                float glowRadius = Math.min(rect.width(), rect.height()) * 0.72f;
                s.dstRect.set(
                        iconCenterX - glowRadius,
                        iconCenterY - glowRadius,
                        iconCenterX + glowRadius,
                        iconCenterY + glowRadius
                );
                s.srcRect.set(0, 0, radialGlowBitmap.getWidth(), radialGlowBitmap.getHeight());
                s.glowPaint.setColorFilter(getGlowFilter(consoleGlowColor));
                s.glowPaint.setAlpha(Math.round(255f * t.effectiveGlowAlpha * sa));
                canvas.drawBitmap(radialGlowBitmap, s.srcRect, s.dstRect, s.glowPaint);
            }

            // e. Soft neighbor console tint on facing left/right edges (carousel glass cards only)
            if (leftNeighborGlowColor != 0 && leftNeighborGlowAlpha > 0.005f && leftEdgeGlowBitmap != null) {
                s.srcRect.set(0, 0, leftEdgeGlowBitmap.getWidth(), leftEdgeGlowBitmap.getHeight());
                s.glowPaint.setColorFilter(getGlowFilter(leftNeighborGlowColor));
                s.glowPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * leftNeighborGlowAlpha * sa))));
                canvas.drawBitmap(leftEdgeGlowBitmap, s.srcRect, rect, s.glowPaint);
            }
            if (rightNeighborGlowColor != 0 && rightNeighborGlowAlpha > 0.005f && rightEdgeGlowBitmap != null) {
                s.srcRect.set(0, 0, rightEdgeGlowBitmap.getWidth(), rightEdgeGlowBitmap.getHeight());
                s.glowPaint.setColorFilter(getGlowFilter(rightNeighborGlowColor));
                s.glowPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * rightNeighborGlowAlpha * sa))));
                canvas.drawBitmap(rightEdgeGlowBitmap, s.srcRect, rect, s.glowPaint);
            }

            // f. Subtle upper-left diagonal glossy reflection streak (no hard line, clear of text)
            if (t.sheenAlpha > 0.005f && glossStreakBitmap != null) {
                s.srcRect.set(0, 0, glossStreakBitmap.getWidth(), glossStreakBitmap.getHeight());
                s.sheenPaint.setAlpha(Math.round(255f * t.sheenAlpha * sa));
                canvas.drawBitmap(glossStreakBitmap, s.srcRect, rect, s.sheenPaint);
            }

            // g. Carousel glass cards: apply cached 9-slice ~12dp soft edge fade
            if (useSoftMask) {
                float radiusDp = cornerRadiusPx / Math.max(0.5f, dp);
                MaskAsset mask = getSoftEdgeMask(radiusDp, dp);
                drawNineSliceBitmap(canvas, mask.bitmap, mask.cornerSlicePx, rect, s.maskPaint, s);
            }

            canvas.restoreToCount(saveCount);
        }

        // h. Focused surface ONLY: crisp opaque white outline (no border on unfocused surfaces)
        if (drawFocusRing && focusStrokePx > 0f) {
            float half = focusStrokePx * 0.5f;
            s.insetRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half);
            s.focusPaint.setStrokeWidth(focusStrokePx);
            s.focusPaint.setAlpha(255);
            if (oval) {
                canvas.drawOval(s.insetRect, s.focusPaint);
            } else {
                float fr = Math.max(0f, cornerRadiusPx - half);
                canvas.drawRoundRect(s.insetRect, fr, fr, s.focusPaint);
            }
        }
    }

    private static void drawLightSlice(
            Canvas canvas,
            Bitmap bmp,
            float screenLeft,
            float screenTop,
            RectF dst,
            int screenW,
            int screenH,
            int alpha,
            GlassScratch s
    ) {
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        float sx0 = (screenLeft / screenW) * bw;
        float sy0 = (screenTop / screenH) * bh;
        float sx1 = ((screenLeft + dst.width()) / screenW) * bw;
        float sy1 = ((screenTop + dst.height()) / screenH) * bh;
        int l = Math.max(0, Math.min(bw - 1, (int) Math.floor(sx0)));
        int t = Math.max(0, Math.min(bh - 1, (int) Math.floor(sy0)));
        int r = Math.max(l + 1, Math.min(bw, (int) Math.ceil(sx1)));
        int b = Math.max(t + 1, Math.min(bh, (int) Math.ceil(sy1)));
        s.srcRect.set(l, t, r, b);
        s.bitmapPaint.setAlpha(alpha);
        canvas.drawBitmap(bmp, s.srcRect, dst, s.bitmapPaint);
    }

    // ---- Role helpers using unified corner sizes from crispy_tokens.xml -------------------------

    public static void applyPanel(View view, Context context, SettingsPrefsStore settings, float ignoredRadiusDp) {
        applyPanel(view, context, settings, null);
    }

    public static void applyPanel(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.PANEL,
                context.getResources().getDimension(R.dimen.crispy_radius_panel));
    }

    public static void applyCardFrame(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.CARD_FRAME,
                context.getResources().getDimension(R.dimen.crispy_radius_card));
    }

    public static void applyButton(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.BUTTON,
                context.getResources().getDimension(R.dimen.crispy_radius_button));
    }

    public static void applyFilterPill(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.FILTER_PILL,
                context.getResources().getDimension(R.dimen.crispy_radius_pill));
    }

    public static void applyHeaderButton(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.HEADER_BUTTON,
                0f);
    }

    public static void applyMenuRow(View view, Context context, SettingsPrefsStore settings, GlassLightSource lightSource) {
        applyRole(view, context, settings, lightSource, CrispyGlassDrawable.Role.MENU_ROW,
                context.getResources().getDimension(R.dimen.crispy_radius_button));
    }

    private static void applyRole(
            View view,
            Context context,
            SettingsPrefsStore settings,
            GlassLightSource lightSource,
            CrispyGlassDrawable.Role role,
            float cornerRadiusPx
    ) {
        if (view == null || context == null) return;
        GlassLightSource src = lightSource != null ? lightSource : new GlassLightSource();
        if (settings != null) src.updateSettings(settings);
        float dp = context.getResources().getDisplayMetrics().density;
        float focusStrokePx = context.getResources().getDimension(R.dimen.crispy_focus_stroke_width);
        CrispyGlassDrawable drawable = new CrispyGlassDrawable(role, src, dp, cornerRadiusPx, focusStrokePx);
        drawable.attachTo(view);
        view.setBackground(drawable);
        // Let soft shadows bleed outside the view's bounds without hard clipping.
        if (view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).setClipChildren(false);
            ((ViewGroup) view.getParent()).setClipToPadding(false);
        }
    }
}
