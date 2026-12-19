package com.crispy.launcher.games;

import com.crispy.launcher.media.GameArtFetcher;
import org.junit.Test;
import static org.junit.Assert.*;

public class GameMetadataTest {
    @Test public void matchesRegionsWithoutCollapsingHacks() {
        assertEquals("banjo kazooie", GameMetadata.titleKey("Banjo-Kazooie (USA) (Rev A)"));
        assertEquals("the legend of zelda majoras mask", GameMetadata.titleKey(
                "Legend of Zelda, The - Majora's Mask (Europe) (En,Fr,De,Es) (Rev 1)"));
        assertNotEquals(GameMetadata.titleKey("Super Mario World (USA)"),
                GameMetadata.titleKey("Super Mario World (Hack) (USA)"));
        assertEquals("pokemon gold version", GameMetadata.titleKey(
                "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible)"));
        assertEquals("pokemon leaf green version", GameMetadata.titleKey("Pokemon - LeafGreen Version (USA) (Rev 1)"));
        assertEquals(0, GameMetadata.score("Example (Japan)", "Example (USA)"));
    }

    @Test public void skipsMissingFields() {
        assertEquals("1998 · Platformer", new GameMetadata("May 31, 1998", "Action,Platformer,3D", null).summary());
        assertEquals("Racing", new GameMetadata(null, "Racing", null).summary());
        assertEquals("", new GameMetadata("unknown", null, null).summary());
    }

    @Test public void everyConsoleHasArtAndAnIndependentCatalogKey() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (ConsolePlatform p : ConsolePlatform.values()) {
            assertTrue(keys.add(GameMetadata.system(p)));
            assertNotNull(GameArtFetcher.snapshotUrlFor(p, "Example (USA).rom"));
        }
    }
}
