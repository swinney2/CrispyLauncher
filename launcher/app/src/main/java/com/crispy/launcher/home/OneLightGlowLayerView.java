package com.crispy.launcher.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Unclipped full-container light layer for the one-light design.
 * Draws a single seamless, float-dithered radial glow behind whichever tab, header icon,
 * menu row, or action button is currently focused, eliminating the hard rectangular clip
 * caused by putting a spilled glow inside a View's background Drawable.
 */
public final class OneLightGlowLayerView extends View {

    private static final int TEX_W = 256;
    private static final int TEX_H = 128;
    private static final int DEFAULT_COLOR = 0xFFE8EEF7;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect srcRect = new Rect(0, 0, TEX_W, TEX_H);
    private final RectF dstRect = new RectF();
    private final int[] selfLoc = new int[2];
    private final int[] targetLoc = new int[2];

    private Bitmap bitmap;
    private int currentColor = DEFAULT_COLOR;
    private OneLightGlowDrawable.Preset currentPreset = OneLightGlowDrawable.Preset.SMALL;

    private float cx;
    private float cy;
    private float halfW;
    private float halfH;
    private float alpha;

    private float startCx;
    private float startCy;
    private float startHalfW;
    private float startHalfH;
    private float startAlpha;

    private float targetCx;
    private float targetCy;
    private float targetHalfW;
    private float targetHalfH;
    private float targetAlpha;

    private boolean hasPosition;
    private ValueAnimator animator;

    public OneLightGlowLayerView(Context context) {
        this(context, null);
    }

    public OneLightGlowLayerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void focusOn(View target, OneLightGlowDrawable.Preset preset, int argb) {
        focusOn(target, preset, argb, false);
    }

    public void focusOn(View target, OneLightGlowDrawable.Preset preset, int argb, boolean immediate) {
        if (target == null) {
            hide(immediate);
            return;
        }
        int w = target.getWidth();
        int h = target.getHeight();
        if (w <= 0 || h <= 0 || getWidth() <= 0 || getHeight() <= 0) {
            post(() -> {
                if (target.hasFocus() || target.isFocused()) {
                    focusOn(target, preset, argb, true);
                }
            });
            return;
        }

        int opaqueColor = (argb & 0x00FFFFFF) | 0xFF000000;
        if (bitmap == null || bitmap.isRecycled() || opaqueColor != currentColor || preset != currentPreset) {
            currentColor = opaqueColor;
            currentPreset = preset;
            rebuildBitmap(preset, opaqueColor);
        }

        getLocationInWindow(selfLoc);
        target.getLocationInWindow(targetLoc);
        float newCx = (targetLoc[0] - selfLoc[0]) + w * 0.5f;
        float newCy = (targetLoc[1] - selfLoc[1]) + h * 0.5f;
        float newHalfW;
        float newHalfH;
        if (preset == OneLightGlowDrawable.Preset.MENU) {
            newHalfW = Math.max(w * 0.95f, getWidth() * 0.65f);
            newHalfH = Math.max(h * 1.45f, getHeight() * 0.14f);
            // Slightly bias menu glow toward the left icon/text side like solidMenu() in app.js
            newCx = (targetLoc[0] - selfLoc[0]) + w * 0.38f;
        } else if (preset == OneLightGlowDrawable.Preset.ACTION) {
            newHalfW = Math.max(w * 0.85f, getWidth() * 0.65f);
            newHalfH = Math.max(h * 1.85f, getHeight() * preset.height * 1.55f);
        } else {
            // SMALL (tabs and header buttons)
            newHalfW = Math.max(w * 1.4f, getWidth() * preset.spotWidth * 2.6f);
            newHalfH = Math.max(h * 1.85f, getHeight() * preset.height * 1.7f);
        }

        if (!hasPosition || immediate) {
            cancelAnim();
            cx = targetCx = newCx;
            cy = targetCy = newCy;
            halfW = targetHalfW = newHalfW;
            halfH = targetHalfH = newHalfH;
            alpha = targetAlpha = 1f;
            hasPosition = true;
            invalidate();
            return;
        }

        startCx = cx;
        startCy = cy;
        startHalfW = halfW;
        startHalfH = halfH;
        startAlpha = alpha;
        targetCx = newCx;
        targetCy = newCy;
        targetHalfW = newHalfW;
        targetHalfH = newHalfH;
        targetAlpha = 1f;

        animateToTarget(OneLightTokens.LIGHT_TRAVEL_MS);
    }

