package com.crispy.launcher.home;

import android.graphics.drawable.Drawable;

/**
 * A single item displayed in CrispyLauncher's Home carousel.
 */
public final class HomeItem {
    public enum Kind {
        APP,
        CONSOLE,
        GAME,
        MEDIA,
        PLACEHOLDER
    }

    public final String id;
    public final Kind kind;
    public final String title;
    public final String subtitle;
    public final String packageName;
    public final Drawable icon;
    public final int backdropTintColor;

    public HomeItem(
            String id,
            Kind kind,
            String title,
            String subtitle,
            String packageName,
            Drawable icon,
            int backdropTintColor
    ) {
        this.id = id;
        this.kind = kind;
        this.title = title;
        this.subtitle = subtitle;
        this.packageName = packageName;
        this.icon = icon;
        this.backdropTintColor = backdropTintColor;
    }
}
