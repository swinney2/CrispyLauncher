package com.crispy.launcher.media;

/**
 * A verified Continue Watching item read from Android TV's Watch Next or preview channels.
 * progressFraction is -1f unless both playback position and duration are verified > 0.
 */
public final class ContinueWatchingItem {
    public final String id;
    public final String packageName;
    public final String title;
    public final String subtitle;
    public final String posterArtUri;
    public final String intentUri;
    public final float progressFraction;
    public final long engagementTimeMs;

    public ContinueWatchingItem(
            String id,
            String packageName,
            String title,
            String subtitle,
            String posterArtUri,
            String intentUri,
            float progressFraction,
            long engagementTimeMs
    ) {
        this.id = id;
        this.packageName = packageName;
        this.title = title;
        this.subtitle = subtitle;
        this.posterArtUri = posterArtUri;
        this.intentUri = intentUri;
        this.progressFraction = progressFraction;
        this.engagementTimeMs = engagementTimeMs;
    }
}
