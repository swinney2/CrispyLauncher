package com.crispy.launcher.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GlassContrastMathTest {

    @Test
    public void computesStandardWcagContrastRatios() {
        assertEquals(21.0f, GlassContrastMath.contrastWithWhite(0xFF000000), 0.05f);
        assertEquals(1.0f, GlassContrastMath.contrastWithWhite(0xFFFFFFFF), 0.01f);
        assertEquals(0.0, GlassContrastMath.relativeLuminance(0xFF000000), 0.0001);
        assertEquals(1.0, GlassContrastMath.relativeLuminance(0xFFFFFFFF), 0.0001);
    }

    @Test
    public void surfacesUseTheApprovedNeutralCharcoal() {
        assertEquals(0xFF131417, GlassContrastMath.PANEL_ARGB);
        assertEquals(0xFF1B1D21, GlassContrastMath.FOCUSED_ARGB);
        int card = GlassContrastMath.cardFill(true, 65);
        assertEquals(0x17191D, card & 0xFFFFFF);
        assertEquals(0.85f, (card >>> 24) / 255f, 0.005f);
    }

    @Test
    public void matteModeMakesCardsSolid() {
        for (int opacity : new int[]{0, 65, 100}) {
            assertEquals(0xFF17191D, GlassContrastMath.cardFill(false, opacity));
        }
    }

    @Test
    public void surfaceOpacityStillChangesCards() {
        assertTrue(GlassContrastMath.cardFill(true, 0) >>> 24 < GlassContrastMath.cardFill(true, 65) >>> 24);
        assertTrue(GlassContrastMath.cardFill(true, 65) >>> 24 < GlassContrastMath.cardFill(true, 100) >>> 24);
    }

    @Test
    public void whiteLabelsStayReadableAtEveryOpacity() {
        assertTrue(GlassContrastMath.contrastWithWhite(GlassContrastMath.PANEL_ARGB) >= GlassContrastMath.MIN_CONTRAST);
        assertTrue(GlassContrastMath.contrastWithWhite(GlassContrastMath.FOCUSED_ARGB) >= GlassContrastMath.MIN_CONTRAST);
        int brightBackdrop = 0xFFC7C7C7; // Brighter than any backdrop behind the dark overlay
        for (int opacity = 0; opacity <= 100; opacity++) {
            int fill = GlassContrastMath.cardFill(true, opacity);
            int seen = GlassContrastMath.compositeOver(fill, (fill >>> 24) / 255f, brightBackdrop);
            float ratio = GlassContrastMath.contrastWithWhite(seen);
            assertTrue("opacity=" + opacity + " ratio=" + ratio, ratio >= GlassContrastMath.MIN_CONTRAST);
        }
    }
}
