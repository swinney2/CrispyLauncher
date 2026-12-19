package com.crispy.launcher.home;

/**
 * Canonical constants from tools/design/one-light-settings.txt.
 * Kept free of Android types so they can be verified directly in JVM tests.
 */
public final class OneLightTokens {

    // Rows (ribbon.frag already carries H/SO/BR/CO/SP/SW/SI/SG/WA/DR/AU/BM/IC)
    public static final float ROW_SPOT_WIDTH = 0.11f;
    public static final float ROW_Y = 0.80f;

    // Tabs and header
    public static final float SMALL_HEIGHT = 0.06f;
    public static final float SMALL_BRIGHTNESS = 0.39f;
    public static final float SMALL_SPOT = 1.26f;
    public static final float SMALL_SPOT_WIDTH = 0.085f;
    public static final float SMALL_SIDES = 0.19f;
    public static final float ROW_WHEN_LEFT = 0.49f;

    // Menus
    public static final boolean MENU_PANEL = true;
    public static final float MENU_HEIGHT = 0.07f;
    public static final float MENU_BRIGHTNESS = 0.50f;
    public static final float MENU_SPOT = 0.28f;
    public static final float MENU_SPOT_WIDTH = 0.07f;
    public static final float MENU_SIDES = 0.25f;
    public static final float MENU_REACH = 0.40f;
    public static final float MENU_ITEM_SIZE = 1.75f;

    // Details
    public static final float ACTION_HEIGHT = 0.105f;
    public static final float ACTION_BRIGHTNESS = 0.38f;
    public static final float ACTION_SPOT = 1.15f;
    public static final float ACTION_SPOT_WIDTH = 0.13f;
    public static final float ACTION_SIDES = 0.35f;
    public static final float DETAILS_ART_SIZE = 2.02f;

    // Icons
    public static final float FILLED_ICON_SIZE = 0.74f;
    public static final float TILE_SPACING = 1.0f;

    // Art
    public static final float CARD_SIZE = 1.0f;
    public static final float CARD_MELT = 0.06f;
    public static final float CARD_MELT_SIDES = 0.34f;
    public static final float CARD_RIPPLE = 0.57f;
    public static final float CARD_BLEED = 0.27f;
    public static final float CARD_BLEED_REACH = 0.28f;
    public static final float CARD_SIDE_LIGHT = 0.62f;

    // Text
    public static final float TITLE_SIZE_CQW = 4.7f;
    public static final float SUBTITLE_ALPHA = 0.60f;
    public static final float QUIET_ALPHA = 0.60f;
    public static final float FOCUS_TEXT_SCALE = 1.20f;

    // Motion
    public static final long SLIDE_MS = 700L;
    public static final long LIGHT_TRAVEL_MS = 630L;
    public static final long LIGHT_TRAIL_MS = 90L;
    public static final long TEXT_FADE_MS = 450L;
    public static final float DRIFT_SPEED = 1.0f;

    private OneLightTokens() {}
}
