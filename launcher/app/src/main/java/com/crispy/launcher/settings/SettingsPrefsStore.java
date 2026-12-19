package com.crispy.launcher.settings;

import android.content.Context;
import android.content.SharedPreferences;

import com.crispy.launcher.home.HomeRow;
import com.crispy.launcher.media.BackdropLook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent appearance and Home row settings for CrispyLauncher.
 * Defaults follow docs/crispy/UI_UX_Implementation_Notes.md:
 * - Frosted glass: On (default true)
 * - Surface opacity: 65% (0-100%, 5% steps)
 * - Backdrop look: Cinematic
 * - Backdrop blur: High (1.0x look sigma)
 * - Backdrop brightness: 100% of active look's brightness (25-150%, 5% steps)
 * - Bloom, Color, Edge fade: default to active look's own values
 * - Home rows: all 5 visible in canonical order (at least 1 row must always stay visible)
 */
public final class SettingsPrefsStore {

    public enum BlurLevel {
        OFF("Off", 0, 0f),
        LOW("Low", 8, 0.5f),
        MEDIUM("Medium", 16, 0.75f),
        HIGH("High", 24, 1.0f);

        public final String label;
        public final int radius;
        public final float scale;

        BlurLevel(String label, int radius, float scale) {
            this.label = label;
            this.radius = radius;
            this.scale = scale;
        }

        public static BlurLevel fromName(String name) {
            if (name != null) {
                for (BlurLevel b : values()) {
                    if (b.name().equals(name)) return b;
                }
            }
            return HIGH;
        }

        public BlurLevel next() {
            BlurLevel[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public BlurLevel prev() {
            BlurLevel[] all = values();
            return all[(ordinal() - 1 + all.length) % all.length];
        }
    }

    private static final String PREFS_NAME = "crispy_settings_prefs";
    private static final String KEY_ROW_ORDER = "home_row_order";
    private static final String KEY_HIDDEN_ROWS = "home_hidden_rows";
    private static final String KEY_FROSTED_GLASS = "appearance_frosted_glass";
    private static final String KEY_SURFACE_OPACITY = "appearance_surface_opacity";
    private static final String KEY_BACKDROP_ENABLED = "appearance_backdrop_enabled";
    private static final String KEY_BACKDROP_LOOK = "appearance_backdrop_look";
    private static final String KEY_BACKDROP_BLUR = "appearance_backdrop_blur";
    private static final String KEY_BACKDROP_BRIGHTNESS_SCALE = "appearance_backdrop_brightness_scale";
    private static final String KEY_BACKDROP_BLOOM = "appearance_backdrop_bloom";
    private static final String KEY_BACKDROP_COLOR = "appearance_backdrop_color";
    private static final String KEY_BACKDROP_COLOR_V2_MIGRATED = "appearance_backdrop_color_v2_migrated";
    private static final String KEY_BACKDROP_EDGE_FADE = "appearance_backdrop_edge_fade";
    private static final String KEY_SHOW_STATUS_BAR = "appearance_show_status_bar";

    private final SharedPreferences prefs;

    public SettingsPrefsStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        migrateLegacyBackdropColorIfNeeded();
    }

    private void migrateLegacyBackdropColorIfNeeded() {
        if (prefs.getBoolean(KEY_BACKDROP_COLOR_V2_MIGRATED, false)) return;
        SharedPreferences.Editor editor = prefs.edit();
        int raw = prefs.getInt(KEY_BACKDROP_COLOR, -1);
        int migrated = migrateLegacyBackdropColor(getBackdropLook(), raw);
        if (migrated < 0 && raw >= 0) {
            editor.remove(KEY_BACKDROP_COLOR);
        }
        editor.putBoolean(KEY_BACKDROP_COLOR_V2_MIGRATED, true).apply();
    }

    /**
     * Pure testable migration helper: returns -1 (reset to new Look default) if savedRawColor
     * matched the active Look's old default, otherwise returns savedRawColor untouched.
     */
    public static int migrateLegacyBackdropColor(BackdropLook activeLook, int savedRawColor) {
        if (savedRawColor < 0) return -1;
        BackdropLook look = activeLook != null ? activeLook : BackdropLook.CINEMATIC;
        return savedRawColor == look.legacyColorPct ? -1 : savedRawColor;
    }

