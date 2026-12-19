package com.crispy.launcher.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;

import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

/**
 * Shared neutral charcoal glass renderer for every card, button, pill, header button,
 * menu row, panel, and overlay in CrispyLauncher.
 *
 * Layer order (bottom -> top):
 *   a. Cached soft drop shadow (25% black, 24dp blur, +5dp Y, 36dp pad)
 *   b. Flat neutral charcoal fill with crisp corners (colors in GlassContrastMath)
 *   c. Focused surface only: crisp 2dp opaque white outline
 *
 * The fill never samples the artwork or a console color, so it stays gray over any backdrop.
 */
public final class CrispyGlassSurface {

    public static final float SHADOW_BLUR_DP = 24f;
    public static final float SHADOW_OFFSET_Y_DP = 5f;
    public static final float SHADOW_PAD_DP = 36f;
    private static final int SHADOW_COLOR = 0x40000000; // 25% black

    /** Caller-owned scratch buffers & paints so draw() / onDraw() allocates zero objects. */
    public static final class GlassScratch {
        public final RectF insetRect = new RectF();
        public final RectF shadowDst = new RectF();
        public final Rect src9 = new Rect();
        public final RectF dst9 = new RectF();
        public final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        public final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        public final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public GlassScratch() {
            fillPaint.setStyle(Paint.Style.FILL);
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

    private static final Object CACHE_LOCK = new Object();
    private static float cachedDensity = -1f;
    private static final SparseArray<ShadowAsset> SHADOW_CACHE = new SparseArray<>();
    private static ShadowAsset circleShadowAsset;

    private CrispyGlassSurface() {}

    private static void ensureSharedAssets(float dp) {
        synchronized (CACHE_LOCK) {
            if (Math.abs(cachedDensity - dp) > 0.01f) {
                cachedDensity = dp;
                SHADOW_CACHE.clear();
                circleShadowAsset = null;
            }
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

    /**
     * Draws the shadow, a flat fill, and (when focused) the white outline.
     *
     * @param fillArgb fill color; its alpha is the surface opacity
     * @param alpha    extra fade applied to the shadow and fill, not to the outline
     */
    public static void drawGlassRect(
            Canvas canvas,
            RectF rect,
            float cornerRadiusPx,
            float dp,
            boolean oval,
            int fillArgb,
            float alpha,
            boolean drawFocusRing,
            float focusStrokePx,
            GlassScratch s
    ) {
        if (rect.width() <= 1f || rect.height() <= 1f) return;
        float fade = Math.max(0f, Math.min(1f, alpha));

        drawShadowOnly(canvas, rect, cornerRadiusPx, dp, fade, oval, s);

        if (fade > 0.01f) {
            s.fillPaint.setColor(fillArgb);
            s.fillPaint.setAlpha(Math.round((fillArgb >>> 24) * fade));
            if (oval) {
                canvas.drawOval(rect, s.fillPaint);
            } else {
                canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, s.fillPaint);
            }
        }

        if (drawFocusRing && focusStrokePx > 0f) {
            float half = focusStrokePx * 0.5f;
            s.insetRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half);
            s.focusPaint.setStrokeWidth(focusStrokePx);
            if (oval) {
                canvas.drawOval(s.insetRect, s.focusPaint);
            } else {
                float fr = Math.max(0f, cornerRadiusPx - half);
                canvas.drawRoundRect(s.insetRect, fr, fr, s.focusPaint);
            }
        }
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
