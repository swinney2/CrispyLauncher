package com.crispy.launcher.home;

/**
 * The five canonical Home rows defined in docs/crispy/UI_UX_Implementation_Notes.md.
 */
public enum HomeRow {
    CONTINUE_WATCHING("continue_watching", "Continue Watching", "Nothing in Continue Watching yet"),
    APPS("apps", "Apps", "Installed apps"),
    GAMES("games", "Games", "Add a game folder in Phase 4 to browse consoles"),
    CONTINUE_PLAYING("continue_playing", "Continue Playing", "Recently played games will appear here"),
    FAVOURITES("favourites", "Favourites", "Pin your favourite apps and games here");

    public final String id;
    public final String label;
    public final String emptyHint;

    HomeRow(String id, String label, String emptyHint) {
        this.id = id;
        this.label = label;
        this.emptyHint = emptyHint;
    }
}
