package com.crispy.launcher.media;

/**
 * Independent visual artwork slots for a game.
 * Manual picker choices and pinned overrides are center-cropped to each slot's targetAspect
 * instead of being rejected for shape; only broken or too-small images are hidden.
 */
public enum ArtworkSlot {
    CARD("card", ArtworkCrop.CARD_ASPECT, 1.40f, 2.20f),
    BACKDROP("backdrop", ArtworkCrop.BACKDROP_ASPECT, 1.30f, 2.35f);

    public final String key;
    public final float targetAspect;
    public final float minManualAspect;
    public final float maxManualAspect;

    ArtworkSlot(String key, float targetAspect, float minManualAspect, float maxManualAspect) {
        this.key = key;
        this.targetAspect = targetAspect;
        this.minManualAspect = minManualAspect;
        this.maxManualAspect = maxManualAspect;
    }

    public boolean isSharpEnough(int width, int height, boolean isRetroScreenshot) {
        return ArtworkCrop.isSharpEnough(this, width, height, isRetroScreenshot);
    }

    /** Legacy aspect-band helper retained for compatibility checks. */
    public boolean fitsManual(int width, int height) {
        return height > 0
                && width >= minManualAspect * height
                && width <= maxManualAspect * height;
    }
}
