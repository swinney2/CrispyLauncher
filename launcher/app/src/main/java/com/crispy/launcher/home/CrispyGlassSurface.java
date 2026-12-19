package com.crispy.launcher.home;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import com.crispy.launcher.settings.SettingsPrefsStore;

/**
 * Shared frosted-glass material helper (UI_UX_Implementation_Notes.md).
 * - Frosted Glass ON: dark neutral charcoal tint scaled by Surface Opacity (0-100%)
 *   + subtle 1dp light-catching hairline rim (#26FFFFFF) on static panels/overlays only.
 * - Frosted Glass OFF: opaque matte charcoal (#FF181A1F) with subtle matte edge (#1FFFFFFF).
 * Never blurs contents; text, icons, focus rings, and media artwork remain 100% opaque.
 */
public final class CrispyGlassSurface {

    private static final int CHARCOAL_RGB = 0x16181C;
    private static final int MATTE_SURFACE = 0xFF181A1F;
    private static final int GLASS_RIM_COLOR = 0x26FFFFFF;
    private static final int MATTE_RIM_COLOR = 0x1FFFFFFF;

    private CrispyGlassSurface() {}

    /**
     * Computes surface fill color for the given glass toggle and opacity (0..100).
     * 0% = lightest translucent charcoal tint (~14% alpha); 100% = fully opaque charcoal.
     */
    public static int computeFillColor(boolean frostedEnabled, int surfaceOpacityPct) {
        if (!frostedEnabled) return MATTE_SURFACE;
        int clamped = Math.max(0, Math.min(100, surfaceOpacityPct));
        // Map 0..100% -> alpha 0x24 (14%) .. 0xFF (100%) so 0% remains readable with local scrims
        int alpha = Math.round(36f + (219f * clamped / 100f));
        return (alpha << 24) | CHARCOAL_RGB;
    }

    public static void applyPanel(View view, Context context, SettingsPrefsStore settings, float cornerRadiusDp) {
        if (view == null || context == null || settings == null) return;
        float dp = context.getResources().getDisplayMetrics().density;
        boolean glass = settings.isFrostedGlassEnabled();
        int fill = computeFillColor(glass, settings.getSurfaceOpacity());
        int rim = glass ? GLASS_RIM_COLOR : MATTE_RIM_COLOR;

        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(cornerRadiusDp * dp);
        bg.setColor(fill);
        bg.setStroke(Math.max(1, Math.round(1f * dp)), rim);
        view.setBackground(bg);
    }
}
