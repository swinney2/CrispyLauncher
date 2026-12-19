package com.crispy.launcher.media;

/**
 * Curated atmospheric backdrop looks.
 * Blur and spread sizes are Gaussian sigma expressed as % of image width.
 * Colors, brightness, bloom, cutoff, edge, clear, bars, and title are 0..1+ floats.
 */
public enum BackdropLook {
    CINEMATIC("Cinematic", 0.7f, 1.10f, 0.85f, 1.25f, 150, 0.70f, 3.5f, 0.30f, 1.00f, 0.80f, 0.90f, 0.65f),
    QUIETER("Quieter", 2.4f, 0.55f, 0.90f, 1.15f, 130, 0.45f, 6.0f, 0.40f, 1.00f, 0.62f, 0.90f, 0.55f),
    MORE_GLOW("More glow", 1.1f, 1.15f, 0.75f, 1.40f, 170, 1.50f, 5.0f, 0.25f, 0.95f, 0.85f, 0.85f, 0.70f);

    public final String label;
    public final float blurPct;
    public final float bright;
    public final float auto;
    public final float color;
    /** Prior default color % used once to migrate untouched saved defaults cleanly. */
    public final int legacyColorPct;
    public final float bloom;
    public final float spreadPct;
    public final float cutoff;
    public final float edge;
    public final float clear;
    public final float bars;
    public final float title;

    BackdropLook(
            String label,
            float blurPct,
            float bright,
            float auto,
            float color,
            int legacyColorPct,
            float bloom,
            float spreadPct,
            float cutoff,
            float edge,
            float clear,
            float bars,
            float title
    ) {
        this.label = label;
        this.blurPct = blurPct;
        this.bright = bright;
        this.auto = auto;
        this.color = color;
        this.legacyColorPct = legacyColorPct;
        this.bloom = bloom;
        this.spreadPct = spreadPct;
        this.cutoff = cutoff;
        this.edge = edge;
        this.clear = clear;
        this.bars = bars;
        this.title = title;
    }

    public int bloomPct() {
        return Math.round(bloom * 100f);
    }

    public int colorPct() {
        return Math.round(color * 100f);
    }

    public int edgePct() {
        return Math.round(edge * 100f);
    }

    public static BackdropLook fromName(String name) {
        if (name != null) {
            for (BackdropLook look : values()) {
                if (look.name().equals(name)) return look;
            }
        }
        return CINEMATIC;
    }

    public BackdropLook next() {
        BackdropLook[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public BackdropLook prev() {
        BackdropLook[] all = values();
        return all[(ordinal() - 1 + all.length) % all.length];
    }
}
