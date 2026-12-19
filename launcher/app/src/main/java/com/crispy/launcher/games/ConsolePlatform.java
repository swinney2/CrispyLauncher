package com.crispy.launcher.games;

import com.gathin.tvhome.R;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Supported retro consoles matching the definitive icon sheet (reference 17)
 * and RetroArch 64-bit Android core filenames.
 */
public enum ConsolePlatform {
    SNES(
            "snes",
            "Super Nintendo",
            "SNES",
            R.drawable.ic_console_snes,
            0xFF131924,
            0xFF8E6BD0,
            1991_0800,
            "snes9x_libretro_android.so",
            Arrays.asList("sfc", "smc", "fig", "swc")
    ),
    NES(
            "nes",
            "NES",
            "NES",
            R.drawable.ic_console_nes,
            0xFF1E1417,
            0xFFC8362F,
            1985_0000,
            "fceumm_libretro_android.so",
            Arrays.asList("nes", "unf", "fds")
    ),
    N64(
            "n64",
            "Nintendo 64",
            "Nintendo 64",
            R.drawable.ic_console_n64,
            0xFF141D18,
            0xFF3558D6,
            1996_0000,
            "mupen64plus_next_gles3_libretro_android.so",
            Arrays.asList("z64", "n64", "v64")
    ),
    PSX(
            "psx",
            "PlayStation",
            "PlayStation",
            R.drawable.ic_console_psx,
            0xFF141724,
            0xFF8494AC,
            1995_0000,
            "pcsx_rearmed_libretro_android.so",
            Arrays.asList("chd", "pbp", "cue", "m3u")
    ),
    GBA(
            "gba",
            "Game Boy Advance",
            "Game Boy Advance",
            R.drawable.ic_console_gba,
            0xFF181424,
            0xFF5B4BD1,
            2001_0000,
            "mgba_libretro_android.so",
            Collections.singletonList("gba")
    ),
    GBC(
            "gbc",
            "Game Boy Color",
            "Game Boy Color",
            R.drawable.ic_console_gbc,
            0xFF1A1624,
            0xFF12A5A5,
            1998_0000,
            "gambatte_libretro_android.so",
            Collections.singletonList("gbc")
    ),
    GB(
            "gb",
            "Game Boy",
            "Game Boy",
            R.drawable.ic_console_gb,
            0xFF161C16,
            0xFF8E9B32,
            1989_0700,
            "gambatte_libretro_android.so",
            Collections.singletonList("gb")
    ),
    GENESIS(
            "genesis",
            "Sega Genesis",
            "Genesis",
            R.drawable.ic_console_genesis,
            0xFF141822,
            0xFF1F5FE0,
            1989_0814,
            "genesis_plus_gx_libretro_android.so",
            Arrays.asList("md", "gen", "smd", "68k")
    ),
    NDS(
            "nds",
            "Nintendo DS",
            "Nintendo DS",
            R.drawable.ic_console_nds,
            0xFF191922,
            0xFFE8788F,
            2004_0000,
            "melonds_libretro_android.so",
            Arrays.asList("nds", "dsi")
    ),
    PSP(
            "psp",
            "PlayStation Portable",
            "PSP",
            R.drawable.ic_console_psp,
            0xFF151824,
            0xFF1F78E0,
            2005_0000,
            "ppsspp_libretro_android.so",
            Collections.singletonList("cso")
    ),
    DREAMCAST(
            "dreamcast",
            "Dreamcast",
            "Dreamcast",
            R.drawable.ic_console_dreamcast,
            0xFF1E1714,
            0xFFF07A1E,
            1999_0000,
            "flycast_libretro_android.so",
            Arrays.asList("cdi", "gdi")
    ),
    SMS(
            "sms",
            "Master System",
            "Master System",
            R.drawable.ic_console_sms,
            0xFF161820,
            0xFFA9B4C0,
            1986_0000,
            "genesis_plus_gx_libretro_android.so",
            Collections.singletonList("sms")
    ),
    GG(
            "gg",
            "Game Gear",
            "Game Gear",
            R.drawable.ic_console_gg,
            0xFF161A22,
            0xFF18B4C6,
            1991_0400,
            "genesis_plus_gx_libretro_android.so",
            Collections.singletonList("gg")
    ),
    PCE(
            "pce",
            "TurboGrafx-16",
            "TurboGrafx-16",
            R.drawable.ic_console_pce,
            0xFF1E1614,
            0xFFE5691A,
            1989_0829,
            "mednafen_pce_fast_libretro_android.so",
            Collections.singletonList("pce")
    ),
    ATARI2600(
            "atari2600",
            "Atari 2600",
            "Atari 2600",
            R.drawable.ic_console_atari2600,
            0xFF1D1814,
            0xFFD9A63A,
            1977_0000,
            "stella_libretro_android.so",
            Collections.singletonList("a26")
    );

    public final String id;
    public final String displayName;
    public final String shortLabel;
    public final int iconRes;
    public final int backdropTint;
    /** Signature console card glow color (distinct from near-black backdropTint). */
    public final int glowColor;
    /** North American release date as yyyy_mmdd (zeros where only the year or month matters). Display order only. */
    public final int releaseOrder;
    public final String retroArchCore;
    public final List<String> extensions;

    ConsolePlatform(
            String id,
            String displayName,
            String shortLabel,
            int iconRes,
            int backdropTint,
            int glowColor,
            int releaseOrder,
            String retroArchCore,
            List<String> extensions
    ) {
        this.id = id;
        this.displayName = displayName;
        this.shortLabel = shortLabel;
        this.iconRes = iconRes;
        this.backdropTint = backdropTint;
        this.glowColor = glowColor;
        this.releaseOrder = releaseOrder;
        this.retroArchCore = retroArchCore;
        this.extensions = Collections.unmodifiableList(extensions);
    }

    /** Every console, oldest first. Use this wherever consoles are shown; values() is the file detection order. */
    public static List<ConsolePlatform> inReleaseOrder() {
        List<ConsolePlatform> sorted = Arrays.asList(values());
        sorted.sort(Comparator.comparingInt(p -> p.releaseOrder));
        return sorted;
    }

    public static ConsolePlatform fromId(String id) {
        if (id == null) return null;
        for (ConsolePlatform p : values()) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    public static String extensionOf(String filename) {
        if (filename == null) return "";
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) return "";
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static ConsolePlatform detectByExtension(String filename) {
        String ext = extensionOf(filename);
        if (ext.isEmpty()) return null;
        for (ConsolePlatform p : values()) {
            if (p.extensions.contains(ext)) return p;
        }
        return null;
    }

    /** Archives like .zip/.7z/.rar are ambiguous and queued for review rather than auto-assigned. */
    public static boolean isAmbiguousArchive(String filename) {
        String ext = extensionOf(filename);
        return "zip".equals(ext) || "7z".equals(ext) || "rar".equals(ext) || "bin".equals(ext) || "iso".equals(ext);
    }

    /**
     * Clean a ROM filename into a readable display title:
     * "Super Mario World (USA).sfc" -> "Super Mario World"
     * "Pokemon - Emerald Version (USA, Europe).gba" -> "Pokemon - Emerald Version"
     */
    public static String cleanGameTitle(String filename) {
        if (filename == null || filename.isEmpty()) return "";
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        // Strip trailing parenthetical/bracketed region, revision, or version tags
        String cleaned = base.replaceAll("\\s*\\([^)]*\\)", "")
                .replaceAll("\\s*\\[[^]]*\\]", "")
                .replace('_', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        return cleaned.isEmpty() ? base.trim() : cleaned;
    }
}
