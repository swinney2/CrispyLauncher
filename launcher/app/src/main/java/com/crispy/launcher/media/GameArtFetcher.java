package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * API-key-free Libretro Thumbnails URL builder using the verified GitHub raw origin:
 * https://raw.githubusercontent.com/libretro-thumbnails/<System_Repo>/master/<Type>/<File>.png
 *
 * Produces an ordered candidate chain for each ROM:
 * 1. Local sidecar image next to the ROM (<stem>.png / <stem>.jpg)
 * 2. Exact No-Intro filename in Named_Snaps
 * 3. Cleaned region/revision variants in Named_Snaps (e.g. stripping (Rev 1), (SGB Enhanced), (En,Fr))
 * 4. Exact + cleaned variants in Named_Boxarts (rendered via full-bleed blurred-backdrop composite)
 */
public final class GameArtFetcher {

    private static final String RAW_BASE = "https://raw.githubusercontent.com/libretro-thumbnails/";

    private GameArtFetcher() {}

    /** Primary canonical key for caching & deduplication of a game's artwork. */
    public static String primaryKeyFor(GameEntry game) {
        if (game == null || game.platform == null) return null;
        return "gameart:v2:" + game.platform.id + ":" + (game.fileName != null ? game.fileName : game.id);
    }

    /** Returns ordered candidate URIs (local sidecar first, then GitHub raw Snaps -> Boxarts). */
    public static List<String> candidateUrlsFor(GameEntry game) {
        if (game == null || game.platform == null) return new ArrayList<>();
        List<String> out = new ArrayList<>();

        // 1. Local sidecar art beside the ROM (great for ROM hacks!)
        if (game.romPath != null && !game.romPath.startsWith("content://")) {
            int dot = game.romPath.lastIndexOf('.');
            if (dot > 0) {
                String stemPath = game.romPath.substring(0, dot);
                File png = new File(stemPath + ".png");
                if (png.isFile()) out.add("file://" + png.getAbsolutePath());
                File jpg = new File(stemPath + ".jpg");
                if (jpg.isFile()) out.add("file://" + jpg.getAbsolutePath());
            }
        }

        out.addAll(remoteCandidateUrlsFor(game.platform, game.fileName));
        return out;
    }

    /** Pure, JVM-testable ordered remote candidate URLs for a platform + ROM filename. */
    public static List<String> remoteCandidateUrlsFor(ConsolePlatform platform, String fileName) {
        List<String> urls = new ArrayList<>();
        if (platform == null || fileName == null || fileName.isEmpty()) return urls;
        String repoSlug = libretroRepoSlug(platform);
        if (repoSlug == null) return urls;

        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        if (baseName.isEmpty()) return urls;

        List<String> nameVariants = buildNameVariants(baseName);
        // Snaps first (gameplay landscape), then Boxarts (full-bleed composite)
        for (String variant : nameVariants) {
            urls.add(RAW_BASE + repoSlug + "/master/Named_Snaps/" + encodePathSegment(variant + ".png"));
        }
        for (String variant : nameVariants) {
            urls.add(RAW_BASE + repoSlug + "/master/Named_Boxarts/" + encodePathSegment(variant + ".png"));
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
