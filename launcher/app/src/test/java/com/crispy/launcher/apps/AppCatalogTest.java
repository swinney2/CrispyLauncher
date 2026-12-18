package com.crispy.launcher.apps;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public class AppCatalogTest {

    @Test
    public void coreAppsComeFirstInCanonicalOrderFollowedByAlphabeticalOthers() {
        List<AppCatalog.AppEntry> installed = Arrays.asList(
                new AppCatalog.AppEntry("com.zebra.app", "Zebra"),
                new AppCatalog.AppEntry("com.swordfish.lemuroid", "Lemuroid"),
                new AppCatalog.AppEntry("com.alpha.app", "Alpha"),
                new AppCatalog.AppEntry("com.spotify.tv.android", "Spotify"),
                new AppCatalog.AppEntry("com.nuvio.tv", "Nuvio"),
                new AppCatalog.AppEntry("com.google.android.youtube.tv", "YouTube")
        );

        List<AppCatalog.AppEntry> sorted = AppCatalog.sortAndFilter(
                installed,
                Collections.emptyList(),
                Collections.emptySet()
        );

        assertEquals(6, sorted.size());
        assertEquals("com.nuvio.tv", sorted.get(0).packageName);
        assertEquals("com.google.android.youtube.tv", sorted.get(1).packageName);
        assertEquals("com.spotify.tv.android", sorted.get(2).packageName);
        assertEquals("com.swordfish.lemuroid", sorted.get(3).packageName);
        assertEquals("com.alpha.app", sorted.get(4).packageName);
        assertEquals("com.zebra.app", sorted.get(5).packageName);
    }

    @Test
    public void savedOrderAndHiddenAppsAreRespected() {
        List<AppCatalog.AppEntry> installed = Arrays.asList(
                new AppCatalog.AppEntry("com.nuvio.tv", "Nuvio"),
                new AppCatalog.AppEntry("com.google.android.youtube.tv", "YouTube"),
                new AppCatalog.AppEntry("com.spotify.tv.android", "Spotify"),
                new AppCatalog.AppEntry("com.example.hidden", "HiddenApp"),
                new AppCatalog.AppEntry("com.example.plex", "Plex")
        );

        List<String> savedOrder = Arrays.asList("com.example.plex", "com.spotify.tv.android", "com.uninstalled.pkg");
        Set<String> hidden = new HashSet<>(Collections.singletonList("com.example.hidden"));

        List<AppCatalog.AppEntry> sorted = AppCatalog.sortAndFilter(installed, savedOrder, hidden);

        assertEquals(4, sorted.size());
        assertEquals("com.example.plex", sorted.get(0).packageName);
        assertEquals("com.spotify.tv.android", sorted.get(1).packageName);
        assertEquals("com.nuvio.tv", sorted.get(2).packageName);
        assertEquals("com.google.android.youtube.tv", sorted.get(3).packageName);
    }
}