    /** Move the control glow back into the row, where the carousel owns the focus treatment. */
    public void returnToRow(int argb) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        setLightColor(argb);
        float rowX = getWidth() * 0.5f;
        float rowY = getHeight() * OneLightTokens.ROW_Y;
        if (!hasPosition || alpha <= 0.01f) {
            cancelAnim();
            cx = targetCx = rowX;
            cy = targetCy = rowY;
            halfW = targetHalfW = getWidth() * OneLightTokens.ROW_SPOT_WIDTH;
            halfH = targetHalfH = getHeight() * 0.10f;
            alpha = targetAlpha = 0f;
            hasPosition = true;
            invalidate();
            return;
        }
        startCx = cx;
        startCy = cy;
        startHalfW = halfW;
        startHalfH = halfH;
        startAlpha = alpha;
        targetCx = rowX;
        targetCy = rowY;
        targetHalfW = getWidth() * OneLightTokens.ROW_SPOT_WIDTH;
        targetHalfH = getHeight() * 0.10f;
        targetAlpha = 0f;
        animateToTarget(OneLightTokens.LIGHT_TRAVEL_MS);
    }

    public void setLightColor(int argb) {
        int opaqueColor = (argb & 0x00FFFFFF) | 0xFF000000;
        if (opaqueColor == currentColor && bitmap != null && !bitmap.isRecycled()) return;
        currentColor = opaqueColor;
        rebuildBitmap(currentPreset, opaqueColor);
        invalidate();
    }

    public void hide(boolean immediate) {
        if (immediate || alpha <= 0.01f) {
            cancelAnim();
            alpha = targetAlpha = 0f;
            hasPosition = false;
            invalidate();
            return;
        }
        startCx = cx;
        startCy = cy;
        startHalfW = halfW;
        startHalfH = halfH;
        startAlpha = alpha;
        targetCx = cx;
        targetCy = cy;
        targetHalfW = halfW;
        targetHalfH = halfH;
        targetAlpha = 0f;
        animateToTarget(OneLightTokens.TEXT_FADE_MS / 2L);
    }

    private void animateToTarget(long durationMs) {
        cancelAnim();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(Math.max(80L, durationMs));
        animator.setInterpolator(new DecelerateInterpolator(2.2f));
        animator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            cx = lerp(startCx, targetCx, t);
            cy = lerp(startCy, targetCy, t);
            halfW = lerp(startHalfW, targetHalfW, t);
            halfH = lerp(startHalfH, targetHalfH, t);
            alpha = lerp(startAlpha, targetAlpha, t);
            invalidate();
        });
        animator.start();
    }

    private void cancelAnim() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize(0, widthMeasureSpec), resolveSize(0, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (alpha <= 0.005f || bitmap == null || bitmap.isRecycled()) return;
        dstRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        paint.setAlpha(Math.round(alpha * 255f));
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint);
    }

    private void rebuildBitmap(OneLightGlowDrawable.Preset preset, int argb) {
        float r = ((argb >> 16) & 0xFF) / 255f;
        float g = ((argb >> 8) & 0xFF) / 255f;
        float b = (argb & 0xFF) / 255f;
        float peak = Math.max(r, Math.max(g, b));
        if (peak > 0.001f) {
            r /= peak;
            g /= peak;
            b /= peak;
        } else {
            r = g = b = 1f;
        }
        float lr = (float) Math.pow(r, 2.2);
        float lg = (float) Math.pow(g, 2.2);
        float lb = (float) Math.pow(b, 2.2);

        float strength = Math.min(1f, preset.brightness * 0.85f + preset.spot * 0.24f);
        if (preset == OneLightGlowDrawable.Preset.MENU) {
            strength = Math.min(1f, preset.brightness * 0.90f + preset.spot * 0.25f);
        }

        int[] pixels = new int[TEX_W * TEX_H];
        for (int y = 0; y < TEX_H; y++) {
            // Normalized [-1, 1] with strict fade to 0 before reaching edges.
            float ny = ((y + 0.5f) / TEX_H) * 2f - 1f;
            float ay = Math.abs(ny);
            float winY = smoothstep(1f, 0.45f, ay);
            float sideBand = (float) Math.exp(-ny * ny * 7.5);
            for (int x = 0; x < TEX_W; x++) {
                float nx = ((x + 0.5f) / TEX_W) * 2f - 1f;
                float ax = Math.abs(nx);
                float winX = smoothstep(1f, 0.45f, ax);
                float spot = (float) Math.exp(-(nx * nx * 6.5 + ny * ny * 8.5));
                float tail = (float) Math.exp(-ax * (preset == OneLightGlowDrawable.Preset.ACTION ? 1.5 : 3.0))
                        * sideBand * preset.sides;
                float window = winX * winY;
                float intensity = clamp01((spot * 0.85f + tail) * strength * window);
                if (intensity <= 0.001f) {
                    pixels[y * TEX_W + x] = 0;
                    continue;
                }
                float dither = (((x * 73856093 ^ y * 19349663) & 0xFF) / 255f - 0.5f) / 255f;
                float outA = clamp01(intensity + dither);
                float tonemap = 1f - (float) Math.exp(-intensity * 1.55);
                float outR = clamp01((float) Math.pow(lr * tonemap, 1.0 / 2.2) + dither);
                float outG = clamp01((float) Math.pow(lg * tonemap, 1.0 / 2.2) + dither);
                float outB = clamp01((float) Math.pow(lb * tonemap, 1.0 / 2.2) + dither);
                int ia = Math.round(outA * 255f);
                if (ia <= 0) {
                    pixels[y * TEX_W + x] = 0;
                    continue;
                }
                int ir = Math.round(outR * 255f);
                int ig = Math.round(outG * 255f);
                int ib = Math.round(outB * 255f);
                pixels[y * TEX_W + x] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
            }
        }
        bitmap = Bitmap.createBitmap(pixels, TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
