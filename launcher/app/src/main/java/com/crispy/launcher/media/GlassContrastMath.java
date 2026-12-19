package com.crispy.launcher.media;

/**
 * Pure JVM-testable WCAG 2.1 contrast math and glossy dark-glass tuning.
 * Guarantees white text/icons stay at >= 4.5:1 contrast (targeting 7.0:1 at default 65% opacity)
 * even over worst-case bright backdrop light and console glow colors.
 */
public final class GlassContrastMath {

    /** Deep obsidian tint (clear, dark, phone-screen glass — not milky gray). */
    public static final int CHARCOAL_RGB = 0x080A0F;
    public static final int MATTE_RGB = 0x161920;
    public static final int BASE_BG_RGB = 0x07090D;
    /** Peak channel cap applied when pre-rendering the blurred glass light bitmap (0..1). */
    public static final float GLASS_LIGHT_PEAK_CAP = 0.78f;

    public static final float MIN_CONTRAST = 4.5f;
    public static final float TARGET_CONTRAST = 7.0f;
    /** Peak alpha of the subtle upper-left diagonal glossy reflection streak. */
    public static final float DEFAULT_SHEEN_ALPHA = 0.10f;
    /** No 1dp top edge border on unfocused cards, buttons, pills, menus, or panels. */
    public static final float DEFAULT_TOP_EDGE_ALPHA = 0.0f;
    public static final float MATTE_TOP_EDGE_ALPHA = 0.0f;

    public static final class Tuning {
        public final float lightAlpha;
        public final float charcoalAlpha;
        public final float effectiveGlowAlpha;
        public final float sheenAlpha;
        public final float topEdgeAlpha;
        public final boolean frosted;

        public Tuning(
                float lightAlpha,
                float charcoalAlpha,
                float effectiveGlowAlpha,
                float sheenAlpha,
                float topEdgeAlpha,
                boolean frosted
        ) {
            this.lightAlpha = lightAlpha;
            this.charcoalAlpha = charcoalAlpha;
            this.effectiveGlowAlpha = effectiveGlowAlpha;
            this.sheenAlpha = sheenAlpha;
            this.topEdgeAlpha = topEdgeAlpha;
            this.frosted = frosted;
        }
    }

    private GlassContrastMath() {}

