package com.crispy.launcher.media;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * Pure, API-key-free Libretro Thumbnails URL builder for retro game screenshots (`Named_Snaps`).
 * Follows Libretro's official filename sanitization rules (reserved characters replaced with `_`).
 */
public final class GameArtFetcher {

    private static final String BASE_URL = "https://thumbnails.libretro.com/";

    private GameArtFetcher() {}

    public static String snapshotUrlFor(GameEntry game) {
        if (game == null || game.platform == null) return null;
        return snapshotUrlFor(game.platform, game.fileName);
    }

    public static String snapshotUrlFor(ConsolePlatform platform, String fileName) {
        if (platform == null || fileName == null || fileName.isEmpty()) return null;
        String systemDir = libretroSystemDir(platform);
        if (systemDir == null) return null;

        int dot = fileName.lastIndexOf('.');
        String baseName = dot > 0 ? fileName.substring(0, dot) : fileName;
        if (baseName.isEmpty()) return null;

        String sanitized = sanitizeLibretroName(baseName);
        return BASE_URL + encodePathSegment(systemDir) + "/Named_Snaps/" + encodePathSegment(sanitized + ".png");
    }

    public static String libretroSystemDir(ConsolePlatform platform) {
        if (platform == null) return null;
        switch (platform) {
            case SNES:
                return "Nintendo - Super Nintendo Entertainment System";
            case NES:
                return "Nintendo - Nintendo Entertainment System";
            case N64:
                return "Nintendo - Nintendo 64";
            case GBA:
                return "Nintendo - Game Boy Advance";
            case GBC:
                return "Nintendo - Game Boy Color";
            case GB:
                return "Nintendo - Game Boy";
            case PSX:
                return "Sony - PlayStation";
            case GENESIS:
                return "Sega - Mega Drive - Genesis";
            case NDS:
                return "Nintendo - Nintendo DS";
            case PSP:
                return "Sony - PlayStation Portable";
            case DREAMCAST:
                return "Sega - Dreamcast";
            case SMS:
                return "Sega - Master System - Mark III";
            case GG:
                return "Sega - Game Gear";
            case PCE:
                return "NEC - PC Engine - TurboGrafx 16";
            case ATARI2600:
                return "Atari - 2600";
            default:
                return null;
        }
    }

    static String sanitizeLibretroName(String name) {
        // Libretro thumbnail servers replace & * / : ` < > ? \ | " with _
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
