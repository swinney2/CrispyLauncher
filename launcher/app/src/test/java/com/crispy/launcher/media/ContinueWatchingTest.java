package com.crispy.launcher.media;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ContinueWatchingTest {
    @Test
    public void computesVerifiedProgressOnlyWhenPositionAndDurationArePositive() {
        assertEquals(-1f, ContinueWatchingRepository.computeVerifiedProgress(0L, 1000L), 0.0001f);
        assertEquals(-1f, ContinueWatchingRepository.computeVerifiedProgress(500L, 0L), 0.0001f);
        assertEquals(0.5f, ContinueWatchingRepository.computeVerifiedProgress(1500L, 3000L), 0.0001f);
        assertEquals(1.0f, ContinueWatchingRepository.computeVerifiedProgress(4000L, 3000L), 0.0001f);
    }

    @Test
    public void formatsSeasonEpisodeAndRemainingTimeCleanly() {
        String sub = ContinueWatchingRepository.buildSubtitle(
                "2", "4", "Woe's Hollow", 12L * 60_000L, 40L * 60_000L, "com.nuvio.tv");
        assertEquals("Season 2 \u00B7 Episode 4 \u00B7 28 min left", sub);
    }
}