    /** WCAG 2.1 relative luminance (0 = black, 1 = white). */
    public static double relativeLuminance(int argb) {
        double r = linearize(((argb >> 16) & 0xFF) / 255.0);
        double g = linearize(((argb >> 8) & 0xFF) / 255.0);
        double b = linearize((argb & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    /** WCAG contrast ratio of pure white (#FFFFFF) against rgb. */
    public static float contrastWithWhite(int rgb) {
        double lum = relativeLuminance(rgb);
        return (float) ((1.0 + 0.05) / (lum + 0.05));
    }

    /** Standard sRGB alpha-over composite (ignores alpha in returned RGB). */
    public static int compositeOver(int fgRgb, float fgAlpha, int bgRgb) {
        float a = clamp01(fgAlpha);
        float inv = 1f - a;
        int r = Math.round(((fgRgb >> 16) & 0xFF) * a + ((bgRgb >> 16) & 0xFF) * inv);
        int g = Math.round(((fgRgb >> 8) & 0xFF) * a + ((bgRgb >> 8) & 0xFF) * inv);
        int b = Math.round((fgRgb & 0xFF) * a + (bgRgb & 0xFF) * inv);
        return 0xFF000000 | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    /**
     * Simulates the exact glossy glass stack over a worst-case bright pre-capped light pixel
     * and returns the resulting WCAG contrast ratio with white text/icons.
     */
    public static float worstCaseContrastWithWhite(Tuning tuning, int glowColor) {
        int cap = Math.round(GLASS_LIGHT_PEAK_CAP * 255f);
        int worstLight = 0xFF000000 | (cap << 16) | (cap << 8) | cap;
        int rgb = BASE_BG_RGB;
        if (tuning.frosted) {
            rgb = compositeOver(worstLight, tuning.lightAlpha, rgb);
            rgb = compositeOver(CHARCOAL_RGB, tuning.charcoalAlpha, rgb);
        } else {
            rgb = compositeOver(MATTE_RGB, tuning.charcoalAlpha, rgb);
        }
        if (glowColor != 0 && tuning.effectiveGlowAlpha > 0f) {
            rgb = compositeOver(glowColor, tuning.effectiveGlowAlpha, rgb);
        }
        if (tuning.sheenAlpha > 0f) {
            rgb = compositeOver(0xFFFFFF, tuning.sheenAlpha, rgb);
        }
        return contrastWithWhite(rgb);
    }

    /**
     * Computes clamped glossy glass layer alphas so white text/icons always meet MIN_CONTRAST (4.5:1)
     * across every Surface opacity (0..100%) and every console glowColor.
     */
    public static Tuning computeSurfaceTuning(
            boolean frostedEnabled,
            int surfaceOpacityPct,
            boolean focused,
            int glowColor,
            float requestedGlowAlpha
    ) {
        int opacity = Math.max(0, Math.min(100, surfaceOpacityPct));
        float safeGlowReq = clamp01(requestedGlowAlpha);

        if (!frostedEnabled) {
            float glow = glowColor != 0 ? safeGlowReq * 0.5f : 0f;
            Tuning t = new Tuning(0f, 1.0f, glow, 0f, MATTE_TOP_EDGE_ALPHA, false);
            if (glow > 0f && worstCaseContrastWithWhite(t, glowColor) < MIN_CONTRAST) {
                glow = clampGlowForContrast(0f, 1.0f, glow, 0f, glowColor, false);
                t = new Tuning(0f, 1.0f, glow, 0f, MATTE_TOP_EDGE_ALPHA, false);
            }
            return t;
        }

        // Clearer obsidian glass letting more of the pre-overlay backdrop light through.
        float lightAlpha = focused ? 0.86f : 0.74f;
        // Map Surface opacity 0..100% -> obsidian tint 0.36..0.84 (default 65% = 0.672).
        float charcoalAlpha = 0.36f + (0.48f * opacity / 100f);
        float sheenAlpha = DEFAULT_SHEEN_ALPHA;
        float topEdgeAlpha = DEFAULT_TOP_EDGE_ALPHA;
        float glow = glowColor != 0 ? safeGlowReq : 0f;

        // First raise obsidian alpha if needed so even bright worst-case backdrop light meets 4.5:1.
        for (int i = 0; i < 40; i++) {
            Tuning probe = new Tuning(lightAlpha, charcoalAlpha, glow, sheenAlpha, topEdgeAlpha, true);
            if (worstCaseContrastWithWhite(probe, glowColor) >= MIN_CONTRAST) {
                return probe;
            }
            if (charcoalAlpha < 0.94f) {
                charcoalAlpha = Math.min(0.94f, charcoalAlpha + 0.02f);
            } else {
                break;
            }
        }

        // If a bright console glow still pushes contrast below 4.5:1, gently clamp glow strength.
        if (glow > 0f) {
            glow = clampGlowForContrast(lightAlpha, charcoalAlpha, glow, sheenAlpha, glowColor, true);
        }
        return new Tuning(lightAlpha, charcoalAlpha, glow, sheenAlpha, topEdgeAlpha, true);
    }

    private static float clampGlowForContrast(
            float lightAlpha,
            float charcoalAlpha,
            float glowAlpha,
            float sheenAlpha,
            int glowColor,
            boolean frosted
    ) {
        float low = 0f;
        float high = glowAlpha;
        for (int i = 0; i < 12; i++) {
            float mid = (low + high) * 0.5f;
            Tuning probe = new Tuning(lightAlpha, charcoalAlpha, mid, sheenAlpha, DEFAULT_TOP_EDGE_ALPHA, frosted);
            if (worstCaseContrastWithWhite(probe, glowColor) >= MIN_CONTRAST) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private static double linearize(double srgb) {
        return srgb <= 0.03928 ? srgb / 12.92 : Math.pow((srgb + 0.055) / 1.055, 2.4);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
