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

    @Test
    public void clampsBackdropPreferenceRanges() {
        assertEquals(25, SettingsPrefsStore.clampBrightnessScale(0));
        assertEquals(100, SettingsPrefsStore.clampBrightnessScale(100));
        assertEquals(150, SettingsPrefsStore.clampBrightnessScale(200));

        assertEquals(0, SettingsPrefsStore.clampBloom(-10));
        assertEquals(70, SettingsPrefsStore.clampBloom(70));
        assertEquals(200, SettingsPrefsStore.clampBloom(250));

        assertEquals(50, SettingsPrefsStore.clampColor(10));
        assertEquals(150, SettingsPrefsStore.clampColor(150));
        assertEquals(200, SettingsPrefsStore.clampColor(300));

        assertEquals(0, SettingsPrefsStore.clampEdgeFade(-5));
        assertEquals(95, SettingsPrefsStore.clampEdgeFade(95));
        assertEquals(100, SettingsPrefsStore.clampEdgeFade(120));
    }

    @Test
    public void blurLevelScalesMatchSpec() {
        assertEquals(0f, SettingsPrefsStore.BlurLevel.OFF.scale, 0.001f);
        assertEquals(0.5f, SettingsPrefsStore.BlurLevel.LOW.scale, 0.001f);
        assertEquals(0.75f, SettingsPrefsStore.BlurLevel.MEDIUM.scale, 0.001f);
        assertEquals(1.0f, SettingsPrefsStore.BlurLevel.HIGH.scale, 0.001f);
    }

    @Test
    public void migratesUntouchedLegacyBackdropColorDefaultsAndKeepsCustomValues() {
        assertEquals(-1, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.CINEMATIC, 150));
        assertEquals(-1, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.QUIETER, 130));
        assertEquals(-1, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.MORE_GLOW, 170));
        assertEquals(-1, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.CINEMATIC, -1));

        // User-customized values are preserved untouched
        assertEquals(110, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.CINEMATIC, 110));
        assertEquals(160, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.QUIETER, 160));
        assertEquals(190, SettingsPrefsStore.migrateLegacyBackdropColor(
                com.crispy.launcher.media.BackdropLook.MORE_GLOW, 190));
    }
}
