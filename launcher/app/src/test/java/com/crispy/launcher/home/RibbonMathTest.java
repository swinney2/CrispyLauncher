package com.crispy.launcher.home;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RibbonMathTest {

    private static final int[] ROW_SIZES = {1, 2, 4, 5, 6, 16};
    private static final long FRAME = 16_666_667L;

    @Test
    public void everyRowSizeSlidesSmoothlyToTheSelectedTileInBothDirections() {
        for (int count : ROW_SIZES) {
            for (int delta : new int[]{1, -1}) {
                CarouselSlide slide = CarouselSlide.at(0);
                long now = 1_000_000_000L;
                float light = 0f;
                for (int press = 0; press < count * 2 + 1; press++) {
                    int next = CarouselMath.stepIndex(slide.selectedIndex, count, delta);
                    if (next == slide.selectedIndex) continue;
                    String at = "count " + count + " press " + press;
                    float before = slide.positionAt(now);
                    slide = slide.stepTo(next, delta, count, now);
                    // A new slide starts exactly where the old one was (a whole lap apart is the same place).
                    assertEquals(at, 0f, lapDistance(before, slide.positionAt(now), count), 0.001f);
                    // Interrupt every slide early, like a held button.
                    for (int f = 0; f < 6; f++) {
                        now += FRAME;
                        float nextLight = RibbonMath.followLight(light, slide.positionAt(now), count, 1f / 60f);
                        assertTrue(at + " light jumped", lapDistance(light, nextLight, count) < 1.5f);
                        light = nextLight;
                    }
                }
                long end = now + CarouselSlide.RIBBON_SLIDE_NANOS;
                assertFalse(slide.isMovingAt(end));
                assertEquals(slide.selectedIndex, slide.positionAt(end), 0f);
                for (int f = 0; f < 60; f++) {
                    light = RibbonMath.followLight(light, slide.selectedIndex, count, 1f / 60f);
                }
                assertEquals("light settles, count " + count, slide.selectedIndex, light, 0f);
            }
        }
    }

    @Test
    public void shortRowsStayInsideTheirEndsAndLongRowsLoop() {
        for (int count : ROW_SIZES) {
            assertEquals(count >= 5, RibbonMath.wraps(count));
            int next = CarouselMath.stepIndex(count - 1, count, 1);
            if (count >= 5 || next == count - 1) continue;
            CarouselSlide slide = CarouselSlide.at(count - 1).stepTo(next, 1, count, 0L);
            for (long t = 0; t <= CarouselSlide.RIBBON_SLIDE_NANOS; t += FRAME) {
                float pos = slide.positionAt(t);
                assertTrue("count " + count + " pos " + pos, pos >= 0f && pos <= count - 1);
            }
        }
        assertEquals(1f, CarouselSlide.at(15).stepTo(0, 1, 16, 5L).startOffset, 0f);
        assertEquals(-3f, CarouselSlide.at(3).stepTo(0, 1, 4, 5L).startOffset, 0f);
    }

    @Test
    public void slideIsCubicEaseOutOverConfiguredSlideDuration() {
        CarouselSlide s = CarouselSlide.at(0).stepTo(1, 1, 16, 0L);
        long dur = CarouselSlide.RIBBON_SLIDE_NANOS;
        assertEquals(1f, s.offsetAt(0L), 0f);
        assertEquals(0.125f, s.offsetAt(dur / 2L), 0.0001f);
        assertTrue(s.isMovingAt(dur - 1L));
        assertFalse(s.isMovingAt(dur));
    }

    @Test
    public void slotTablesMatchTheCarouselAndAddOneMoreSlot() {
        float centerW = CarouselMath.computeCenterCardWidth(864f, 16f, 4f);
        float[] x = RibbonMath.slotOffsetsPercent(centerW, 16f, 960f);
        float[] k = RibbonMath.slotScales();
        assertEquals(5, x.length);
        for (int i = 0; i < 4; i++) {
            assertEquals(CarouselMath.centerOffsetX(i, centerW, 16f) / 9.6f, x[i], 0.001f);
            assertEquals(CarouselMath.scaleForDistance(i), k[i], 0f);
        }
        assertEquals(0.46f, k[4], 0f);
        for (int i = 1; i < 5; i++) assertTrue("tiles keep shrinking outward", k[i] < k[i - 1]);
        for (int i = 1; i < 5; i++) assertTrue(x[i] > x[i - 1]);
        assertTrue("slot 4 must lie past the screen edge", x[4] > 50f);
    }

    @Test
    public void tileColorsAreLinearAndPaddedForEveryRowSize() {
        for (int count : ROW_SIZES) {
            int[] argb = new int[count];
            Arrays.fill(argb, 0xFFFF8000);
            float[] rgb = RibbonMath.linearColors(argb);
            assertEquals(48, rgb.length);
            int last = (count - 1) * 3;
            assertEquals(1f, rgb[last], 0.0001f);
            assertEquals(Math.pow(128 / 255.0, 2.2), rgb[last + 1], 0.0001);
            assertEquals(0f, rgb[last + 2], 0f);
            if (count < 16) assertEquals(0f, rgb[last + 3], 0f);
        }
    }

    private static float lapDistance(float a, float b, int count) {
        float d = a - b;
        return Math.abs(RibbonMath.wraps(count) ? d - count * Math.round(d / count) : d);
    }
}