    public List<HomeRow> getRowOrder() {
        String raw = prefs.getString(KEY_ROW_ORDER, "");
        return parseRowOrder(raw);
    }

    public void saveRowOrder(List<HomeRow> rows) {
        StringBuilder sb = new StringBuilder();
        for (HomeRow r : rows) {
            if (sb.length() > 0) sb.append(',');
            sb.append(r.id);
        }
        prefs.edit().putString(KEY_ROW_ORDER, sb.toString()).apply();
    }

    public Set<String> getHiddenRowIds() {
        String raw = prefs.getString(KEY_HIDDEN_ROWS, "");
        Set<String> hidden = new HashSet<>();
        if (!raw.isEmpty()) {
            for (String p : raw.split(",")) {
                if (!p.isEmpty()) hidden.add(p);
            }
        }
        return hidden;
    }

    public boolean isRowVisible(HomeRow row) {
        return !getHiddenRowIds().contains(row.id);
    }

    /** Returns ordered list of currently visible Home rows (guaranteed non-empty). */
    public List<HomeRow> getVisibleRows() {
        Set<String> hidden = getHiddenRowIds();
        List<HomeRow> visible = new ArrayList<>();
        for (HomeRow r : getRowOrder()) {
            if (!hidden.contains(r.id)) visible.add(r);
        }
        if (visible.isEmpty()) {
            visible.add(HomeRow.APPS);
        }
        return visible;
    }

    /**
     * Toggle row visibility. Refuses to hide the last remaining visible row.
     * Returns true if the toggle succeeded, false if blocked by the >=1 visible row rule.
     */
    public boolean setRowVisible(HomeRow row, boolean visible) {
        Set<String> hidden = getHiddenRowIds();
        if (!visible) {
            if (!canHideRow(row, hidden)) return false;
            hidden.add(row.id);
        } else {
            hidden.remove(row.id);
        }
        StringBuilder sb = new StringBuilder();
        for (String id : hidden) {
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        prefs.edit().putString(KEY_HIDDEN_ROWS, sb.toString()).apply();
        return true;
    }

    public void resetRowsToDefault() {
        prefs.edit()
                .remove(KEY_ROW_ORDER)
                .remove(KEY_HIDDEN_ROWS)
                .apply();
    }

    public boolean isFrostedGlassEnabled() {
        return prefs.getBoolean(KEY_FROSTED_GLASS, true);
    }

    public void setFrostedGlassEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_FROSTED_GLASS, enabled).apply();
    }

    public int getSurfaceOpacity() {
        return clampPercent(prefs.getInt(KEY_SURFACE_OPACITY, 65));
    }

    public void setSurfaceOpacity(int percent) {
        prefs.edit().putInt(KEY_SURFACE_OPACITY, clampPercent(percent)).apply();
    }

    public boolean isBackdropEnabled() {
        return prefs.getBoolean(KEY_BACKDROP_ENABLED, true);
    }

