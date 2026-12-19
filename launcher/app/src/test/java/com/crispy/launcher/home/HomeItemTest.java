package com.crispy.launcher.home;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;

public class HomeItemTest {

    @Test
    public void focusFollowsTheItemWhenItsPositionChanges() {
        HomeItem gb = item("gb");
        HomeItem snes = item("snes");
        HomeItem scan = item("action:scan_games");
        assertEquals(1, HomeItem.indexOfId(Arrays.asList(gb, snes, scan), "snes", 0));
        assertEquals(2, HomeItem.indexOfId(Arrays.asList(item("nes"), gb, snes, scan), "snes", 1));
        assertEquals("a removed item falls back to a valid spot", 1,
                HomeItem.indexOfId(Arrays.asList(gb, scan), "snes", 5));
        assertEquals(0, HomeItem.indexOfId(Collections.emptyList(), "snes", 3));
    }

    private static HomeItem item(String id) {
        return new HomeItem(id, HomeItem.Kind.CONSOLE, id, "", null, null, 0);
    }
}
