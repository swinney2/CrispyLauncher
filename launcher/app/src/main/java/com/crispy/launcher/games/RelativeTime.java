package com.crispy.launcher.games;

/**
 * Formats truthful relative last-played timestamps for Continue Playing and Game Details.
 */
public final class RelativeTime {
    private RelativeTime() {}

    public static String formatLastPlayed(long lastPlayedMs, long nowMs) {
        if (lastPlayedMs <= 0L) return "Not played yet";
        long diffMs = Math.max(0L, nowMs - lastPlayedMs);
        long mins = diffMs / 60_000L;
        if (mins < 1L) return "Last played just now";
        if (mins < 60L) return "Last played " + mins + "m ago";
        long hours = mins / 60L;
        if (hours < 24L) return "Last played " + hours + "h ago";
        long days = hours / 24L;
        return "Last played " + days + "d ago";
    }
}
