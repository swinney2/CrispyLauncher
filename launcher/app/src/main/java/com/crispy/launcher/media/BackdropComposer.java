package com.crispy.launcher.media;

/**
 * Pure JVM-testable last step of the backdrop: enlarges the small filtered picture, darkens it
 * with the overlay, and rounds to 8 bits once, at final pixel size. Everything before that
 * rounding stays in float, and the noise is added at 1:1, so smooth gradients show no bands.
 */
final class BackdropComposer {

    private BackdropComposer() {}

    /** Small filtered picture, one 0..1 float plane per channel. */
    static final class Image {
        final int width;
        final int height;
        final float[][] rgb;

        Image(int width, int height, float[][] rgb) {
            this.width = width;
            this.height = height;
            this.rgb = rgb;
        }

        static Image solid(int color) {
            return new Image(1, 1, new float[][]{
                    {((color >> 16) & 0xFF) / 255f}, {((color >> 8) & 0xFF) / 255f}, {(color & 0xFF) / 255f}});
        }
    }

    /**
     * Writes rows [top, bottom) of the outW x outH picture into out, starting at index 0.
     *
     * @param mask overlay opacity grid, maskW x maskH, covering the picture edge to edge
     */
    static void composeRows(Image image, float[] mask, int maskW, int maskH,
                            int outW, int outH, int top, int bottom, int[] out) {
        int[] imageX = new int[outW];
        float[] imageFx = new float[outW];
        int[] maskX = new int[outW];
        float[] maskFx = new float[outW];
        for (int x = 0; x < outW; x++) {
            float u = (x + 0.5f) / outW;
            split(u * image.width - 0.5f, image.width, x, imageX, imageFx);
            split(u * (maskW - 1), maskW, x, maskX, maskFx);
        }
        // Each row is blended vertically first, with one spare column so x + 1 is always valid.
        float[][] row = new float[3][image.width + 1];
        float[] maskRow = new float[maskW + 1];
        int[] at = new int[1];
        float[] frac = new float[1];
        float[] dark = {
                (BackdropOverlay.RGB >> 16) & 0xFF, (BackdropOverlay.RGB >> 8) & 0xFF, BackdropOverlay.RGB & 0xFF};

        int o = 0;
        for (int y = top; y < bottom; y++) {
            float v = (y + 0.5f) / outH;
            split(v * image.height - 0.5f, image.height, 0, at, frac);
            for (int c = 0; c < 3; c++) {
                blendRows(image.rgb[c], image.width, image.height, at[0], frac[0], 255f, row[c]);
            }
            split(v * (maskH - 1), maskH, 0, at, frac);
            blendRows(mask, maskW, maskH, at[0], frac[0], 1f, maskRow);

            float[] red = row[0];
            float[] green = row[1];
            float[] blue = row[2];
            int seed = (y + 1) * 0x9E3779B1;
            int previous = 0x15555555;
            for (int x = 0; x < outW; x++) {
                int mi = maskX[x];
                float a = maskRow[mi] + (maskRow[mi + 1] - maskRow[mi]) * maskFx[x];
                float keep = 1f - a;
                int i = imageX[x];
                float f = imageFx[x];

                // One xorshift step holds three 10-bit random numbers. The difference of two
                // neighbors is triangular noise of +-1 level with no slow, visible component.
                seed ^= seed << 13;
                seed ^= seed >>> 17;
                seed ^= seed << 5;
                float r = (red[i] + (red[i + 1] - red[i]) * f) * keep + dark[0] * a
                        + ((seed >>> 2 & 1023) - (previous >>> 2 & 1023)) * (1f / 1024f);
                float g = (green[i] + (green[i + 1] - green[i]) * f) * keep + dark[1] * a
                        + ((seed >>> 12 & 1023) - (previous >>> 12 & 1023)) * (1f / 1024f);
                float b = (blue[i] + (blue[i + 1] - blue[i]) * f) * keep + dark[2] * a
                        + ((seed >>> 22) - (previous >>> 22)) * (1f / 1024f);
                previous = seed;
                out[o++] = 0xFF000000 | toByte(r) << 16 | toByte(g) << 8 | toByte(b);
            }
        }
    }

    /** Splits a sample position into the left neighbor and the fraction toward the right one. */
    private static void split(float position, int size, int slot, int[] index, float[] fraction) {
        float p = Math.max(0f, Math.min(size - 1f, position));
        int i = (int) p;
        index[slot] = i;
        fraction[slot] = p - i;
    }

    private static void blendRows(float[] plane, int w, int h, int y, float f, float scale, float[] out) {
        int upper = y * w;
        int lower = Math.min(h - 1, y + 1) * w;
        for (int x = 0; x < w; x++) {
            out[x] = (plane[upper + x] + (plane[lower + x] - plane[upper + x]) * f) * scale;
        }
        out[w] = out[w - 1];
    }

    private static int toByte(float level) {
        int v = (int) (level + 0.5f);
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
