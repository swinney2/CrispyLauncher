package com.crispy.launcher.settings;

import com.crispy.launcher.home.HomeRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SettingsPrefsTest {

    @Test
    public void parseRowOrderRestoresSavedOrderAndAppendsAnyMissingRows() {
        List<HomeRow> parsed = SettingsPrefsStore.parseRowOrder("games,apps");
        assertEquals(5, parsed.size());
        assertEquals(HomeRow.GAMES, parsed.get(0));
        assertEquals(HomeRow.APPS, parsed.get(1));
    }

    @Test
    public void moveRowSwapsCleanlyAndClampsAtBounds() {
        List<HomeRow> start = SettingsPrefsStore.defaultRowOrder();
        List<HomeRow> movedUp = SettingsPrefsStore.moveRow(start, 2, -1);
        assertEquals(HomeRow.GAMES, movedUp.get(1));
        assertEquals(HomeRow.APPS, movedUp.get(2));

        // Out-of-bounds moves are no-ops
        assertEquals(start, SettingsPrefsStore.moveRow(start, 0, -1));
        assertEquals(start, SettingsPrefsStore.moveRow(start, start.size() - 1, 1));
    }

    @Test
    public void cannotHideLastRemainingVisibleRow() {
        Set<String> hiddenFour = new HashSet<>(Arrays.asList(
                HomeRow.CONTINUE_WATCHING.id,
                HomeRow.GAMES.id,
                HomeRow.CONTINUE_PLAYING.id,
                HomeRow.FAVOURITES.id
        ));
        assertFalse(SettingsPrefsStore.canHideRow(HomeRow.APPS, hiddenFour));

        Set<String> hiddenThree = new HashSet<>(Arrays.asList(
                HomeRow.CONTINUE_WATCHING.id,
                HomeRow.CONTINUE_PLAYING.id,
                HomeRow.FAVOURITES.id
        ));
        assertTrue(SettingsPrefsStore.canHideRow(HomeRow.GAMES, hiddenThree));
    }
}
