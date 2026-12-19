package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class GameArtFetcherTest {

    @Test
    public void buildsValidLibretroSnapshotUrls() {
        assertEquals(
                "https://thumbnails.libretro.com/Nintendo%20-%20Super%20Nintendo%20Entertainment%20System/Named_Snaps/Super%20Mario%20World%20(USA).png",
                GameArtFetcher.snapshotUrlFor(ConsolePlatform.SNES, "Super Mario World (USA).sfc")
        );
        assertEquals(
                "https://thumbnails.libretro.com/Nintendo%20-%20Game%20Boy%20Color/Named_Snaps/Pokemon%20-%20Crystal%20Version%20(USA,%20Europe)%20(Rev%201).png",
                GameArtFetcher.snapshotUrlFor(ConsolePlatform.GBC, "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc")
        );
        assertEquals(
                "https://thumbnails.libretro.com/Nintendo%20-%20Nintendo%2064/Named_Snaps/Super%20Mario%2064%20(USA).png",
                GameArtFetcher.snapshotUrlFor(ConsolePlatform.N64, "Super Mario 64 (USA).z64")
        );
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
