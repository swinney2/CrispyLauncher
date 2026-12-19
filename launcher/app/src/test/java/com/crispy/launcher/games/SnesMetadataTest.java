package com.crispy.launcher.games;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class SnesMetadataTest {
    private SnesMetadata lookup(ConsolePlatform platform, String file) {
        return SnesMetadata.find(new GameEntry("id", platform, "title", file, file, 0));
    }

    @Test public void matchesReleaseTagsAndRevisions() {
        assertEquals(1994, lookup(ConsolePlatform.SNES, "Super Metroid (Japan, USA) (En,Ja).sfc").year);
        assertEquals(1995, lookup(ConsolePlatform.SNES, "Chrono Trigger (USA).sfc").year);
        assertEquals(1994, lookup(ConsolePlatform.SNES, "Donkey Kong Country (USA) (Rev 2).sfc").year);
    }

    @Test public void onlyHidesIdentifiedSnesHacks() {
        for (String file : new String[]{"Truc_Bidule.sfc", "2Kaizo2Learn_1.0.sfc", "CELESTE.SMC"}) {
            assertEquals(true, SnesMetadata.isMarioWorldHack(
                    new GameEntry("id", ConsolePlatform.SNES, "title", file, file, 0)));
        }
        for (String file : new String[]{"Unknown.sfc", "Super Mario World (USA).sfc"}) {
            assertEquals(false, SnesMetadata.isMarioWorldHack(
                    new GameEntry("id", ConsolePlatform.SNES, "title", file, file, 0)));
        }
        assertEquals(false, SnesMetadata.isMarioWorldHack(
                new GameEntry("id", ConsolePlatform.GBA, "title", "celeste.gba", null, 0)));
    }

    @Test public void ignoresOtherPlatformsAndFanVersions() {
        assertNull(lookup(ConsolePlatform.GBA, "Super Mario World.sfc"));
        assertNull(lookup(ConsolePlatform.SNES, "Super Mario World (Hack) (USA).sfc"));
        assertNull(lookup(ConsolePlatform.SNES, "Super Mario World [Randomizer].sfc"));
        assertNull(lookup(ConsolePlatform.SNES, "Truc_Bidule.sfc"));
    }
}
