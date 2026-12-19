package com.crispy.launcher.media;

import android.graphics.Bitmap;

/**
 * Pure centered-crop geometry and minimum sharpness rules shared by the Artwork Picker
 * and pinned image rendering so previews match what gets displayed 1:1.
 */
public final class ArtworkCrop {

    /** Matches TaperedCarouselView card aspect (1 / 0.618) and picker tile (188 / 116). */
    public static final float CARD_ASPECT = 1.62f;
    /** Matches full-screen TV backdrop (1920 / 1080). */
    public static final float BACKDROP_ASPECT = 16f / 9f;

    public static final class CropRect {
        public final int left;
        public final int top;
        public final int width;
        public final int height;

        public CropRect(int left, int top, int width, int height) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
        }
    }

    private ArtworkCrop() {}

    public static float aspectFor(ArtworkSlot slot) {
        return slot == ArtworkSlot.BACKDROP ? BACKDROP_ASPECT : CARD_ASPECT;
    }

    /** Centered crop rectangle inside (srcW, srcH) matching targetAspect. */
    public static CropRect centerCrop(int srcW, int srcH, float targetAspect) {
        if (srcW <= 0 || srcH <= 0 || targetAspect <= 0f) {
            return new CropRect(0, 0, Math.max(0, srcW), Math.max(0, srcH));
        }
        int cropW = Math.min(srcW, Math.max(1, Math.round(srcH * targetAspect)));
        int cropH = Math.min(srcH, Math.max(1, Math.round(srcW / targetAspect)));
        int left = Math.max(0, (srcW - cropW) / 2);
        int top = Math.max(0, (srcH - cropH) / 2);
        return new CropRect(left, top, cropW, cropH);
    }

    /**
     * Checks whether a candidate image is sharp enough after center-cropping to the slot.
     * Never rejects images for aspect ratio alone — only broken or too-small images.
     */
    public static boolean isSharpEnough(ArtworkSlot slot, int srcW, int srcH, boolean isRetroScreenshot) {
        if (slot == null || srcW <= 0 || srcH <= 0) return false;
        if (isRetroScreenshot) {
            // Native GB (160x144), GBA (240x160), SNES (256x224), PSX (320x240) screenshots.
            return srcW >= 160 && srcH >= 120;
        }
        CropRect r = centerCrop(srcW, srcH, aspectFor(slot));
        if (slot == ArtworkSlot.CARD) {
            return srcW >= 240 && srcH >= 120 && r.width >= 220 && r.height >= 120;
        }
        return srcW >= 480 && srcH >= 200 && r.width >= 400 && r.height >= 220;
    }

    /** Returns true if the bitmap's aspect is already within 5% of targetAspect. */
    public static boolean matchesAspect(int width, int height, float targetAspect) {
        if (width <= 0 || height <= 0 || targetAspect <= 0f) return false;
        float actual = (float) width / height;
        float diff = Math.abs(actual - targetAspect) / targetAspect;
        return diff <= 0.05f;
    }

    /** Returns a centered-cropped Bitmap matching targetAspect (recycles src if a copy is made). */
    public static Bitmap cropBitmap(Bitmap src, float targetAspect) {
        if (src == null || src.isRecycled()) return src;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0 || matchesAspect(w, h, targetAspect)) return src;
        CropRect r = centerCrop(w, h, targetAspect);
        if (r.width <= 0 || r.height <= 0) return src;
        if (r.left == 0 && r.top == 0 && r.width == w && r.height == h) return src;
        Bitmap cropped = Bitmap.createBitmap(src, r.left, r.top, r.width, r.height);
        if (cropped != src) {
            src.recycle();
        }
        return cropped;
    }
}
