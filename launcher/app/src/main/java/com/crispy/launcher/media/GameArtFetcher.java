package com.crispy.launcher.media;

import android.content.Context;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.LaunchBoxIndex;
import com.crispy.launcher.games.SnesMetadata;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Local landscape overrides, matched publisher banners, then LaunchBox landscape fanart/banners (no gameplay screenshots). */
public final class GameArtFetcher {

    static final String GAME_KEY = "game-landscape:v6:";
    static final String PIN_CARD_PREFIX = "game-pin:card:v1:";
    static final String PIN_BACKDROP_PREFIX = "game-pin:backdrop:v1:";
    private static final String RAW_BASE = "https://raw.githubusercontent.com/libretro-thumbnails/";

    public enum ArtSource {
        LOCAL("Local"),
        PUBLISHER("Publisher"),
        LAUNCHBOX("LaunchBox"),
        STEAMGRIDDB("SteamGridDB"),
        SCREENSHOTS("Screenshots");

        public final String label;

        ArtSource(String label) {
            this.label = label;
        }
    }

    public static final class ArtCandidate {
        public final String uri;
        public final String thumbUri;
        public final String label;
        public final ArtSource source;
        public final int width;
        public final int height;
        public final List<String> fallbackUris;

        public ArtCandidate(String uri, String label) {
            this(uri, uri, label, ArtSource.LAUNCHBOX, 0, 0, Collections.emptyList());
        }

        public ArtCandidate(String uri, String thumbUri, String label, ArtSource source, int width, int height) {
            this(uri, thumbUri, label, source, width, height, Collections.emptyList());
        }

        public ArtCandidate(
                String uri,
                String thumbUri,
                String label,
                ArtSource source,
                int width,
                int height,
                List<String> fallbackUris
        ) {
            this.uri = uri;
            this.thumbUri = (thumbUri != null && !thumbUri.isEmpty()) ? thumbUri : uri;
            this.label = label;
            this.source = source != null ? source : ArtSource.LAUNCHBOX;
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.fallbackUris = fallbackUris == null ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(fallbackUris));
        }

