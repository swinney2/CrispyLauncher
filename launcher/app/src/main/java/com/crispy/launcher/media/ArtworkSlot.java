package com.crispy.launcher.media;

/**
 * Independent visual artwork slots for a game, each with its own manual aspect-ratio band.
 */
public enum ArtworkSlot {
    CARD("card", 1.40f, 2.20f),
    BACKDROP("backdrop", 1.30f, 2.35f);

    public final String key;
    public final float minManualAspect;
    public final float maxManualAspect;

    ArtworkSlot(String key, float minManualAspect, float maxManualAspect) {
        this.key = key;
        this.minManualAspect = minManualAspect;
        this.maxManualAspect = maxManualAspect;
    }

    public boolean fitsManual(int width, int height) {
        return height > 0
                && width >= minManualAspect * height
                && width <= maxManualAspect * height;
    }
}
