package com.crispy.launcher.media;

import com.crispy.launcher.media.GameArtFetcher.ArtCandidate;
import com.crispy.launcher.media.GameArtFetcher.ArtSource;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ArtworkPickerModelTest {

    @Test
    public void groupsInStrictSourceOrderAndDeduplicatesAcrossGroupsAndPinnedUri() {
        List<ArtCandidate> base = Arrays.asList(
                new ArtCandidate("https://raw.githubusercontent.com/snap.png", null, "Gameplay", ArtSource.SCREENSHOTS, 0, 0),
                new ArtCandidate("https://images.launchbox-app.com/a.jpg", null, "LB 1", ArtSource.LAUNCHBOX, 0, 0),
                new ArtCandidate("https://www.nintendo.com/pub.jpg", null, "Publisher", ArtSource.PUBLISHER, 0, 0),
                new ArtCandidate("file:///roms/game.png", null, "Local", ArtSource.LOCAL, 0, 0),
                // Duplicate of Publisher (case/trailing-slash variant) inside LaunchBox -> Publisher wins
                new ArtCandidate("HTTPS://WWW.NINTENDO.COM/pub.jpg/", null, "LB dup", ArtSource.LAUNCHBOX, 0, 0),
                // Duplicate of pinnedUri -> excluded
                new ArtCandidate("https://images.launchbox-app.com/pinned.jpg", null, "LB pinned", ArtSource.LAUNCHBOX, 0, 0)
        );
        List<ArtCandidate> sgdb = Arrays.asList(
                new ArtCandidate("https://cdn2.steamgriddb.com/hero1.png", "https://cdn2.steamgriddb.com/hero1_t.png",
                        "SteamGridDB", ArtSource.STEAMGRIDDB, 1920, 620),
                // Duplicate inside SGDB
                new ArtCandidate("https://cdn2.steamgriddb.com/hero1.png", null,
                        "SteamGridDB dup", ArtSource.STEAMGRIDDB, 1920, 620),
                // Duplicate of LaunchBox image -> LaunchBox wins
                new ArtCandidate("https://images.launchbox-app.com/a.jpg", null,
                        "SGDB dup of LB", ArtSource.STEAMGRIDDB, 1920, 1080)
        );

        List<ArtCandidate> merged = ArtworkPickerModel.mergeAndDeduplicate(
                base, sgdb, "https://images.launchbox-app.com/pinned.jpg");

        assertEquals(5, merged.size());
        assertEquals(ArtSource.LOCAL, merged.get(0).source);
        assertEquals(ArtSource.PUBLISHER, merged.get(1).source);
        assertEquals(ArtSource.LAUNCHBOX, merged.get(2).source);
        assertEquals(ArtSource.STEAMGRIDDB, merged.get(3).source);
        assertEquals(ArtSource.SCREENSHOTS, merged.get(4).source);
        assertEquals("https://images.launchbox-app.com/a.jpg", merged.get(2).uri);
        assertEquals("https://cdn2.steamgriddb.com/hero1.png", merged.get(3).uri);
    }

    @Test
    public void slicesInBatchesOfTwelve() {
        List<ArtCandidate> all = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            all.add(new ArtCandidate("https://example.com/" + i + ".jpg", null, "Item " + i, ArtSource.LAUNCHBOX, 0, 0));
        }
        assertEquals(12, ArtworkPickerModel.sliceBatch(all, 0, 12).size());
        assertEquals(12, ArtworkPickerModel.sliceBatch(all, 12, 12).size());
        assertEquals(6, ArtworkPickerModel.sliceBatch(all, 24, 12).size());
        assertTrue(ArtworkPickerModel.sliceBatch(all, 36, 12).isEmpty());
    }
}
