package com.crispy.launcher.media;

import com.crispy.launcher.settings.SettingsPrefsStore;

/**
 * Immutable resolved parameter bundle for both the backdrop filter pipeline
 * and the procedural dark overlay.
 */
public final class BackdropParams {

    public final BackdropLook look;
    public final float blurPct;
    public final float bright;
    public final float auto;
    public final float color;
    public final float bloom;
    public final float spreadPct;
    public final float cutoff;
    public final float edge;
    public final float clear;
    public final float bars;
    public final float title;
    public final int tintColor;
    public final float consoleTintBlend;

    public BackdropParams(
            BackdropLook look,
            float blurPct,
            float bright,
            float auto,
            float color,
            float bloom,
            float spreadPct,
            float cutoff,
            float edge,
            float clear,
            float bars,
            float title,
            int tintColor,
            float consoleTintBlend
    ) {
        this.look = look != null ? look : BackdropLook.CINEMATIC;
        this.blurPct = Math.max(0f, blurPct);
        this.bright = Math.max(0f, bright);
        this.auto = clamp01(auto);
        this.color = Math.max(0f, color);
        this.bloom = Math.max(0f, bloom);
        this.spreadPct = Math.max(0f, spreadPct);
        this.cutoff = clamp01(cutoff);
        this.edge = clamp01(edge);
        this.clear = Math.max(0.05f, clear);
        this.bars = clamp01(bars);
        this.title = clamp01(title);
        this.tintColor = tintColor;
        this.consoleTintBlend = clamp01(consoleTintBlend);
    }

    public static BackdropParams fromSettings(
            SettingsPrefsStore settings,
            int tintColor,
            float consoleTintBlend
    ) {
        BackdropLook look = settings.getBackdropLook();
        SettingsPrefsStore.BlurLevel blurLevel = settings.getBackdropBlur();
        float blurPct = look.blurPct * blurLevel.scale;
        float bright = look.bright * (settings.getBackdropBrightness() / 100f);
        float color = settings.getBackdropColor() / 100f;
        float bloom = settings.getBackdropBloom() / 100f;
        float edge = settings.getBackdropEdgeFade() / 100f;
        return new BackdropParams(
                look,
                blurPct,
                bright,
                look.auto,
                color,
                bloom,
                look.spreadPct,
                look.cutoff,
                edge,
                look.clear,
                look.bars,
                look.title,
                tintColor,
                consoleTintBlend
        );
    }

    public static BackdropParams fromLook(BackdropLook look, int tintColor, float consoleTintBlend) {
        BackdropLook safe = look != null ? look : BackdropLook.CINEMATIC;
        return new BackdropParams(
                safe,
                safe.blurPct,
                safe.bright,
                safe.auto,
                safe.color,
                safe.bloom,
                safe.spreadPct,
                safe.cutoff,
                safe.edge,
                safe.clear,
                safe.bars,
                safe.title,
                tintColor,
                consoleTintBlend
        );
    }

    /** Deterministic cache key covering every filter-affecting field. */
    public String filterCacheKey() {
        return "b" + Math.round(blurPct * 100f)
                + "_br" + Math.round(bright * 1000f)
                + "_au" + Math.round(auto * 100f)
                + "_co" + Math.round(color * 100f)
                + "_bl" + Math.round(bloom * 100f)
                + "_sp" + Math.round(spreadPct * 100f)
                + "_cu" + Math.round(cutoff * 100f)
                + "_ti" + Integer.toHexString(tintColor)
                + "_tb" + Math.round(consoleTintBlend * 100f);
    }

    /** Deterministic cache key covering every dark-overlay field. */
    public String overlayCacheKey() {
        return "e" + Math.round(edge * 100f)
                + "_c" + Math.round(clear * 100f)
                + "_b" + Math.round(bars * 100f)
                + "_t" + Math.round(title * 100f);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
