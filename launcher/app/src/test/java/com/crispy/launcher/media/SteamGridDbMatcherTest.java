package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SteamGridDbMatcherTest {

    @Test
    public void normalizesAccentsPunctuationAndVersionSuffix() {
        assertEquals("pokemon emerald", SteamGridDbMatcher.normalizeTitle("Pokémon: Emerald"));
        assertEquals("castlevania ii simons quest",
                SteamGridDbMatcher.normalizeTitle("Castlevania II - Simon's Quest"));
        assertEquals("super mario world", SteamGridDbMatcher.normalizeTitle("The Super Mario World".replace("The ", "")));
        assertEquals("Pokemon Emerald", SteamGridDbMatcher.alternateSearchQuery("Pokemon Emerald Version"));
        assertEquals("Castlevania II", SteamGridDbMatcher.alternateSearchQuery("Castlevania II - Simon's Quest"));
    }

    @Test
    public void confidentlyMatchesExactTitleAndYear() {
        List<SteamGridDbMatcher.SearchMatch> candidates = Arrays.asList(
                new SteamGridDbMatcher.SearchMatch(101, "Pokémon Emerald Version", 2004,
                        Collections.singletonList("game"), true),
                new SteamGridDbMatcher.SearchMatch(102, "Pokémon Emerald Rogue", 2022,
                        Collections.emptyList(), false)
        );
        SteamGridDbMatcher.MatchDecision d = SteamGridDbMatcher.decideMatch(
                "Pokemon Emerald Version", 2004, ConsolePlatform.GBA, candidates);
        assertTrue(d.confident);
        assertNotNull(d.autoMatch);
        assertEquals(101, d.autoMatch.id);
    }

    @Test
    public void staysUnsureOnAmbiguousSameNameReleasesAndReturnsRankedChoices() {
        List<SteamGridDbMatcher.SearchMatch> candidates = Arrays.asList(
                new SteamGridDbMatcher.SearchMatch(201, "Resident Evil", 1996,
                        Collections.emptyList(), true),
                new SteamGridDbMatcher.SearchMatch(202, "Resident Evil", 2002,
                        Collections.emptyList(), true)
        );
        SteamGridDbMatcher.MatchDecision d = SteamGridDbMatcher.decideMatch(
                "Resident Evil", 0, ConsolePlatform.PSX, candidates);
        assertFalse(d.confident);
        assertNull(d.autoMatch);
        assertEquals(2, d.choices.size());
    }

    @Test
    public void refusesSevereYearConflictAutoMatch() {
        List<SteamGridDbMatcher.SearchMatch> candidates = Collections.singletonList(
                new SteamGridDbMatcher.SearchMatch(301, "Super Mario World", 2015,
                        Collections.emptyList(), true)
        );
        SteamGridDbMatcher.MatchDecision d = SteamGridDbMatcher.decideMatch(
                "Super Mario World", 1990, ConsolePlatform.SNES, candidates);
        assertFalse(d.confident);
        assertNull(d.autoMatch);
    }

    @Test
    public void parsesAssetsAndExcludesNsfwHumorEpilepsyAndTinyItems() {
        String json = "{\"success\":true,\"data\":["
                + "{\"id\":1,\"url\":\"https://cdn2.steamgriddb.com/hero_ok.png\",\"thumb\":\"https://cdn2.steamgriddb.com/hero_ok_t.png\",\"width\":1920,\"height\":620,\"nsfw\":false,\"humor\":false,\"epilepsy\":false},"
                + "{\"id\":2,\"url\":\"https://cdn2.steamgriddb.com/hero_nsfw.png\",\"width\":1920,\"height\":620,\"nsfw\":true,\"humor\":false,\"epilepsy\":false},"
                + "{\"id\":3,\"url\":\"https://cdn2.steamgriddb.com/hero_joke.png\",\"width\":1920,\"height\":620,\"nsfw\":false,\"humor\":true,\"epilepsy\":false},"
                + "{\"id\":4,\"url\":\"https://cdn2.steamgriddb.com/hero_ep.png\",\"width\":1920,\"height\":620,\"nsfw\":false,\"humor\":false,\"epilepsy\":true},"
                + "{\"id\":5,\"url\":\"https://cdn2.steamgriddb.com/hero_tiny.png\",\"width\":200,\"height\":100,\"nsfw\":false,\"humor\":false,\"epilepsy\":false}"
                + "]}";
        List<GameArtFetcher.ArtCandidate> items =
                SteamGridDbMatcher.parseAssetsResponse(json, ArtworkSlot.BACKDROP);
        assertEquals(1, items.size());
        assertEquals("https://cdn2.steamgriddb.com/hero_ok.png", items.get(0).uri);
        assertEquals("https://cdn2.steamgriddb.com/hero_ok_t.png", items.get(0).thumbUri);
        assertEquals(GameArtFetcher.ArtSource.STEAMGRIDDB, items.get(0).source);
        assertEquals(1920, items.get(0).width);
        assertEquals(620, items.get(0).height);
    }

    @Test
    public void parsesSearchResponseWithReleaseYear() {
        // 1095379200 = 2004-09-16 UTC
        String json = "{\"success\":true,\"data\":[{\"id\":5249031,\"name\":\"Pok\\u00e9mon Emerald\",\"types\":[\"steam\"],\"verified\":true,\"release_date\":1095379200}]}";
        List<SteamGridDbMatcher.SearchMatch> matches = SteamGridDbMatcher.parseSearchResponse(json);
        assertEquals(1, matches.size());
        assertEquals(5249031, matches.get(0).id);
        assertEquals("Pokémon Emerald", matches.get(0).name);
        assertEquals(2004, matches.get(0).releaseYear);
        assertTrue(matches.get(0).verified);
    }

    @Test
    public void masksApiKeyShowingOnlyLastFourCharacters() {
        assertEquals("", SteamGridDbKeyStore.maskKey(null));
        assertEquals("", SteamGridDbKeyStore.maskKey("   "));
        assertEquals("\u2022\u2022\u2022\u2022", SteamGridDbKeyStore.maskKey("ab"));
        assertEquals("\u2022\u2022\u2022\u2022ef90", SteamGridDbKeyStore.maskKey("1234567890abcdef90"));
    }
}
