package com.crispy.launcher.home;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

/**
 * A single item displayed in CrispyLauncher's Home carousel.
 * Supports monochrome icon cards (Apps, Consoles, Games without art) AND
 * landscape artwork cards with optional verified playback progress (Continue Watching).
 */
public final class HomeItem {
    public enum Kind {
        APP,
        CONSOLE,
        GAME,
        MEDIA,
        ACTION,
        PLACEHOLDER
    }

    public final String id;
    public final Kind kind;
    public final String title;
    public final String subtitle;
    public final String packageName;
    public final Drawable icon;
    public final int backdropTintColor;
    public final String artworkUri;
    public Bitmap artworkBitmap;
    /** True for 4:3 / handheld game snaps (fit inside dark matte aperture); false for 16:9 posters (center-crop). */
    public final boolean artworkFitCenter;
    /** True when the card art is explicitly pinned so wide banners render center-cropped to match the picker. */
    public boolean artworkCenterCrop;
    /** Signature glow color for CONSOLE cards only (0 = no colored glow). */
    public int consoleGlowColor;
    /** Verified playback progress (0..1), or -1f when unavailable (never faked). */
    public final float progressFraction;
    public final String intentUri;

    public HomeItem(
            String id,
            Kind kind,
            String title,
            String subtitle,
            String packageName,
            Drawable icon,
            int backdropTintColor
    ) {
        this(id, kind, title, subtitle, packageName, icon, backdropTintColor, null, null, false, -1f, null);
    }

    public HomeItem(
            String id,
            Kind kind,
            String title,
            String subtitle,
            String packageName,
            Drawable icon,
            int backdropTintColor,
            String artworkUri,
            Bitmap artworkBitmap,
            float progressFraction,
            String intentUri
    ) {
        this(id, kind, title, subtitle, packageName, icon, backdropTintColor, artworkUri, artworkBitmap, false, progressFraction, intentUri);
    }

    public HomeItem(
            String id,
            Kind kind,
            String title,
            String subtitle,
            String packageName,
            Drawable icon,
            int backdropTintColor,
            String artworkUri,
            Bitmap artworkBitmap,
            boolean artworkFitCenter,
            float progressFraction,
            String intentUri
    ) {
        this.id = id;
        this.kind = kind;
        this.title = title;
        this.subtitle = subtitle;
        this.packageName = packageName;
        this.icon = icon;
        this.backdropTintColor = backdropTintColor;
        this.artworkUri = artworkUri;
        this.artworkBitmap = artworkBitmap;
        this.artworkFitCenter = artworkFitCenter;
        this.progressFraction = progressFraction;
        this.intentUri = intentUri;
    }
}
