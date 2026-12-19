package com.crispy.launcher.media;

/**
 * Procedural atmospheric dark overlay (#04070D):
 *   alpha = 1 - (1 - e) * (1 - k) * (1 - t)
 * Kept as a float grid that BackdropComposer blends into the picture before its single rounding.
 */
public final class BackdropOverlay {

    public enum Profile {
        LIBRARY(
                0.5f, 0.44f, 1.84f, 2.0f,
                0.04f, 0.20f, 0.52f, 0.74f,
                0.5f, 0.345f, 0.24f, 0.13f
        ),
        HOME(
                0.5f, 0.42f, 1.84f, 2.0f,
                0.04f, 0.18f, 0.48f, 0.70f,
                0.5f, 0.32f, 0.27f, 0.16f
        ),
        DETAILS(
                0.34f, 0.48f, 1.70f, 2.0f,
                0.04f, 0.16f, 0.72f, 0.88f,
                0.68f, 0.44f, 0.30f, 0.24f
        );

        public final float edgeCx, edgeCy, edgeSx, edgeSy;
        public final float topStart, topEnd, botStart, botEnd;
        public final float titleCx, titleCy, titleRx, titleRy;

        Profile(
                float edgeCx, float edgeCy, float edgeSx, float edgeSy,
                float topStart, float topEnd, float botStart, float botEnd,
                float titleCx, float titleCy, float titleRx, float titleRy
        ) {
            this.edgeCx = edgeCx;
            this.edgeCy = edgeCy;
            this.edgeSx = edgeSx;
            this.edgeSy = edgeSy;
            this.topStart = topStart;
            this.topEnd = topEnd;
            this.botStart = botStart;
            this.botEnd = botEnd;
            this.titleCx = titleCx;
            this.titleCy = titleCy;
            this.titleRx = titleRx;
            this.titleRy = titleRy;
        }
    }

    static final int RGB = 0x04070D;
    static final int MASK_W = 480;
    static final int MASK_H = 270;

    private BackdropOverlay() {}

    /** Overlay opacity over the whole screen as a MASK_W x MASK_H grid. */
    static float[] mask(Profile profile, BackdropParams params) {
        float[] mask = new float[MASK_W * MASK_H];
        for (int y = 0; y < MASK_H; y++) {
            float ny = y / (MASK_H - 1f);
            for (int x = 0; x < MASK_W; x++) {
                mask[y * MASK_W + x] = computeAlpha(profile, x / (MASK_W - 1f), ny,
                        params.edge, params.clear, params.bars, params.title);
            }
        }
        return mask;
    }

    /** Pure JVM-testable overlay alpha formula: 1 - (1 - e) * (1 - k) * (1 - t). */
    public static float computeAlpha(
            Profile p,
            float x,
            float y,
            float edge,
            float clear,
            float bars,
            float title
    ) {
        float dxEdge = (x - p.edgeCx) * p.edgeSx;
        float dyEdge = (y - p.edgeCy) * p.edgeSy;
        float dist = (float) Math.hypot(dxEdge, dyEdge);
        float e = clamp01(edge) * smoothstep(clear * 0.45f, clear * 1.25f, dist);

        float topBar = 1f - smoothstep(p.topStart, p.topEnd, y);
        float botBar = smoothstep(p.botStart, p.botEnd, y);
        float k = clamp01(bars) * Math.max(topBar, botBar);

        float dxTitle = (x - p.titleCx) / p.titleRx;
        float dyTitle = (y - p.titleCy) / p.titleRy;
        float t = clamp01(title) * (float) Math.exp(-(dxTitle * dxTitle + dyTitle * dyTitle));

        return clamp01(1f - (1f - e) * (1f - k) * (1f - t));
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (edge1 <= edge0) return x >= edge1 ? 1f : 0f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
