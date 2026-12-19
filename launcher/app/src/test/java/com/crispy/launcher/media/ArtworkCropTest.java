package com.crispy.launcher.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ArtworkCropTest {

    @Test
    public void centerCropsSteamGridDbHeroTo16By9AndWideGridToCardAspect() {
        // 1920x620 (~3.1:1) hero -> centered 1102x620 at 16:9
        ArtworkCrop.CropRect hero = ArtworkCrop.centerCrop(1920, 620, ArtworkCrop.BACKDROP_ASPECT);
        assertEquals(620, hero.height);
        assertEquals(1102, hero.width);
        assertEquals((1920 - 1102) / 2, hero.left);
        assertEquals(0, hero.top);

        // 920x430 wide grid -> centered 697x430 at 1.62:1
        ArtworkCrop.CropRect grid = ArtworkCrop.centerCrop(920, 430, ArtworkCrop.CARD_ASPECT);
        assertEquals(430, grid.height);
        assertEquals(697, grid.width);
        assertEquals((920 - 697) / 2, grid.left);
        assertEquals(0, grid.top);

        // 4:3 screenshot (800x600) -> centered 800x494 for Card, 800x450 for Backdrop
        ArtworkCrop.CropRect cardShot = ArtworkCrop.centerCrop(800, 600, ArtworkCrop.CARD_ASPECT);
        assertEquals(800, cardShot.width);
        assertEquals(494, cardShot.height);
        assertEquals(0, cardShot.left);
        assertEquals((600 - 494) / 2, cardShot.top);
    }

    @Test
    public void sharpnessFilterAcceptsWideHeroesAndRetroScreenshotsRejectsTinyOrBroken() {
        // SteamGridDB hero (1920x620) passes both slots (no shape rejection!)
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.BACKDROP, 1920, 620, false));
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 1920, 620, false));

        // SteamGridDB wide grids (920x430 and 460x215) pass Card
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 920, 430, false));
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 460, 215, false));

        // 4:3 and square high-res images pass both slots (will be center-cropped)
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 1024, 768, false));
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.BACKDROP, 1024, 768, false));

        // Native Game Boy (160x144) and SNES (256x224) screenshots pass when flagged retro
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 160, 144, true));
        assertTrue(ArtworkCrop.isSharpEnough(ArtworkSlot.BACKDROP, 256, 224, true));
        assertFalse(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 160, 144, false));

        // Broken and tiny images always fail
        assertFalse(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 0, 0, true));
        assertFalse(ArtworkCrop.isSharpEnough(ArtworkSlot.BACKDROP, 320, 180, false));
        assertFalse(ArtworkCrop.isSharpEnough(ArtworkSlot.CARD, 120, 90, false));
    }
}
