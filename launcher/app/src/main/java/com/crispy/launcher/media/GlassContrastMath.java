package com.crispy.launcher.media;

/**
 * Neutral charcoal glass colors, plus the pure JVM-testable WCAG 2.1 contrast math that
 * shows white text and icons stay readable on them.
 */
public final class GlassContrastMath {

    /** Menus, dialogs, and settings panels: fully solid, so nothing shows through. */
    public static final int PANEL_ARGB = 0xFF131417;
    /** The focused button, tab, or menu row. */
    public static final int FOCUSED_ARGB = 0xFF1B1D21;
    /** Cards with no artwork; the Surface opacity setting supplies the alpha. */
    public static final int CARD_RGB = 0x17191D;

    public static final float MIN_CONTRAST = 4.5f;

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
     * Card fill for the current glass settings: 85% at the default 65% Surface opacity,
     * never below 52.5% so white labels keep MIN_CONTRAST, and solid when Frosted glass is off.
     */
    public static int cardFill(boolean frostedEnabled, int surfaceOpacityPct) {
        int opacity = Math.max(0, Math.min(100, surfaceOpacityPct));
        float alpha = frostedEnabled ? Math.min(1f, 0.525f + 0.5f * opacity / 100f) : 1f;
        return (Math.round(alpha * 255f) << 24) | CARD_RGB;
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
