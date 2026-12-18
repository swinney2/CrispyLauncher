package com.crispy.launcher.apps;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;

/**
 * Renders any non-core installed app's own icon (never its official colored TV banner) as a crisp
 * white monochrome silhouette on a transparent ground for CrispyLauncher's uniform dark cards.
 */
public final class MonochromeIconRenderer {

    private static final int ICON_PX = 96;
    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    private MonochromeIconRenderer() {}

    public static Drawable renderWhiteMark(Context context, String packageName, Drawable rawIcon) {
        if (rawIcon == null) return null;
        synchronized (CACHE) {
            Bitmap cached = CACHE.get(packageName);
            if (cached != null && !cached.isRecycled()) {
                return new BitmapDrawable(context.getResources(), cached);
            }
        }

        Bitmap source = drawToBitmap(rawIcon);
        Bitmap mono = convertToWhiteMonochrome(source);
        source.recycle();

        synchronized (CACHE) {
            CACHE.put(packageName, mono);
        }
        return new BitmapDrawable(context.getResources(), mono);
    }

    private static Bitmap drawToBitmap(Drawable drawable) {
        Bitmap bmp = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        if (drawable instanceof AdaptiveIconDrawable) {
            // Prefer the foreground layer alone for AdaptiveIconDrawable so we get the clean glyph
            // without a solid colored background square.
            Drawable fg = ((AdaptiveIconDrawable) drawable).getForeground();
            if (fg != null) {
                int pad = ICON_PX / 6;
                fg.setBounds(-pad, -pad, ICON_PX + pad, ICON_PX + pad);
                fg.draw(canvas);
                return bmp;
            }
        }
        drawable.setBounds(0, 0, ICON_PX, ICON_PX);
        drawable.draw(canvas);
        return bmp;
    }

    private static Bitmap convertToWhiteMonochrome(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pixels = new int[w * h];
        src.getPixels(pixels, 0, w, 0, 0, w, h);

        boolean fullBleed = isMostlyOpaqueEdge(pixels, w, h);
        float avgLum = averageEdgeLuminance(pixels, w, h);

        int[] out = new int[w * h];
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            int a = (c >>> 24) & 0xFF;
            if (a < 16) {
                out[i] = Color.TRANSPARENT;
                continue;
            }
            if (!fullBleed) {
                // Transparent-ground glyph: preserve alpha cleanly in pure white.
                out[i] = (a << 24) | 0x00FFFFFF;
            } else {
                // Full-bleed square icon: extract foreground mark by contrast against the edge luminance
                // so it never collapses into a solid white block.
                float lum = luminance(c);
                float diff = Math.abs(lum - avgLum);
                int outAlpha = Math.min(255, Math.round(diff * 2.2f * a));
                out[i] = (outAlpha << 24) | 0x00FFFFFF;
            }
        }

        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        result.setPixels(out, 0, w, 0, 0, w, h);
        return result;
    }

    private static boolean isMostlyOpaqueEdge(int[] px, int w, int h) {
        int[][] samples = {
                {2, 2}, {w / 2, 2}, {w - 3, 2},
                {2, h / 2}, {w - 3, h / 2},
                {2, h - 3}, {w / 2, h - 3}, {w - 3, h - 3}
        };
        int opaque = 0;
        for (int[] s : samples) {
            if (((px[s[1] * w + s[0]] >>> 24) & 0xFF) > 220) opaque++;
        }
        return opaque >= 7;
    }

    private static float averageEdgeLuminance(int[] px, int w, int h) {
        int[][] samples = {
                {2, 2}, {w / 2, 2}, {w - 3, 2},
                {2, h / 2}, {w - 3, h / 2},
                {2, h - 3}, {w / 2, h - 3}, {w - 3, h - 3}
        };
        float sum = 0f;
        for (int[] s : samples) {
            sum += luminance(px[s[1] * w + s[0]]);
        }
        return sum / samples.length;
    }

    private static float luminance(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f;
    }
}
