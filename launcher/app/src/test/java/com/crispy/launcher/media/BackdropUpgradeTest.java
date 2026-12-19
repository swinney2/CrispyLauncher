package com.crispy.launcher.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class BackdropUpgradeTest {

    @Test
    public void lookPresetsMatchSpecification() {
        BackdropLook cin = BackdropLook.CINEMATIC;
        assertEquals(0.7f, cin.blurPct, 0.001f);
        assertEquals(1.10f, cin.bright, 0.001f);
        assertEquals(0.85f, cin.auto, 0.001f);
        assertEquals(1.50f, cin.color, 0.001f);
        assertEquals(0.70f, cin.bloom, 0.001f);
        assertEquals(3.5f, cin.spreadPct, 0.001f);
        assertEquals(0.30f, cin.cutoff, 0.001f);
        assertEquals(1.00f, cin.edge, 0.001f);
        assertEquals(0.80f, cin.clear, 0.001f);
        assertEquals(0.90f, cin.bars, 0.001f);
        assertEquals(0.65f, cin.title, 0.001f);

        BackdropLook quiet = BackdropLook.QUIETER;
        assertEquals(2.4f, quiet.blurPct, 0.001f);
        assertEquals(0.55f, quiet.bright, 0.001f);
        assertEquals(0.90f, quiet.auto, 0.001f);
        assertEquals(1.30f, quiet.color, 0.001f);
        assertEquals(0.45f, quiet.bloom, 0.001f);
        assertEquals(6.0f, quiet.spreadPct, 0.001f);
        assertEquals(0.40f, quiet.cutoff, 0.001f);
        assertEquals(1.00f, quiet.edge, 0.001f);
        assertEquals(0.62f, quiet.clear, 0.001f);
        assertEquals(0.90f, quiet.bars, 0.001f);
        assertEquals(0.55f, quiet.title, 0.001f);

        BackdropLook glow = BackdropLook.MORE_GLOW;
        assertEquals(1.1f, glow.blurPct, 0.001f);
        assertEquals(1.15f, glow.bright, 0.001f);
        assertEquals(0.75f, glow.auto, 0.001f);
        assertEquals(1.70f, glow.color, 0.001f);
        assertEquals(1.50f, glow.bloom, 0.001f);
        assertEquals(5.0f, glow.spreadPct, 0.001f);
        assertEquals(0.25f, glow.cutoff, 0.001f);
        assertEquals(0.95f, glow.edge, 0.001f);
        assertEquals(0.85f, glow.clear, 0.001f);
        assertEquals(0.85f, glow.bars, 0.001f);
        assertEquals(0.70f, glow.title, 0.001f);

        assertEquals(BackdropLook.CINEMATIC, BackdropLook.fromName("UNKNOWN"));
        assertEquals(BackdropLook.QUIETER, BackdropLook.CINEMATIC.next());
        assertEquals(BackdropLook.MORE_GLOW, BackdropLook.CINEMATIC.prev());
    }

    @Test
    public void autoBrightnessGainMatchesFormulaAndClamps() {
        // Dark image -> clamped at 1.8x, mixed at auto=0.85 -> 1 + (1.8 - 1) * 0.85 = 1.68
        float darkGain = BackdropBlurRenderer.computeAutoGain(0.05f, 0.85f);
        assertEquals(1.68f, darkGain, 0.001f);

        // Bright image -> clamped at 0.35x, mixed at auto=1.0 -> 0.35
        float brightGain = BackdropBlurRenderer.computeAutoGain(0.95f, 1.0f);
        assertEquals(0.35f, brightGain, 0.001f);

        // Neutral auto=0 -> always 1.0
        assertEquals(1.0f, BackdropBlurRenderer.computeAutoGain(0.05f, 0.0f), 0.001f);
    }

    @Test
    public void grayscaleArtGetsTintedByPlatformHue() {
        int w = 8, h = 8;
        int[] gray = new int[w * h];
        for (int i = 0; i < gray.length; i++) {
            gray[i] = 0xFF808080; // mid gray
        }
        // Game Boy dark green tint #161C16
        BackdropParams params = BackdropParams.fromLook(BackdropLook.CINEMATIC, 0xFF161C16, 0f);
        int[] out = BackdropBlurRenderer.processPixels(gray, w, h, params);
        int sample = out[0];
        int r = (sample >> 16) & 0xFF;
        int g = (sample >> 8) & 0xFF;
        int b = sample & 0xFF;
        assertTrue("Expected green channel above red/blue for tinted GB art, got rgb(" + r + "," + g + "," + b + ")",
                g > r && g > b);
    }

    @Test
    public void consoleTintBlendShiftsColorTowardGbaIndigo() {
        int w = 8, h = 8;
        int[] warm = new int[w * h];
        for (int i = 0; i < warm.length; i++) {
            warm[i] = 0xFF886644;
        }
        BackdropParams noBlend = BackdropParams.fromLook(BackdropLook.CINEMATIC, 0xFF181424, 0f);
        BackdropParams halfBlend = BackdropParams.fromLook(BackdropLook.CINEMATIC, 0xFF181424, 0.50f);
        int[] outNone = BackdropBlurRenderer.processPixels(warm, w, h, noBlend);
        int[] outHalf = BackdropBlurRenderer.processPixels(warm, w, h, halfBlend);
        int bNone = outNone[0] & 0xFF;
        int bHalf = outHalf[0] & 0xFF;
        assertTrue("Expected GBA indigo tint blend to lift blue channel", bHalf > bNone);
        assertNotEquals(noBlend.filterCacheKey(), halfBlend.filterCacheKey());
    }

    @Test
    public void bloomAndShadowDeepenMathBehaveCorrectly() {
        assertEquals(0f, BackdropBlurRenderer.smoothstep(0.3f, 0.6f, 0.2f), 0.001f);
        assertEquals(1f, BackdropBlurRenderer.smoothstep(0.3f, 0.6f, 0.7f), 0.001f);
        assertEquals(0.5f, BackdropBlurRenderer.smoothstep(0f, 1f, 0.5f), 0.001f);
        assertEquals(0.75f, BackdropBlurRenderer.screenBlend(0.5f, 0.5f), 0.001f);
        assertEquals(1.0f, BackdropBlurRenderer.screenBlend(0.4f, 1.0f), 0.001f);

        // Bright pixel with bloom > 0 should be >= bloom == 0
        int w = 16, h = 16;
        int[] bright = new int[w * h];
        for (int i = 0; i < bright.length; i++) {
            bright[i] = 0xFFC0C0C0;
        }
        BackdropParams noBloom = new BackdropParams(BackdropLook.CINEMATIC, 0.7f, 1.1f, 0f, 1.0f, 0f, 3.5f, 0.3f, 1f, 0.8f, 0.9f, 0.65f, 0, 0f);
        BackdropParams withBloom = new BackdropParams(BackdropLook.CINEMATIC, 0.7f, 1.1f, 0f, 1.0f, 1.5f, 3.5f, 0.3f, 1f, 0.8f, 0.9f, 0.65f, 0, 0f);
        int p0 = BackdropBlurRenderer.processPixels(bright, w, h, noBloom)[(h / 2) * w + (w / 2)] & 0xFF;
        int p1 = BackdropBlurRenderer.processPixels(bright, w, h, withBloom)[(h / 2) * w + (w / 2)] & 0xFF;
        assertTrue("Expected bloom to brighten center pixel", p1 >= p0);
    }

    @Test
    public void cacheKeyIncludesEveryFilterParameter() {
        BackdropParams base = BackdropParams.fromLook(BackdropLook.CINEMATIC, 0xFF131924, 0f);
        String kBase = base.filterCacheKey();
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, 1.0f, base.bright, base.auto, base.color, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, 0.8f, base.auto, base.color, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, 0.5f, base.color, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, 1.2f, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, base.color, 1.2f, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, base.color, base.bloom, 5.0f, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, base.color, base.bloom, base.spreadPct, 0.5f, base.edge, base.clear, base.bars, base.title, base.tintColor, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, base.color, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, 0xFF181424, base.consoleTintBlend).filterCacheKey());
        assertNotEquals(kBase, new BackdropParams(BackdropLook.CINEMATIC, base.blurPct, base.bright, base.auto, base.color, base.bloom, base.spreadPct, base.cutoff, base.edge, base.clear, base.bars, base.title, base.tintColor, 0.5f).filterCacheKey());
    }

    @Test
    public void overlayMathMatchesProfilesAndEdgeFadePreservesBarsAndTitle() {
        BackdropLook cin = BackdropLook.CINEMATIC;
        // Library corners are near-black (high alpha)
        float corner = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.LIBRARY, 0f, 0f, cin.edge, cin.clear, cin.bars, cin.title);
        assertTrue("Expected dark corner alpha >= 0.95, got " + corner, corner >= 0.95f);

        // Library clear band (around x=0.22, y=0.44) is lighter than corners and title peak
        float clearSpot = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.LIBRARY, 0.25f, 0.44f, cin.edge, cin.clear, cin.bars, cin.title);
        float titlePeak = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.LIBRARY, 0.5f, 0.345f, cin.edge, cin.clear, cin.bars, cin.title);
        assertTrue("Expected title ellipse darker than open art band", titlePeak > clearSpot);

        // Setting edge=0 keeps bars and title protection intact
        float barNoEdge = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.LIBRARY, 0.5f, 0.90f, 0f, cin.clear, cin.bars, cin.title);
        float titleNoEdge = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.LIBRARY, 0.5f, 0.345f, 0f, cin.clear, cin.bars, cin.title);
        assertTrue("Expected bottom bar protection >= 0.90 even when edge=0", barNoEdge >= 0.89f);
        assertTrue("Expected title protection >= 0.65 even when edge=0", titleNoEdge >= 0.64f);

        // Details profile protects right metadata column while leaving left art area clearer
        float detailsLeft = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.DETAILS, 0.28f, 0.46f, cin.edge, cin.clear, cin.bars, cin.title);
        float detailsRight = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.DETAILS, 0.72f, 0.45f, cin.edge, cin.clear, cin.bars, cin.title);
        assertTrue("Expected Details right column darker than left art area", detailsRight > detailsLeft);

        // Home profile protects hero title zone
        float homeTitle = BackdropOverlayView.computeAlpha(BackdropOverlayView.Profile.HOME, 0.5f, 0.31f, cin.edge, cin.clear, cin.bars, cin.title);
        assertTrue("Expected Home title protection >= 0.64", homeTitle >= 0.64f);
    }

    @Test
    public void glassLightPassSmoothsAndCapsPeakLuminance() {
        int srcW = 32, srcH = 18;
        int[] bright = new int[srcW * srcH];
        for (int i = 0; i < bright.length; i++) {
            bright[i] = 0xFFFFFFFF;
        }
        int[] light = BackdropBlurRenderer.processGlassLightPixels(bright, srcW, srcH, 16, 9);
        assertEquals(16 * 9, light.length);
        int capMax = Math.round(GlassContrastMath.GLASS_LIGHT_PEAK_CAP * 255f) + 2;
        for (int px : light) {
            int r = (px >> 16) & 0xFF;
            int g = (px >> 8) & 0xFF;
            int b = px & 0xFF;
            assertTrue("Expected capped red <= " + capMax + ", got " + r, r <= capMax);
            assertTrue("Expected capped green <= " + capMax + ", got " + g, g <= capMax);
            assertTrue("Expected capped blue <= " + capMax + ", got " + b, b <= capMax);
        }
    }
}
