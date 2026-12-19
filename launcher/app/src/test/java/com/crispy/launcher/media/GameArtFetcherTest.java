package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;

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
        assertTrue(candidates.contains(
                "https://raw.githubusercontent.com/libretro-thumbnails/Nintendo_-_Game_Boy_Color/master/Named_Boxarts/Pokemon%20-%20Crystal%20Version%20(USA,%20Europe)%20(Rev%201).png"));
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
}
