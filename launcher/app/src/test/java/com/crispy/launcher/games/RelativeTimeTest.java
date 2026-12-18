package com.crispy.launcher.games;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RelativeTimeTest {
    @Test
    public void formatsTruthfulRelativeLastPlayedLabels() {
        long now = 1_700_000_000_000L;
        assertEquals("Not played yet", RelativeTime.formatLastPlayed(0L, now));
        assertEquals("Last played just now", RelativeTime.formatLastPlayed(now - 10_000L, now));
        assertEquals("Last played 15m ago", RelativeTime.formatLastPlayed(now - 15L * 60_000L, now));
        assertEquals("Last played 3h ago", RelativeTime.formatLastPlayed(now - 3L * 3_600_000L, now));
        assertEquals("Last played 2d ago", RelativeTime.formatLastPlayed(now - 2L * 86_400_000L, now));
    }
}
