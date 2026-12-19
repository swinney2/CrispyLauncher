package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Pattern;

/**
 * Pure JVM-testable SteamGridDB search parsing, asset filtering (excludes nsfw/humor/epilepsy),
 * and title/year/platform matching logic.
 */
public final class SteamGridDbMatcher {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern REGION_PARENS = Pattern.compile("\\s*\\([^)]*\\)|\\s*\\[[^\\]]*\\]");
    private static final Pattern VERSION_SUFFIX = Pattern.compile("\\bversion$");

    public static final class SearchMatch {
        public final int id;
        public final String name;
        public final int releaseYear;
        public final List<String> types;
        public final boolean verified;

        public SearchMatch(int id, String name, int releaseYear, List<String> types, boolean verified) {
            this.id = id;
            this.name = name == null ? "" : name.trim();
            this.releaseYear = Math.max(0, releaseYear);
            this.types = types == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(types));
            this.verified = verified;
        }

        public String displayLabel() {
            return releaseYear > 0 ? name + " (" + releaseYear + ")" : name;
        }
    }

    public static final class MatchDecision {
        public final SearchMatch autoMatch;
        public final List<SearchMatch> choices;
        public final boolean confident;

        public MatchDecision(SearchMatch autoMatch, List<SearchMatch> choices, boolean confident) {
            this.autoMatch = autoMatch;
            this.choices = choices == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(choices));
            this.confident = confident;
        }
    }

    private SteamGridDbMatcher() {}

    public static String cleanSearchQuery(GameEntry game) {
        if (game == null) return "";
        String raw = game.fileName != null && !game.fileName.isEmpty()
                ? ConsolePlatform.cleanGameTitle(game.fileName)
                : (game.title == null ? "" : game.title);
        return cleanSearchQuery(raw);
    }

    public static String cleanSearchQuery(String title) {
        if (title == null) return "";
        String s = REGION_PARENS.matcher(title).replaceAll(" ");
        s = s.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return s;
    }

    /** Secondary query when primary yields no matches (e.g., strips trailing "Version" or subtitle after " - "). */
    public static String alternateSearchQuery(String query) {
        if (query == null) return "";
        String trimmed = query.trim();
        String noVersion = trimmed.replaceAll("(?i)\\s+version$", "").trim();
        if (!noVersion.equals(trimmed) && !noVersion.isEmpty()) return noVersion;
        int dash = trimmed.indexOf(" - ");
        if (dash > 2) return trimmed.substring(0, dash).trim();
        int colon = trimmed.indexOf(": ");
        if (colon > 2) return trimmed.substring(0, colon).trim();
        return "";
    }

    public static String normalizeTitle(String title) {
        if (title == null) return "";
        String s = Normalizer.normalize(title, Normalizer.Form.NFD);
        s = COMBINING_MARKS.matcher(s).replaceAll("");
        s = s.toLowerCase(Locale.ROOT);
        s = s.replace("&", " and ");
        s = s.replace("'", "").replace("\u2019", "");
        s = NON_ALNUM.matcher(s).replaceAll(" ").trim();
        if (s.startsWith("the ") && s.length() > 4) {
            s = s.substring(4).trim();
        }
        return s;
    }

    public static List<SearchMatch> parseSearchResponse(String json) {
        Map<String, Object> root = SteamGridDbJson.asObject(SteamGridDbJson.parse(json));
        if (!SteamGridDbJson.asBool(root.get("success"), false)) {
            return Collections.emptyList();
        }
        List<Object> data = SteamGridDbJson.asArray(root.get("data"));
        List<SearchMatch> out = new ArrayList<>();
        for (Object item : data) {
            Map<String, Object> obj = SteamGridDbJson.asObject(item);
            int id = SteamGridDbJson.asInt(obj.get("id"), 0);
            String name = SteamGridDbJson.asString(obj.get("name"));
            if (id <= 0 || name.isEmpty()) continue;
            long relTs = SteamGridDbJson.asLong(obj.get("release_date"), 0L);
            int year = unixSecondsToYear(relTs);
            boolean verified = SteamGridDbJson.asBool(obj.get("verified"), false);
            List<String> types = new ArrayList<>();
            for (Object t : SteamGridDbJson.asArray(obj.get("types"))) {
                String ts = SteamGridDbJson.asString(t);
                if (!ts.isEmpty()) types.add(ts);
            }
            out.add(new SearchMatch(id, name, year, types, verified));
        }
        return out;
    }

    /**
     * Parses a /heroes/game/{id} or /grids/game/{id} response into picker candidates.
     * Excludes nsfw, humor, and epilepsy-flagged images, and checks sharpness for the slot.
     */
    public static List<GameArtFetcher.ArtCandidate> parseAssetsResponse(String json, ArtworkSlot slot) {
        Map<String, Object> root = SteamGridDbJson.asObject(SteamGridDbJson.parse(json));
        if (!SteamGridDbJson.asBool(root.get("success"), false)) {
            return Collections.emptyList();
        }
        List<Object> data = SteamGridDbJson.asArray(root.get("data"));
        List<GameArtFetcher.ArtCandidate> out = new ArrayList<>();
        for (Object item : data) {
            Map<String, Object> obj = SteamGridDbJson.asObject(item);
            if (SteamGridDbJson.asBool(obj.get("nsfw"), false)) continue;
            if (SteamGridDbJson.asBool(obj.get("humor"), false)) continue;
            if (SteamGridDbJson.asBool(obj.get("epilepsy"), false)) continue;
            String url = SteamGridDbJson.asString(obj.get("url")).trim();
            if (url.isEmpty()) continue;
            String thumb = SteamGridDbJson.asString(obj.get("thumb")).trim();
            if (thumb.isEmpty()) thumb = url;
            int w = SteamGridDbJson.asInt(obj.get("width"), 0);
            int h = SteamGridDbJson.asInt(obj.get("height"), 0);
            if (w > 0 && h > 0 && !ArtworkCrop.isSharpEnough(slot, w, h, false)) continue;
            out.add(new GameArtFetcher.ArtCandidate(
                    url,
                    thumb,
                    "SteamGridDB",
                    GameArtFetcher.ArtSource.STEAMGRIDDB,
                    w,
                    h
            ));
        }
        return out;
    }

    public static MatchDecision decideMatch(
            String cleanTitle,
            int expectedYear,
            ConsolePlatform platform,
            List<SearchMatch> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return new MatchDecision(null, Collections.emptyList(), false);
        }
        String normQuery = normalizeTitle(cleanTitle);
        String normQueryNoVer = VERSION_SUFFIX.matcher(normQuery).replaceAll("").trim();

        final class Scored {
            final SearchMatch match;
            final int score;
            Scored(SearchMatch match, int score) {
                this.match = match;
                this.score = score;
            }
        }
        List<Scored> scored = new ArrayList<>(candidates.size());
        for (SearchMatch m : candidates) {
            int s = scoreCandidate(normQuery, normQueryNoVer, expectedYear, platform, m);
            scored.add(new Scored(m, s));
        }
        Collections.sort(scored, Comparator.comparingInt((Scored a) -> a.score).reversed()
                .thenComparingInt(a -> a.match.id));

        List<SearchMatch> ranked = new ArrayList<>();
        int maxChoices = Math.min(8, scored.size());
        for (int i = 0; i < maxChoices; i++) {
            ranked.add(scored.get(i).match);
        }

        Scored top = scored.get(0);
        int secondScore = scored.size() > 1 ? scored.get(1).score : Integer.MIN_VALUE / 2;
        boolean severeYearConflict = expectedYear > 0
                && top.match.releaseYear > 0
                && Math.abs(expectedYear - top.match.releaseYear) > 3;
        boolean clearLead = scored.size() == 1 || (top.score - secondScore >= 25);
        boolean confident = top.score >= 100 && clearLead && !severeYearConflict;
        return new MatchDecision(confident ? top.match : null, ranked, confident);
    }

    private static int scoreCandidate(
            String normQuery,
            String normQueryNoVer,
            int expectedYear,
            ConsolePlatform platform,
            SearchMatch candidate
    ) {
        int score = 0;
        String normCand = normalizeTitle(candidate.name);
        String normCandNoVer = VERSION_SUFFIX.matcher(normCand).replaceAll("").trim();

        if (!normQuery.isEmpty() && normCand.equals(normQuery)) {
            score += 100;
        } else if (!normQueryNoVer.isEmpty() && normCandNoVer.equals(normQueryNoVer)) {
            score += 92;
        } else if (!normQueryNoVer.isEmpty() && normCand.startsWith(normQueryNoVer + " ")) {
            score += 68;
        } else if (!normQueryNoVer.isEmpty() && normCand.contains(normQueryNoVer)) {
            score += 55;
        } else {
            score += tokenOverlapScore(normQueryNoVer, normCandNoVer);
        }

        if (expectedYear > 0 && candidate.releaseYear > 0) {
            int diff = Math.abs(expectedYear - candidate.releaseYear);
            if (diff == 0) score += 45;
            else if (diff == 1) score += 30;
            else if (diff <= 2) score += 15;
            else if (diff >= 5) score -= 35;
        }

        score += platformCueAdjustment(candidate.name, platform);
        if (candidate.verified) score += 5;
        return score;
    }

    private static int tokenOverlapScore(String query, String candidate) {
        if (query.isEmpty() || candidate.isEmpty()) return 0;
        String[] qt = query.split(" ");
        List<String> ct = Arrays.asList(candidate.split(" "));
        int matched = 0;
        for (String t : qt) {
            if (!t.isEmpty() && ct.contains(t)) matched++;
        }
        return qt.length == 0 ? 0 : Math.round((matched * 50f) / qt.length);
    }

    private static int platformCueAdjustment(String rawName, ConsolePlatform target) {
        if (rawName == null || target == null) return 0;
        String lower = rawName.toLowerCase(Locale.ROOT);
        ConsolePlatform mentioned = null;
        if (lower.contains("(snes)") || lower.contains("super nintendo")) mentioned = ConsolePlatform.SNES;
        else if (lower.contains("(nes)")) mentioned = ConsolePlatform.NES;
        else if (lower.contains("(n64)")) mentioned = ConsolePlatform.N64;
        else if (lower.contains("(gba)")) mentioned = ConsolePlatform.GBA;
        else if (lower.contains("(gbc)")) mentioned = ConsolePlatform.GBC;
        else if (lower.contains("(gb)") || lower.contains("game boy)")) mentioned = ConsolePlatform.GB;
        else if (lower.contains("(psx)") || lower.contains("(ps1)") || lower.contains("playstation")) mentioned = ConsolePlatform.PSX;
        else if (lower.contains("(psp)")) mentioned = ConsolePlatform.PSP;
        else if (lower.contains("(nds)") || lower.contains("(ds)")) mentioned = ConsolePlatform.NDS;
        else if (lower.contains("(dreamcast)")) mentioned = ConsolePlatform.DREAMCAST;
        else if (lower.contains("(genesis)") || lower.contains("mega drive")) mentioned = ConsolePlatform.GENESIS;
        if (mentioned == null) return 0;
        return mentioned == target ? 20 : -40;
    }

    public static int unixSecondsToYear(long seconds) {
        if (seconds <= 0L) return 0;
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.setTimeInMillis(seconds * 1000L);
        int year = cal.get(Calendar.YEAR);
        return (year >= 1970 && year <= 2035) ? year : 0;
    }
}