        public boolean isRetroScreenshot() {
            return source == ArtSource.SCREENSHOTS;
        }
    }

    private GameArtFetcher() {}

    public static boolean isPinnedCardKey(String key) {
        return key != null && key.startsWith(PIN_CARD_PREFIX);
    }

    /** Primary canonical key for Auto caching & deduplication of a game's artwork. */
    public static String primaryKeyFor(GameEntry game) {
        if (game == null || game.platform == null) return null;
        File local = localArtwork(game.romPath, "");
        String source = publisherBanner(game);
        if (source == null) source = "keyart";
        LaunchBoxIndex art = LaunchBoxIndex.find(game);
        if (art != null && !art.artSignature.isEmpty()) source += ":" + art.artSignature;
        return GAME_KEY + game.id + ":" + source + (local == null ? "" : ":" + local.lastModified());
    }

    public static boolean fitsLandscape(int width, int height) {
        // Accept 16:9, 2:1, and Steam-proportioned banners while rejecting 4:3, portrait, and extreme strips.
        return height > 0 && width >= 1.58f * height && width <= 2.20f * height;
    }

    public static boolean fitsManualSlot(ArtworkSlot slot, int width, int height) {
        return slot != null && slot.fitsManual(width, height);
    }

    /** Reject large luminous backgrounds without penalizing small white logos. */
    static boolean tooBright(long lumaSum, int highlights, int count) {
        return count > 0 && (lumaSum > 155L * count || highlights * 5 > count);
    }

    private static File localArtwork(String path, String suffix) {
        if (path == null || path.startsWith("content://")) return null;
        int dot = path.lastIndexOf('.');
        if (dot <= path.lastIndexOf('/')) return null;
        String stem = path.substring(0, dot) + suffix;
        File png = new File(stem + ".png");
        if (png.isFile()) return png;
        File jpg = new File(stem + ".jpg");
        return jpg.isFile() ? jpg : null;
    }

    /**
     * Slot-aware cache key for rendering.
     * Returns null when the slot resolves to NONE (dark console tile / solid console tint).
     * BACKDROP AUTO live-delegates to CARD so Match card stays in sync automatically.
     */
    public static String cacheKeyFor(Context context, GameEntry game, ArtworkSlot slot) {
        if (game == null || game.platform == null || slot == null) return null;
        ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(context, game.id, slot);
        if (slot == ArtworkSlot.BACKDROP) {
            switch (choice.mode) {
                case NONE:
                    return null;
                case PINNED:
                    return PIN_BACKDROP_PREFIX + game.id + ":" + choice.uri;
                case AUTO:
                default:
                    return cacheKeyFor(context, game, ArtworkSlot.CARD);
            }
        }
        switch (choice.mode) {
            case NONE:
                return null;
            case PINNED:
                return PIN_CARD_PREFIX + game.id + ":" + choice.uri;
            case AUTO:
            default:
                return primaryKeyFor(game);
        }
    }

    /**
     * Slot-aware ordered candidate URIs for rendering.
     * Pinned choices come first, followed by Auto fallback candidates so a broken/offline
     * pin gracefully renders default art without erasing the user's saved selection.
     */
    public static List<String> resolveCandidatesFor(Context context, GameEntry game, ArtworkSlot slot) {
        if (game == null || game.platform == null || slot == null) return Collections.emptyList();
        ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(context, game.id, slot);
        if (slot == ArtworkSlot.BACKDROP) {
            switch (choice.mode) {
                case NONE:
                    return Collections.emptyList();
                case PINNED: {
                    LinkedHashSet<String> set = new LinkedHashSet<>();
                    set.add(choice.uri);
                    set.addAll(candidateUrlsFor(game));
                    return new ArrayList<>(set);
                }
                case AUTO:
                default:
                    return resolveCandidatesFor(context, game, ArtworkSlot.CARD);
            }
        }
        switch (choice.mode) {
            case NONE:
                return Collections.emptyList();
            case PINNED: {
                LinkedHashSet<String> set = new LinkedHashSet<>();
                set.add(choice.uri);
                set.addAll(candidateUrlsFor(game));
                return new ArrayList<>(set);
            }
            case AUTO:
            default:
                return candidateUrlsFor(game);
        }
    }

    /**
     * Ordered deduplicated candidates for the manual Artwork Picker.
     * Sources in order: Local, Publisher, LaunchBox (expanded picker list), Screenshots (picker-only).
     * SteamGridDB is fetched asynchronously by the picker and merged between LaunchBox and Screenshots.
     * Never affects candidateUrlsFor() or automatic artwork selection.
     */
    public static List<ArtCandidate> pickerCandidatesFor(GameEntry game, ArtworkSlot slot) {
        List<ArtCandidate> out = new ArrayList<>();
        if (game == null || game.platform == null) return out;
        Set<String> seen = new LinkedHashSet<>();

        File local = localArtwork(game.romPath, "");
        if (local != null) {
            String uri = "file://" + local.getAbsolutePath();
            if (seen.add(uri)) out.add(new ArtCandidate(uri, uri, "Local art", ArtSource.LOCAL, 0, 0));
        }
        if (slot == ArtworkSlot.BACKDROP) {
            File localHero = localArtwork(game.romPath, "_hero");
            if (localHero != null) {
                String uri = "file://" + localHero.getAbsolutePath();
                if (seen.add(uri)) out.add(new ArtCandidate(uri, uri, "Local backdrop", ArtSource.LOCAL, 0, 0));
            }
        }
        String banner = publisherBanner(game);
        if (banner != null && seen.add(banner)) {
            out.add(new ArtCandidate(banner, banner, "Publisher", ArtSource.PUBLISHER, 0, 0));
        }
        LaunchBoxIndex art = LaunchBoxIndex.find(game);
        if (art != null) {
            int idx = 1;
            for (String url : art.pickerArtUrls) {
                if (url != null && !url.isEmpty() && seen.add(url)) {
                    out.add(new ArtCandidate(url, url, "LaunchBox " + idx, ArtSource.LAUNCHBOX, 0, 0));
                    idx++;
                }
            }
        }
        List<String> gameplayUrls = remoteCandidateUrlsFor(game.platform, game.fileName);
        if (!gameplayUrls.isEmpty()) {
            String primary = gameplayUrls.get(0);
            if (seen.add(primary)) {
                out.add(new ArtCandidate(primary, primary, "Gameplay", ArtSource.SCREENSHOTS, 0, 0, gameplayUrls));
            }
        }
        List<String> titleUrls = titleScreenCandidateUrlsFor(game.platform, game.fileName);
        if (!titleUrls.isEmpty()) {
            String primary = titleUrls.get(0);
            if (seen.add(primary)) {
                out.add(new ArtCandidate(primary, primary, "Title screen", ArtSource.SCREENSHOTS, 0, 0, titleUrls));
            }
        }
        return out;
    }

    /** Returns ordered Auto candidate URIs (local sidecar first, then publisher banner, then LaunchBox art). */
    public static List<String> candidateUrlsFor(GameEntry game) {
        if (game == null || game.platform == null) return new ArrayList<>();
        List<String> out = new ArrayList<>();

        File local = localArtwork(game.romPath, "");
        if (local != null) out.add("file://" + local.getAbsolutePath());
        String banner = publisherBanner(game);
        if (banner != null) out.add(banner);
        LaunchBoxIndex art = LaunchBoxIndex.find(game);
        if (art != null) out.addAll(art.artUrls);
        return out;
    }

    private static String publisherBanner(GameEntry game) {
        SnesMetadata known = SnesMetadata.find(game);
        if (known != null && known.banner != null) return known.banner;
        if (SnesMetadata.isMarioWorldHack(game) || game.fileName == null) return null;
        String directory;
        switch (game.platform) {
            case N64: directory = "nintendo_7/"; break;
            case GBA: directory = "game_boy_advance_7/"; break;
            case GBC: directory = "game_boy_color_5/"; break;
            case SNES: directory = "super_nintendo_5/"; break;
            case NDS: directory = "nintendo_ds_22/"; break;
            default: return null;
        }
        String title = ConsolePlatform.cleanGameTitle(game.fileName);
        String slug = title.replaceAll("[^a-zA-Z0-9]", "");
        if (slug.isEmpty()) return null;
        String prefix = "https://www.nintendo.com/eu/media/images/10_share_images/games_15/" + directory;
        if (game.platform == ConsolePlatform.N64 && (slug.equals("SuperMario64")
                || slug.equals("DonkeyKong64") || slug.equals("PaperMario"))) {
            return prefix + "SI_N64_" + slug + ".jpg";
        }
        if (game.platform == ConsolePlatform.GBC && slug.equals("PokemonCrystalVersion")) {
            return prefix + "H2x1_GBC_PokemonCrystal_enGB_image1280w.jpg";
        }
        return prefix + "H2x1_" + game.platform.name() + "_" + slug + "_image1280w.jpg";
    }

    /** Pure, JVM-testable ordered remote gameplay snapshot URLs for a platform + ROM filename. */
    public static List<String> remoteCandidateUrlsFor(ConsolePlatform platform, String fileName) {
        return libretroFolderUrlsFor(platform, fileName, "Named_Snaps");
    }

    /** Pure, JVM-testable ordered remote title screen URLs for a platform + ROM filename (picker-only). */
    public static List<String> titleScreenCandidateUrlsFor(ConsolePlatform platform, String fileName) {
        return libretroFolderUrlsFor(platform, fileName, "Named_Titles");
    }

    private static List<String> libretroFolderUrlsFor(ConsolePlatform platform, String fileName, String folder) {
        List<String> urls = new ArrayList<>();
        if (platform == null || fileName == null || fileName.isEmpty()) return urls;
        String repoSlug = libretroRepoSlug(platform);
        if (repoSlug == null) return urls;

        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        if (baseName.isEmpty()) return urls;

        List<String> nameVariants = buildNameVariants(baseName);
        for (String variant : nameVariants) {
            urls.add(RAW_BASE + repoSlug + "/master/" + folder + "/" + encodePathSegment(variant + ".png"));
        }
        return urls;
    }

    /** Convenience primary snapshot URL (first candidate). */
    public static String snapshotUrlFor(GameEntry game) {
        if (game == null || game.platform == null) return null;
        return snapshotUrlFor(game.platform, game.fileName);
    }

    public static String snapshotUrlFor(ConsolePlatform platform, String fileName) {
        List<String> urls = remoteCandidateUrlsFor(platform, fileName);
        return urls.isEmpty() ? null : urls.get(0);
    }

    static List<String> buildNameVariants(String rawBaseName) {
        Set<String> set = new LinkedHashSet<>();
        String exact = sanitizeLibretroName(rawBaseName);
        if (!exact.isEmpty()) set.add(exact);

        // Strip revision & hardware enhancement tags while preserving region:
        // e.g. "Pokemon - Crystal Version (USA, Europe) (Rev 1)" -> "Pokemon - Crystal Version (USA, Europe)"
        String noRev = exact
                .replaceAll("\\s*\\(Rev\\s*[^)]*\\)", "")
                .replaceAll("\\s*\\(SGB Enhanced\\)", "")
                .replaceAll("\\s*\\(CGB\\+SGB Enhanced\\)", "")
                .replaceAll("\\s*\\(GB Compatible\\)", "")
                .replaceAll("\\s*\\(Rumble Version\\)", "")
                .replaceAll("\\s*\\(En(?:,[A-Za-z]{2})+\\)", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (!noRev.isEmpty()) set.add(noRev);

        // Clean title stem + standard No-Intro region fallbacks
        int paren = exact.indexOf('(');
        String stem = (paren > 0 ? exact.substring(0, paren) : exact).trim();
        if (!stem.isEmpty()) {
            set.add(stem + " (USA)");
            set.add(stem + " (USA, Europe)");
            set.add(stem + " (World)");
        }
        return new ArrayList<>(set);
    }

    public static String libretroRepoSlug(ConsolePlatform platform) {
        if (platform == null) return null;
        switch (platform) {
            case SNES:
                return "Nintendo_-_Super_Nintendo_Entertainment_System";
            case NES:
                return "Nintendo_-_Nintendo_Entertainment_System";
            case N64:
                return "Nintendo_-_Nintendo_64";
            case GBA:
                return "Nintendo_-_Game_Boy_Advance";
            case GBC:
                return "Nintendo_-_Game_Boy_Color";
            case GB:
                return "Nintendo_-_Game_Boy";
            case PSX:
                return "Sony_-_PlayStation";
            case GENESIS:
                return "Sega_-_Mega_Drive_-_Genesis";
            case NDS:
                return "Nintendo_-_Nintendo_DS";
            case PSP:
                return "Sony_-_PlayStation_Portable";
            case DREAMCAST:
                return "Sega_-_Dreamcast";
            case SMS:
                return "Sega_-_Master_System_-_Mark_III";
            case GG:
                return "Sega_-_Game_Gear";
            case PCE:
                return "NEC_-_PC_Engine_-_TurboGrafx_16";
            case ATARI2600:
                return "Atari_-_2600";
            default:
                return null;
        }
    }

    static String sanitizeLibretroName(String name) {
        return name.replaceAll("[&*/:`<>?\\\\|\"]", "_").trim();
    }

    static String encodePathSegment(String segment) {
        try {
            return URLEncoder.encode(segment, "UTF-8")
                    .replace("+", "%20")
                    .replace("%28", "(")
                    .replace("%29", ")")
                    .replace("%2C", ",")
                    .replace("%27", "'")
                    .replace("%21", "!");
        } catch (UnsupportedEncodingException e) {
            return segment.replace(" ", "%20");
        }
    }
}
