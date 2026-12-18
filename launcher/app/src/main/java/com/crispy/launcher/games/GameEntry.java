package com.crispy.launcher.games;

/**
 * A single scanned ROM entry in CrispyLauncher's game library.
 */
public final class GameEntry {
    public final String id;
    public final ConsolePlatform platform;
    public final String title;
    public final String fileName;
    public final String romPath;
    public final long lastPlayedMs;

    public GameEntry(
            String id,
            ConsolePlatform platform,
            String title,
            String fileName,
            String romPath,
            long lastPlayedMs
    ) {
        this.id = id;
        this.platform = platform;
        this.title = title;
        this.fileName = fileName;
        this.romPath = romPath;
        this.lastPlayedMs = lastPlayedMs;
    }

    public static String stableId(ConsolePlatform platform, String romPath) {
        return "game:" + platform.id + ":" + romPath;
    }

    public GameEntry withLastPlayed(long timestampMs) {
        return new GameEntry(id, platform, title, fileName, romPath, timestampMs);
    }
}
