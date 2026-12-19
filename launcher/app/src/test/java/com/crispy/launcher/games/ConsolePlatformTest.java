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
        assertEquals(ConsolePlatform.GBC, ConsolePlatform.detectByExtension("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc"));
        assertEquals(ConsolePlatform.GB, ConsolePlatform.detectByExtension("Tetris (World) (Rev 1).gb"));
        assertEquals(ConsolePlatform.NES, ConsolePlatform.detectByExtension("Super Mario Bros.nes"));
        assertEquals(ConsolePlatform.PSX, ConsolePlatform.detectByExtension("Metal Gear Solid.chd"));
        assertEquals(ConsolePlatform.GENESIS, ConsolePlatform.detectByExtension("Sonic the Hedgehog (USA).md"));
        assertEquals(ConsolePlatform.NDS, ConsolePlatform.detectByExtension("New Super Mario Bros.nds"));
        assertEquals(ConsolePlatform.PSP, ConsolePlatform.detectByExtension("Crisis Core.cso"));
        assertEquals(ConsolePlatform.DREAMCAST, ConsolePlatform.detectByExtension("Crazy Taxi.cdi"));
        assertEquals(ConsolePlatform.SMS, ConsolePlatform.detectByExtension("Phantasy Star.sms"));
        assertEquals(ConsolePlatform.GG, ConsolePlatform.detectByExtension("Sonic Chaos.gg"));
        assertEquals(ConsolePlatform.PCE, ConsolePlatform.detectByExtension("Bonk's Adventure.pce"));
        assertEquals(ConsolePlatform.ATARI2600, ConsolePlatform.detectByExtension("Pitfall.a26"));
        assertTrue(RomStorageDiscovery.isSkippedSystemDir("Android"));
        assertTrue(RomStorageDiscovery.isSkippedSystemDir("LOST.DIR"));
        assertTrue(RomStorageDiscovery.isSkippedSystemDir(".Trash-1000"));
        assertFalse(RomStorageDiscovery.isSkippedSystemDir("Genesis"));
        assertNull(ConsolePlatform.detectByExtension("readme.txt"));
        assertNull(ConsolePlatform.detectByExtension("mystery.zip"));

        assertTrue(ConsolePlatform.isAmbiguousArchive("mystery.zip"));
        assertTrue(ConsolePlatform.isAmbiguousArchive("disc.7z"));
        assertFalse(ConsolePlatform.isAmbiguousArchive("Super Mario World (USA).sfc"));
    }

    @Test
    public void jumpsToNextAndPreviousAvailableLettersNiagaraStyle() {
        List<GameEntry> games = Arrays.asList(
                new GameEntry("1", ConsolePlatform.SNES, "Chrono Trigger", "a.sfc", "/a.sfc", 0L),
                new GameEntry("2", ConsolePlatform.SNES, "Donkey Kong Country", "b.sfc", "/b.sfc", 0L),
                new GameEntry("3", ConsolePlatform.SNES, "Dr. Mario", "c.sfc", "/c.sfc", 0L),
                new GameEntry("4", ConsolePlatform.SNES, "Final Fantasy III", "d.sfc", "/d.sfc", 0L),
                new GameEntry("5", ConsolePlatform.SNES, "F-Zero", "e.sfc", "/e.sfc", 0L)
        );
        // From Donkey Kong Country (D, idx 1) -> Down jumps past Dr. Mario straight to Final Fantasy III (F, idx 3)
        assertEquals(3, GameLibraryStore.findNextLetterIndex(games, 1));
        assertEquals(3, GameLibraryStore.findNextLetterIndex(games, 2));
        // Already on last letter (F) -> -1
        assertEquals(-1, GameLibraryStore.findNextLetterIndex(games, 3));
        assertEquals(-1, GameLibraryStore.findNextLetterIndex(games, 4));
        // From F-Zero (F, idx 4) -> Up jumps to first D game (Donkey Kong Country, idx 1)
        assertEquals(1, GameLibraryStore.findPreviousLetterIndex(games, 4));
        assertEquals(1, GameLibraryStore.findPreviousLetterIndex(games, 3));
        // From Dr. Mario (D, idx 2) -> Up jumps to Chrono Trigger (C, idx 0)
        assertEquals(0, GameLibraryStore.findPreviousLetterIndex(games, 2));
        // Already on first letter (C) -> -1 (lets Up focus top bar)
        assertEquals(-1, GameLibraryStore.findPreviousLetterIndex(games, 0));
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

    @Test
    public void everyConsoleHasDistinctOpaqueGlowColorSeparateFromBackdropTint() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (ConsolePlatform p : ConsolePlatform.values()) {
            assertEquals("Opaque alpha expected for " + p.id, 0xFF, (p.glowColor >>> 24) & 0xFF);
            assertTrue("Glow must differ from backdropTint for " + p.id, p.glowColor != p.backdropTint);
            assertTrue("Duplicate glowColor for " + p.id, seen.add(p.glowColor));
        }
        assertEquals(ConsolePlatform.values().length, seen.size());
        // Verify exact signature starting colors for key consoles
        assertEquals(0xFFC8362F, ConsolePlatform.NES.glowColor);
        assertEquals(0xFF8E6BD0, ConsolePlatform.SNES.glowColor);
        assertEquals(0xFF3558D6, ConsolePlatform.N64.glowColor);
        assertEquals(0xFF8E9B32, ConsolePlatform.GB.glowColor);
        assertEquals(0xFF12A5A5, ConsolePlatform.GBC.glowColor);
        assertEquals(0xFF5B4BD1, ConsolePlatform.GBA.glowColor);
        assertEquals(0xFFE8788F, ConsolePlatform.NDS.glowColor);
        assertEquals(0xFF8494AC, ConsolePlatform.PSX.glowColor);
        assertEquals(0xFF1F78E0, ConsolePlatform.PSP.glowColor);
        assertEquals(0xFF1F5FE0, ConsolePlatform.GENESIS.glowColor);
        assertEquals(0xFFF07A1E, ConsolePlatform.DREAMCAST.glowColor);
        assertEquals(0xFF18B4C6, ConsolePlatform.GG.glowColor);
        assertEquals(0xFFA9B4C0, ConsolePlatform.SMS.glowColor);
        assertEquals(0xFFE5691A, ConsolePlatform.PCE.glowColor);
        assertEquals(0xFFD9A63A, ConsolePlatform.ATARI2600.glowColor);
    }

    @Test
    public void consolesAreShownInNorthAmericanReleaseOrder() {
        assertEquals(Arrays.asList(
                ConsolePlatform.ATARI2600, ConsolePlatform.NES, ConsolePlatform.SMS, ConsolePlatform.GB,
                ConsolePlatform.GENESIS, ConsolePlatform.PCE, ConsolePlatform.GG, ConsolePlatform.SNES,
                ConsolePlatform.PSX, ConsolePlatform.N64, ConsolePlatform.GBC, ConsolePlatform.DREAMCAST,
                ConsolePlatform.GBA, ConsolePlatform.NDS, ConsolePlatform.PSP
        ), ConsolePlatform.inReleaseOrder());
        // File detection still walks the enum in its own order.
        assertEquals(ConsolePlatform.SNES, ConsolePlatform.values()[0]);
        assertEquals(ConsolePlatform.ATARI2600, ConsolePlatform.values()[14]);
    }

    @Test
    public void everyConsoleHasItsOwnDedicatedIcon() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (ConsolePlatform p : ConsolePlatform.values()) {
            assertTrue("Non-zero iconRes required for " + p.id, p.iconRes != 0);
            assertTrue("Must not reuse generic ic_console_games for " + p.id,
                    p.iconRes != com.gathin.tvhome.R.drawable.ic_console_games);
            assertTrue("Duplicate iconRes for " + p.id, seen.add(p.iconRes));
        }
        assertEquals(ConsolePlatform.values().length, seen.size());
    }
}
