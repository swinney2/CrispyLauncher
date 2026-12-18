package com.crispy.launcher.games;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ConsolePlatformTest {

    @Test
    public void detectsKnownRomExtensionsAndFlagsAmbiguousArchives() {
        assertEquals(ConsolePlatform.SNES, ConsolePlatform.detectByExtension("Super Mario World (USA).sfc"));
        assertEquals(ConsolePlatform.N64, ConsolePlatform.detectByExtension("Super Mario 64 (USA).z64"));
        assertEquals(ConsolePlatform.GBA, ConsolePlatform.detectByExtension("Pokemon - Emerald Version (USA, Europe).gba"));
        assertEquals(ConsolePlatform.NES, ConsolePlatform.detectByExtension("Super Mario Bros.nes"));
        assertEquals(ConsolePlatform.PSX, ConsolePlatform.detectByExtension("Metal Gear Solid.chd"));
        assertNull(ConsolePlatform.detectByExtension("readme.txt"));
        assertNull(ConsolePlatform.detectByExtension("mystery.zip"));

        assertTrue(ConsolePlatform.isAmbiguousArchive("mystery.zip"));
        assertTrue(ConsolePlatform.isAmbiguousArchive("disc.7z"));
        assertFalse(ConsolePlatform.isAmbiguousArchive("Super Mario World (USA).sfc"));
    }

    @Test
    public void cleansRomFilenamesIntoReadableTitles() {
        assertEquals("Super Mario World", ConsolePlatform.cleanGameTitle("Super Mario World (USA).sfc"));
        assertEquals("Pokemon - LeafGreen Version",
                ConsolePlatform.cleanGameTitle("Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba"));
        assertEquals("Super Mariomon", ConsolePlatform.cleanGameTitle("Super Mariomon (v1.4.2).gba"));
    }

    @Test
    public void buildsSortedUniqueAzIndexLetters() {
        List<GameEntry> games = Arrays.asList(
                new GameEntry("1", ConsolePlatform.GBA, "Pokemon - Emerald Version", "a.gba", "/a.gba", 0L),
                new GameEntry("2", ConsolePlatform.GBA, "Pokemon - LeafGreen Version", "b.gba", "/b.gba", 0L),
                new GameEntry("3", ConsolePlatform.GBA, "Super Mariomon", "c.gba", "/c.gba", 0L),
                new GameEntry("4", ConsolePlatform.GBA, "1080 Snowboarding", "d.gba", "/d.gba", 0L)
        );
        List<String> letters = GameLibraryStore.availableIndexLetters(games);
        assertEquals(Arrays.asList("#", "P", "S"), letters);
    }
}