    public void setBackdropEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_BACKDROP_ENABLED, enabled).apply();
    }

    public BackdropLook getBackdropLook() {
        return BackdropLook.fromName(prefs.getString(KEY_BACKDROP_LOOK, BackdropLook.CINEMATIC.name()));
    }

    /** Switches Look and resets Bloom, Color, and Edge fade to that Look's own values. */
    public void setBackdropLook(BackdropLook look) {
        BackdropLook safe = look != null ? look : BackdropLook.CINEMATIC;
        prefs.edit()
                .putString(KEY_BACKDROP_LOOK, safe.name())
                .remove(KEY_BACKDROP_BLOOM)
                .remove(KEY_BACKDROP_COLOR)
                .remove(KEY_BACKDROP_EDGE_FADE)
                .apply();
    }

    public BlurLevel getBackdropBlur() {
        return BlurLevel.fromName(prefs.getString(KEY_BACKDROP_BLUR, BlurLevel.HIGH.name()));
    }

    public void setBackdropBlur(BlurLevel level) {
        prefs.edit().putString(KEY_BACKDROP_BLUR, level.name()).apply();
    }

    /** Scales the active Look's brightness (25-150%, default 100%). Stored under a new key. */
    public int getBackdropBrightness() {
        return clampBrightnessScale(prefs.getInt(KEY_BACKDROP_BRIGHTNESS_SCALE, 100));
    }

    public void setBackdropBrightness(int percent) {
        prefs.edit().putInt(KEY_BACKDROP_BRIGHTNESS_SCALE, clampBrightnessScale(percent)).apply();
    }

    public int getBackdropBloom() {
        int raw = prefs.getInt(KEY_BACKDROP_BLOOM, -1);
        return clampBloom(raw < 0 ? getBackdropLook().bloomPct() : raw);
    }

    public void setBackdropBloom(int percent) {
        prefs.edit().putInt(KEY_BACKDROP_BLOOM, clampBloom(percent)).apply();
    }

    public int getBackdropColor() {
        int raw = prefs.getInt(KEY_BACKDROP_COLOR, -1);
        return clampColor(raw < 0 ? getBackdropLook().colorPct() : raw);
    }

    public void setBackdropColor(int percent) {
        prefs.edit().putInt(KEY_BACKDROP_COLOR, clampColor(percent)).apply();
    }

    /** Edge fade (0-100%, default active Look's edge). Affects only edge alpha, never bars or title. */
    public int getBackdropEdgeFade() {
        int raw = prefs.getInt(KEY_BACKDROP_EDGE_FADE, -1);
        return clampEdgeFade(raw < 0 ? getBackdropLook().edgePct() : raw);
    }

    public void setBackdropEdgeFade(int percent) {
        prefs.edit().putInt(KEY_BACKDROP_EDGE_FADE, clampEdgeFade(percent)).apply();
    }

    public boolean isStatusBarShown() {
        return prefs.getBoolean(KEY_SHOW_STATUS_BAR, true);
    }

    public void setStatusBarShown(boolean shown) {
        prefs.edit().putBoolean(KEY_SHOW_STATUS_BAR, shown).apply();
    }

    // ---- Pure testable helpers -------------------------------------------------------------------

    public static int clampPercent(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static int clampBrightnessScale(int value) {
        return Math.max(25, Math.min(150, value));
    }

    public static int clampBloom(int value) {
        return Math.max(0, Math.min(200, value));
    }

    public static int clampColor(int value) {
        return Math.max(50, Math.min(200, value));
    }

    public static int clampEdgeFade(int value) {
        return Math.max(0, Math.min(100, value));
    }

    public static List<HomeRow> parseRowOrder(String csv) {
        List<HomeRow> result = new ArrayList<>();
        if (csv != null && !csv.isEmpty()) {
            for (String token : csv.split(",")) {
                for (HomeRow r : HomeRow.values()) {
                    if (r.id.equals(token) && !result.contains(r)) {
                        result.add(r);
                    }
                }
            }
        }
        for (HomeRow r : HomeRow.values()) {
            if (!result.contains(r)) result.add(r);
        }
        return result;
    }

    public static boolean canHideRow(HomeRow target, Set<String> currentHidden) {
        int visibleCount = 0;
        for (HomeRow r : HomeRow.values()) {
            if (!currentHidden.contains(r.id) && r != target) {
                visibleCount++;
            }
        }
        return visibleCount >= 1;
    }

    public static List<HomeRow> moveRow(List<HomeRow> current, int index, int delta) {
        List<HomeRow> next = new ArrayList<>(current);
        int target = index + delta;
        if (index < 0 || index >= next.size() || target < 0 || target >= next.size()) {
            return next;
        }
        HomeRow item = next.remove(index);
        next.add(target, item);
        return next;
    }

    public static List<HomeRow> defaultRowOrder() {
        return new ArrayList<>(Arrays.asList(HomeRow.values()));
    }
}
