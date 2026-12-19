package com.crispy.launcher.home;

/**
 * Pure geometry and indexing math for CrispyLauncher's 5-card tapered bottom carousel.
 * Separated from Android Views so it can be unit-tested on the JVM.
 */
public final class CarouselMath {

    public static final int VISIBLE_SLOTS = 5;
    public static final int HALF_SLOTS = 2;

    /** Symmetrical scale factors by distance from center (0, 1, 2, 3+). */
    public static final float SCALE_CENTER = 1.00f;
    public static final float SCALE_NEAR = 0.80f;
    public static final float SCALE_FAR = 0.61f;
    public static final float SCALE_OUT = 0.53f;

    /** Split fade curves by distance from center (center, next, outer, offscreen). */
    public static final float GLASS_FADE_CENTER = 1.00f;
    public static final float GLASS_FADE_NEAR = 0.65f;
    public static final float GLASS_FADE_FAR = 0.35f;
    public static final float GLASS_FADE_OUT = 0.00f;

    public static final float CONTENT_FADE_CENTER = 1.00f;
    public static final float CONTENT_FADE_NEAR = 0.76f;
    public static final float CONTENT_FADE_FAR = 0.52f;
    public static final float CONTENT_FADE_OUT = 0.00f;

    public static final float ARTWORK_FADE_CENTER = 1.00f;
    public static final float ARTWORK_FADE_NEAR = 0.81f;
    public static final float ARTWORK_FADE_FAR = OneLightTokens.CARD_SIDE_LIGHT;
    public static final float ARTWORK_FADE_OUT = 0.00f;

    /** Legacy aliases matching icon/label fade curve. */
    public static final float ALPHA_CENTER = CONTENT_FADE_CENTER;
    public static final float ALPHA_NEAR = CONTENT_FADE_NEAR;
    public static final float ALPHA_FAR = CONTENT_FADE_FAR;
    public static final float ALPHA_OUT = CONTENT_FADE_OUT;

    private CarouselMath() {}

    /**
     * Step an index by delta. Wraps cleanly when count >= 3; clamps when count is 1 or 2
     * so small lists do not duplicate the same card across multiple visible slots.
     */
    public static int stepIndex(int current, int count, int delta) {
        if (count <= 0) return 0;
        if (count < 3) {
            int next = current + delta;
            if (next < 0) return 0;
            if (next >= count) return count - 1;
            return next;
        }
        return ((current + delta) % count + count) % count;
    }

    /**
     * Resolve the item index for a relative slot offset (-2..+2) around centerIndex.
     * Returns -1 if that slot should be empty (when count < VISIBLE_SLOTS and wrapping would duplicate).
     */
    public static int resolveSlotIndex(int centerIndex, int slotOffset, int count) {
        if (count <= 0) return -1;
        if (count >= VISIBLE_SLOTS) {
            return ((centerIndex + slotOffset) % count + count) % count;
        }
        int candidate = centerIndex + slotOffset;
        if (candidate < 0 || candidate >= count) return -1;
        return candidate;
    }

    /**
     * Smoothly interpolated scale factor for a fractional distance from center (|offset|).
     */
    public static float scaleForDistance(float absDist) {
        if (absDist <= 0f) return SCALE_CENTER;
        if (absDist <= 1f) return lerp(SCALE_CENTER, SCALE_NEAR, absDist);
        if (absDist <= 2f) return lerp(SCALE_NEAR, SCALE_FAR, absDist - 1f);
        if (absDist <= 3f) return lerp(SCALE_FAR, SCALE_OUT, absDist - 2f);
        return SCALE_OUT;
    }

    /** Smoothly interpolated glass surface & console glow fade factor for |offset|. */
    public static float glassFadeForDistance(float absDist) {
        return fadeCurve(absDist, GLASS_FADE_CENTER, GLASS_FADE_NEAR, GLASS_FADE_FAR, GLASS_FADE_OUT);
    }

    /** Smoothly interpolated icon & label fade factor for |offset|. */
    public static float contentFadeForDistance(float absDist) {
        return fadeCurve(absDist, CONTENT_FADE_CENTER, CONTENT_FADE_NEAR, CONTENT_FADE_FAR, CONTENT_FADE_OUT);
    }

    /** Smoothly interpolated artwork card fade factor for |offset|. */
    public static float artworkFadeForDistance(float absDist) {
        return fadeCurve(absDist, ARTWORK_FADE_CENTER, ARTWORK_FADE_NEAR, ARTWORK_FADE_FAR, ARTWORK_FADE_OUT);
    }

    /**
     * Smoothly interpolated alpha/brightness factor for a fractional distance from center (|offset|).
     */
    public static float alphaForDistance(float absDist) {
        return contentFadeForDistance(absDist);
    }

    private static float fadeCurve(float absDist, float c, float n, float f, float o) {
        if (absDist <= 0f) return c;
        if (absDist <= 1f) return lerp(c, n, absDist);
        if (absDist <= 2f) return lerp(n, f, absDist - 1f);
        if (absDist <= 3f) return lerp(f, o, absDist - 2f);
        return o;
    }

    /**
     * Compute the center-slot card width that allows all 5 tapered cards + 4 gaps + focus stroke
     * to fit cleanly inside availableWidth without clipping.
     */
    public static float computeCenterCardWidth(float availableWidth, float gapPx, float strokePadPx) {
        if (availableWidth <= 0f) return 0f;
        // Total width of 5 cards = W * (SCALE_FAR + SCALE_NEAR + SCALE_CENTER + SCALE_NEAR + SCALE_FAR)
        float weightSum = SCALE_CENTER + 2f * SCALE_NEAR + 2f * SCALE_FAR;
        float usable = Math.max(0f, availableWidth - 4f * gapPx - 2f * strokePadPx);
        return usable / weightSum;
    }

    /**
     * Compute horizontal center offset from carousel center for a fractional slot position.
     * Integrates exact tapered card widths and gaps so spacing between adjacent cards stays uniform.
     */
    public static float centerOffsetX(float slotPos, float centerCardWidth, float gapPx) {
        if (slotPos == 0f) return 0f;
        float sign = slotPos < 0f ? -1f : 1f;
        float abs = Math.abs(slotPos);
        // Discrete anchor centers for integer slots 0, 1, 2, 3
        float w0 = centerCardWidth * SCALE_CENTER;
        float w1 = centerCardWidth * SCALE_NEAR;
        float w2 = centerCardWidth * SCALE_FAR;
        float w3 = centerCardWidth * SCALE_OUT;

        float x1 = (w0 + w1) * 0.5f + gapPx;
        float x2 = x1 + (w1 + w2) * 0.5f + gapPx;
        float x3 = x2 + (w2 + w3) * 0.5f + gapPx;

        float mag;
        if (abs <= 1f) {
            mag = lerp(0f, x1, abs);
        } else if (abs <= 2f) {
            mag = lerp(x1, x2, abs - 1f);
        } else {
            mag = lerp(x2, x3, Math.min(1f, abs - 2f));
        }
        return sign * mag;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
