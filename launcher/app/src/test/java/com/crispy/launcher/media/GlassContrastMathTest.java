package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;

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
    public void guaranteesMinimumContrastForAllOpacitiesStatesAndConsoleGlows() {
        int[] opacities = {0, 25, 50, 65, 85, 100};
        for (int opacity : opacities) {
            for (boolean frosted : new boolean[]{true, false}) {
                for (boolean focused : new boolean[]{true, false}) {
                    // Non-console glass surface (glowColor == 0)
                    GlassContrastMath.Tuning plain = GlassContrastMath.computeSurfaceTuning(
                            frosted, opacity, focused, 0, 0f);
                    float plainContrast = GlassContrastMath.worstCaseContrastWithWhite(plain, 0);
                    assertTrue("Plain contrast failed opacity=" + opacity + " frosted=" + frosted
                            + " focused=" + focused + " ratio=" + plainContrast,
                            plainContrast >= GlassContrastMath.MIN_CONTRAST);
                    if (opacity == 65) {
                        assertTrue("Default 65% plain should target >=7.0, got " + plainContrast,
                                plainContrast >= GlassContrastMath.TARGET_CONTRAST);
                    }

                    // Every console platform glow color (45% focused, 30% neighbors)
                    float reqGlow = focused ? 0.45f : 0.30f;
                    for (ConsolePlatform p : ConsolePlatform.values()) {
                        GlassContrastMath.Tuning t = GlassContrastMath.computeSurfaceTuning(
                                frosted, opacity, focused, p.glowColor, reqGlow);
                        float ratio = GlassContrastMath.worstCaseContrastWithWhite(t, p.glowColor);
                        assertTrue("Console " + p.id + " opacity=" + opacity + " frosted=" + frosted
                                + " focused=" + focused + " ratio=" + ratio,
                                ratio >= GlassContrastMath.MIN_CONTRAST);
                    }
                }
            }
        }
    }

    @Test
    public void matteFallbackDisablesLightAndHalvesConsoleGlow() {
        GlassContrastMath.Tuning off = GlassContrastMath.computeSurfaceTuning(
                false, 65, false, ConsolePlatform.SNES.glowColor, 0.30f);
        assertEquals(0f, off.lightAlpha, 0.0001f);
        assertEquals(0f, off.sheenAlpha, 0.0001f);
        assertEquals(0f, off.topEdgeAlpha, 0.0001f);
        assertEquals(1.0f, off.charcoalAlpha, 0.0001f);
        assertEquals(0.15f, off.effectiveGlowAlpha, 0.001f);

        GlassContrastMath.Tuning onNormal = GlassContrastMath.computeSurfaceTuning(
                true, 65, false, ConsolePlatform.SNES.glowColor, 0.30f);
        GlassContrastMath.Tuning onFocused = GlassContrastMath.computeSurfaceTuning(
                true, 65, true, ConsolePlatform.SNES.glowColor, 0.45f);
        assertEquals(0f, onNormal.topEdgeAlpha, 0.0001f);
        assertEquals(0f, onFocused.topEdgeAlpha, 0.0001f);
        assertEquals(0.10f, onNormal.sheenAlpha, 0.0001f);
        assertTrue(onFocused.lightAlpha > onNormal.lightAlpha);
        assertTrue(onFocused.effectiveGlowAlpha > onNormal.effectiveGlowAlpha);
    }
}
