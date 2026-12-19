package com.crispy.launcher.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * Cached, float-dithered radial light band behind focused words in the one-light design:
 * Tabs & Header (SMALL_*), Menus (MENU_*), and Details actions (ACTION_*).
 * Mirrors the radial light in tools/design/design-system/src/app.js and light.frag with
 * zero allocations inside draw().
 */
public final class OneLightGlowDrawable extends Drawable {

    public enum Preset {
        SMALL(
                OneLightTokens.SMALL_HEIGHT,
                OneLightTokens.SMALL_BRIGHTNESS,
                OneLightTokens.SMALL_SPOT,
                OneLightTokens.SMALL_SPOT_WIDTH,
                OneLightTokens.SMALL_SIDES
        ),
        MENU(
                OneLightTokens.MENU_HEIGHT,
                OneLightTokens.MENU_BRIGHTNESS,
                OneLightTokens.MENU_SPOT,
                OneLightTokens.MENU_SPOT_WIDTH,
                OneLightTokens.MENU_SIDES
        ),
        ACTION(
                OneLightTokens.ACTION_HEIGHT,
                OneLightTokens.ACTION_BRIGHTNESS,
                OneLightTokens.ACTION_SPOT,
                OneLightTokens.ACTION_SPOT_WIDTH,
                OneLightTokens.ACTION_SIDES
        );

        public final float height;
        public final float brightness;
        public final float spot;
        public final float spotWidth;
        public final float sides;

        Preset(float height, float brightness, float spot, float spotWidth, float sides) {
            this.height = height;
            this.brightness = brightness;
            this.spot = spot;
            this.spotWidth = spotWidth;
            this.sides = sides;
        }
    }

    private static final int DEFAULT_LIGHT_COLOR = 0xFFE8EEF7;
    private static final int TEX_W = 192;
    private static final int TEX_H = 64;

    private final Preset preset;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect srcRect = new Rect(0, 0, TEX_W, TEX_H);
    private final Rect dstRect = new Rect();
    private Bitmap bitmap;
    private int color = DEFAULT_LIGHT_COLOR;
    private boolean focused;
    private float focusStrength = 0f;
    private int alpha = 255;

    public OneLightGlowDrawable(Preset preset) {
        this.preset = preset;
    }

    public void setLightColor(int argb) {
        int opaque = (argb & 0x00FFFFFF) | 0xFF000000;
        if (this.color == opaque && bitmap != null) return;
        this.color = opaque;
        rebuildBitmap();
        invalidateSelf();
    }

    public void setFocusStrength(float strength) {
        float clamped = Math.max(0f, Math.min(1f, strength));
        if (Math.abs(this.focusStrength - clamped) < 0.005f) return;
        this.focusStrength = clamped;
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean nowFocused = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_focused || s == android.R.attr.state_selected) {
                    nowFocused = true;
                    break;
                }
            }
        }
        if (nowFocused != focused) {
            focused = nowFocused;
            focusStrength = nowFocused ? 1f : 0f;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        float strength = focused ? Math.max(focusStrength, 1f) : focusStrength;
        if (strength <= 0.01f || alpha <= 0) return;
        if (bitmap == null || bitmap.isRecycled()) {
            rebuildBitmap();
        }
        if (bitmap == null) return;
        Rect b = getBounds();
        int bw = b.width();
        int bh = b.height();
        if (bw <= 0 || bh <= 0) return;

        // Spill softly outside the text bounds so the light feels ambient rather than boxed.
        int padX = Math.round(bw * (preset == Preset.MENU ? 0.35f : 0.70f));
        int padY = Math.round(bh * (preset == Preset.MENU ? 0.30f : 0.65f));
        dstRect.set(b.left - padX, b.top - padY, b.right + padX, b.bottom + padY);
        paint.setAlpha(Math.round(alpha * strength));
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint);
    }

    private void rebuildBitmap() {
        float r = ((color >> 16) & 0xFF) / 255f;
        float g = ((color >> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;
        float peak = Math.max(r, Math.max(g, b));
        if (peak > 0.001f) {
            r /= peak;
            g /= peak;
            b /= peak;
        } else {
            r = g = b = 1f;
        }

        // Convert to linear light for accurate soft glow falloff, matching light.frag.
        float lr = (float) Math.pow(r, 2.2);
        float lg = (float) Math.pow(g, 2.2);
        float lb = (float) Math.pow(b, 2.2);

        float cx = preset == Preset.MENU ? 0.35f : 0.50f;
        float rx = 0.24f + preset.spotWidth * 1.6f;
        float ry = preset == Preset.MENU ? 0.42f : 0.38f;
        float baseStrength = Math.min(1f, preset.brightness * 0.95f + preset.spot * 0.26f);

        int[] pixels = new int[TEX_W * TEX_H];
        for (int y = 0; y < TEX_H; y++) {
            float fy = (y + 0.5f) / TEX_H - 0.5f;
            float ny = fy / ry;
            float sideBand = (float) Math.exp(-ny * ny * 1.45);
            for (int x = 0; x < TEX_W; x++) {
                float fx = (x + 0.5f) / TEX_W - cx;
                float nx = fx / rx;
                float spot = (float) Math.exp(-(nx * nx + ny * ny) * 1.25);
                float tail = (float) Math.exp(-Math.abs(fx) / Math.max(0.18f, rx * 2.0f)) * sideBand * preset.sides;
                float intensity = Math.min(1f, (spot * 0.85f + tail) * baseStrength);
                if (intensity <= 0.001f) {
                    pixels[y * TEX_W + x] = 0;
                    continue;
                }
                // Simple deterministic +-0.5/255 dither to prevent banding on dark TV panels.
                float dither = (((x * 73856093 ^ y * 19349663) & 0xFF) / 255f - 0.5f) / 255f;
                float outA = clamp01(intensity + dither);
                float tonemap = 1f - (float) Math.exp(-intensity * 1.65);
                float outR = clamp01((float) Math.pow(lr * tonemap, 1.0 / 2.2) + dither);
                float outG = clamp01((float) Math.pow(lg * tonemap, 1.0 / 2.2) + dither);
                float outB = clamp01((float) Math.pow(lb * tonemap, 1.0 / 2.2) + dither);
                int ia = Math.round(outA * 255f);
                // Premultiplied ARGB_8888 for smooth hardware compositing.
                int ir = Math.round(outR * ia);
                int ig = Math.round(outG * ia);
                int ib = Math.round(outB * ia);
                pixels[y * TEX_W + x] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
            }
        }
        bitmap = Bitmap.createBitmap(pixels, TEX_W, TEX_H, Bitmap.Config.ARGB_8888);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
