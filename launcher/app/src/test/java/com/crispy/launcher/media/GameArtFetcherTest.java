package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GameArtFetcherTest {

    @Test
    public void buildsValidGitHubRawLibretroUrlsWithFallbacks() {
        assertEquals(
                "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Super_Nintendo_Entertainment_System/master/Named_Snaps/Super%20Mario%20World%20(USA).png",
                GameArtFetcher.snapshotUrlFor(ConsolePlatform.SNES, "Super Mario World (USA).sfc")
        );
        assertEquals(
                "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Color/master/Named_Snaps/Pokemon%20-%20Crystal%20Version%20(USA,%20Europe)%20(Rev%201).png",
                GameArtFetcher.snapshotUrlFor(ConsolePlatform.GBC, "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")
        );
        List<String> candidates = GameArtFetcher.remoteCandidateUrlsFor(
                ConsolePlatform.GBC,
                "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc"
        );
        assertTrue(candidates.contains(
                "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Color/master/Named_Snaps/Pokemon%20-%20Crystal%20Version%20(USA,%20Europe).png"));
        for (String url : candidates) assertTrue(url.contains("/Named_Snaps/"));
    }

    @Test public void avoidsBrightBackgroundsButKeepsSmallHighlights() {
        assertTrue(GameArtFetcher.tooBright(20500, 75, 100));
        assertTrue(GameArtFetcher.tooBright(9000, 25, 100));
        assertTrue(!GameArtFetcher.tooBright(8000, 3, 100));
    }

    @Test public void prefersPublisherBannersAndRejectsPoorFits() {
        GameEntry game = new GameEntry("id", ConsolePlatform.SNES, "Super Metroid",
                "Super Metroid (Japan, USA) (En,Ja).sfc", null, 0);
        List<String> urls = GameArtFetcher.candidateUrlsFor(game);
        assertTrue(urls.get(0).contains("H2x1_SNES_SuperMetroid"));
        for (String url : urls) assertTrue(!url.contains("/Named_Snaps/"));
        assertTrue(GameArtFetcher.fitsLandscape(1280, 640));
        assertTrue(GameArtFetcher.fitsLandscape(1920, 1080));
        assertTrue(!GameArtFetcher.fitsLandscape(700, 500));
        assertTrue(!GameArtFetcher.fitsLandscape(350, 500));
        assertTrue(!GameArtFetcher.fitsLandscape(3000, 1000));
    }

    @Test
    public void enforcesPerSlotManualAspectRatioBands() {
        // 16:9, 2:1, and Steam-proportioned banners pass both CARD (1.40-2.20) and BACKDROP (1.30-2.35)
        assertTrue(ArtworkSlot.CARD.fitsManual(1920, 1080));
        assertTrue(ArtworkSlot.BACKDROP.fitsManual(1920, 1080));
        assertTrue(ArtworkSlot.CARD.fitsManual(1280, 640));
        assertTrue(ArtworkSlot.BACKDROP.fitsManual(1280, 640));
        assertTrue(ArtworkSlot.CARD.fitsManual(460, 215));
        assertTrue(ArtworkSlot.BACKDROP.fitsManual(460, 215));

        // 4:3 (1.33) fails CARD, passes BACKDROP
        assertTrue(!ArtworkSlot.CARD.fitsManual(800, 600));
        assertTrue(ArtworkSlot.BACKDROP.fitsManual(800, 600));

        // 2.35:1 fails CARD (max 2.20), passes BACKDROP (max 2.35)
        assertTrue(!ArtworkSlot.CARD.fitsManual(2350, 1000));
        assertTrue(ArtworkSlot.BACKDROP.fitsManual(2350, 1000));

        // Skinny marquee (760x140) and portrait (600x800) fail both
        assertTrue(!ArtworkSlot.CARD.fitsManual(760, 140));
        assertTrue(!ArtworkSlot.BACKDROP.fitsManual(760, 140));
        assertTrue(!ArtworkSlot.CARD.fitsManual(600, 800));
        assertTrue(!ArtworkSlot.BACKDROP.fitsManual(600, 800));
    }

    @Test
    public void sanitizesLibretroReservedCharacters() {
        assertEquals("Mario _ Luigi - Superstar Saga (USA)",
                GameArtFetcher.sanitizeLibretroName("Mario & Luigi - Superstar Saga (USA)"));
        assertEquals("Zelda_ Link's Awakening",
                GameArtFetcher.sanitizeLibretroName("Zelda: Link's Awakening"));
        assertNull(GameArtFetcher.snapshotUrlFor(null, "test.sfc"));
        assertNull(GameArtFetcher.snapshotUrlFor(ConsolePlatform.SNES, ""));
    }

    @Test
    public void autoCandidatesAndSignatureAreUnchangedByPickerOnlyLaunchBoxColumns() {
        String legacyRow = "Super Mario World\t1990\tPlatform\tNintendo\tbg1.jpg,bg2.jpg,bg3.jpg,bg4.jpg\tbn1.jpg,bn2.jpg";
        String expandedRow = legacyRow + "\tbg5.jpg,bg6.jpg,bg7.jpg,bg8.jpg\tbn3.jpg,bn4.jpg";

        com.crispy.launcher.games.LaunchBoxIndex legacy = com.crispy.launcher.games.LaunchBoxIndex.parseRow(legacyRow);
        com.crispy.launcher.games.LaunchBoxIndex expanded = com.crispy.launcher.games.LaunchBoxIndex.parseRow(expandedRow);

        assertEquals(legacy.artUrls, expanded.artUrls);
        assertEquals(legacy.artSignature, expanded.artSignature);
        assertEquals(6, expanded.artUrls.size());
        assertEquals(12, expanded.pickerArtUrls.size());

        // Auto candidateUrlsFor never contains Libretro gameplay or title screens
        GameEntry game = new GameEntry("smw-test", ConsolePlatform.SNES, "Super Mario World",
                "Super Mario World (USA).sfc", null, 0);
        List<String> auto = GameArtFetcher.candidateUrlsFor(game);
        for (String u : auto) {
            assertTrue(!u.contains("/Named_Snaps/"));
            assertTrue(!u.contains("/Named_Titles/"));
        }

        // Picker includes Gameplay & Title screen in SCREENSHOTS group at the end
        List<GameArtFetcher.ArtCandidate> picker = GameArtFetcher.pickerCandidatesFor(game, ArtworkSlot.CARD);
        assertTrue(picker.size() >= 2);
        GameArtFetcher.ArtCandidate secondLast = picker.get(picker.size() - 2);
        GameArtFetcher.ArtCandidate last = picker.get(picker.size() - 1);
        assertEquals(GameArtFetcher.ArtSource.SCREENSHOTS, secondLast.source);
        assertEquals(GameArtFetcher.ArtSource.SCREENSHOTS, last.source);
        assertTrue(secondLast.uri.contains("/Named_Snaps/"));
        assertTrue(last.uri.contains("/Named_Titles/"));
    }

    @Test
    public void buildsTitleScreenUrlsForPickerOnly() {
        List<String> titles = GameArtFetcher.titleScreenCandidateUrlsFor(
                ConsolePlatform.SNES, "Super Mario World (USA).sfc");
        assertTrue(!titles.isEmpty());
        for (String url : titles) {
            assertTrue(url.contains("/Named_Titles/"));
        }
    }
}
