package com.crispy.launcher.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

public class BackdropComposerTest {

    private static final int W = 1920;
    private static final int H = 1080;
    private static final float[] CLEAR = new float[4];

    /** A very dark left-to-right ramp, the case that shows bands most easily. */
    private static BackdropComposer.Image darkRamp(float from, float to) {
        int w = 320;
        int h = 180;
        float[] plane = new float[w * h];
        for (int i = 0; i < plane.length; i++) {
            plane[i] = (from + (to - from) * (i % w) / (w - 1f)) / 255f;
        }
        return new BackdropComposer.Image(w, h, new float[][]{plane, plane, plane});
    }

    private static int[] compose(BackdropComposer.Image image, float[] mask, int mw, int mh, int top, int bottom) {
        int[] out = new int[W * (bottom - top)];
        BackdropComposer.composeRows(image, mask, mw, mh, W, H, top, bottom, out);
        return out;
    }

    private static double mean(int[] pixels, int x0, int x1, int rows, int shift) {
        double sum = 0;
        for (int y = 0; y < rows; y++) {
            for (int x = x0; x < x1; x++) sum += (pixels[y * W + x] >> shift) & 0xFF;
        }
        return sum / (rows * (double) (x1 - x0));
    }

    @Test
    public void darkGradientHasNoSteps() {
        // 8 levels over the whole width: without noise these would be eight 240 px wide bands.
        int rows = 64;
        int[] out = compose(darkRamp(6f, 14f), CLEAR, 2, 2, 500, 500 + rows);
        for (int shift = 0; shift <= 16; shift += 8) {
            for (int x = 16; x + 48 < W; x += 32) {
                double expected = 6.0 + 8.0 * (((x + 16) / (double) W) * 320 - 0.5) / 319;
                assertEquals("channel " + shift + " x=" + x, expected, mean(out, x, x + 32, rows, shift), 0.08);
            }
        }
    }

    @Test
    public void overlayGradientHasNoSteps() {
        // A flat dark color under a slowly changing overlay, as on rows with no artwork.
        int color = 0xFF191324;
        float[] mask = {0.2f, 0.9f, 0.2f, 0.9f};
        int rows = 64;
        int[] out = compose(BackdropComposer.Image.solid(color), mask, 2, 2, 0, rows);
        for (int x = 0; x + 32 <= W; x += 32) {
            double a = 0.2 + 0.7 * (x + 16) / W;
            assertEquals(0x19 * (1 - a) + 0x04 * a, mean(out, x, x + 32, rows, 16), 0.08);
            assertEquals(0x24 * (1 - a) + 0x0D * a, mean(out, x, x + 32, rows, 0), 0.08);
        }
    }

    @Test
    public void noiseStaysWithinOneLevelAndNeverFormsBlotches() {
        int[] out = compose(BackdropComposer.Image.solid(0xFF141414), CLEAR, 2, 2, 0, 64);
        for (int pixel : out) {
            assertTrue(Math.abs((pixel & 0xFF) - 0x14) <= 1);
        }
        // The old picture repeated one rounded value over about 6 x 6 pixels. Here any such patch
        // averages out to the true color.
        for (int y = 0; y + 6 <= 60; y += 6) {
            for (int x = 0; x + 6 <= W; x += 6) {
                double sum = 0;
                for (int dy = 0; dy < 6; dy++) {
                    for (int dx = 0; dx < 6; dx++) sum += out[(y + dy) * W + x + dx] & 0xFF;
                }
                assertEquals(0x14, sum / 36, 0.5);
            }
        }
    }

    @Test
    public void stripsJoinWithoutSeams() {
        BackdropComposer.Image image = darkRamp(6f, 60f);
        float[] mask = {0.1f, 0.4f, 0.8f, 0.6f};
        int[] whole = compose(image, mask, 2, 2, 100, 160);
        int[] lower = compose(image, mask, 2, 2, 130, 160);
        assertArrayEquals(lower, java.util.Arrays.copyOfRange(whole, 30 * W, 60 * W));
    }

    @Test
    public void fullOverlayShowsOnlyTheOverlayColor() {
        int[] out = compose(BackdropComposer.Image.solid(0xFFFFFFFF), new float[]{1f, 1f, 1f, 1f}, 2, 2, 0, 16);
        assertEquals(0x04, mean(out, 0, W, 16, 16), 0.05);
        assertEquals(0x07, mean(out, 0, W, 16, 8), 0.05);
        assertEquals(0x0D, mean(out, 0, W, 16, 0), 0.05);
    }
}
