package com.crispy.launcher.home;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CarouselMathTest {

    @Test
    public void taperScalesAndAlphasAreSymmetricAndMonotonic() {
        assertEquals(CarouselMath.SCALE_CENTER, CarouselMath.scaleForDistance(0f), 0.0001f);
        assertEquals(CarouselMath.SCALE_NEAR, CarouselMath.scaleForDistance(1f), 0.0001f);
        assertEquals(CarouselMath.SCALE_FAR, CarouselMath.scaleForDistance(2f), 0.0001f);
        assertTrue(CarouselMath.SCALE_CENTER > CarouselMath.SCALE_NEAR);
        assertTrue(CarouselMath.SCALE_NEAR > CarouselMath.SCALE_FAR);

        assertEquals(CarouselMath.ALPHA_CENTER, CarouselMath.alphaForDistance(0f), 0.0001f);
        assertEquals(CarouselMath.ALPHA_NEAR, CarouselMath.alphaForDistance(1f), 0.0001f);
        assertEquals(CarouselMath.ALPHA_FAR, CarouselMath.alphaForDistance(2f), 0.0001f);
        assertTrue(CarouselMath.ALPHA_CENTER > CarouselMath.ALPHA_NEAR);
        assertTrue(CarouselMath.ALPHA_NEAR > CarouselMath.ALPHA_FAR);
    }

    @Test
    public void fiveTaperedCardsFitInsideAvailableWidthWithoutClipping() {
        // 1920x1080 @ 2x density = 960dp wide; minus 2 * 48dp safe area = 864dp available.
        float available = 864f;
        float gap = 16f;
        float strokePad = 4f;
        float centerW = CarouselMath.computeCenterCardWidth(available, gap, strokePad);
        assertTrue(centerW > 100f);

        float farLeftEdge = CarouselMath.centerOffsetX(-2f, centerW, gap) - (centerW * CarouselMath.SCALE_FAR) * 0.5f;
        float farRightEdge = CarouselMath.centerOffsetX(2f, centerW, gap) + (centerW * CarouselMath.SCALE_FAR) * 0.5f;
        float totalSpan = farRightEdge - farLeftEdge;
        assertEquals(available - 2f * strokePad, totalSpan, 0.01f);
        assertEquals(-farLeftEdge, farRightEdge, 0.01f);
    }

    @Test
    public void stepIndexWrapsForThreeOrMoreAndClampsForSmallLists() {
        assertEquals(4, CarouselMath.stepIndex(0, 5, -1));
        assertEquals(0, CarouselMath.stepIndex(4, 5, 1));
        assertEquals(2, CarouselMath.stepIndex(0, 3, -1));

        assertEquals(0, CarouselMath.stepIndex(0, 2, -1));
        assertEquals(1, CarouselMath.stepIndex(1, 2, 1));
        assertEquals(0, CarouselMath.stepIndex(0, 1, 1));
        assertEquals(0, CarouselMath.stepIndex(0, 0, 1));
    }

    @Test
    public void resolveSlotIndexWrapsForFivePlusAndLeavesOuterSlotsEmptyForSmallerLists() {
        assertEquals(3, CarouselMath.resolveSlotIndex(0, -2, 5));
        assertEquals(4, CarouselMath.resolveSlotIndex(0, -1, 5));
        assertEquals(0, CarouselMath.resolveSlotIndex(0, 0, 5));
        assertEquals(1, CarouselMath.resolveSlotIndex(0, 1, 5));
        assertEquals(2, CarouselMath.resolveSlotIndex(0, 2, 5));

        assertEquals(-1, CarouselMath.resolveSlotIndex(0, -1, 2));
        assertEquals(0, CarouselMath.resolveSlotIndex(0, 0, 2));
        assertEquals(1, CarouselMath.resolveSlotIndex(0, 1, 2));
        assertEquals(-1, CarouselMath.resolveSlotIndex(0, 2, 2));
    }
}
