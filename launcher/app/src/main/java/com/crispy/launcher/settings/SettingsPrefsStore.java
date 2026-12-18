package com.crispy.launcher.settings;

import android.content.Context;
import android.content.SharedPreferences;

import com.crispy.launcher.home.HomeRow;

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
 * - Backdrop blur: High
 * - Backdrop brightness: 25% (0-100%, 5% steps)
 * - Home rows: all 5 visible in canonical order (at least 1 row must always stay visible)
 */
public final class SettingsPrefsStore {

    public enum BlurLevel {
        OFF("Off", 0),
        LOW("Low", 8),
        MEDIUM("Medium", 16),
        HIGH("High", 24);

        public final String label;
        public final int radius;

        BlurLevel(String label, int radius) {
            this.label = label;
            this.radius = radius;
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
    private static final String KEY_BACKDROP_BLUR = "appearance_backdrop_blur";
    private static final String KEY_BACKDROP_BRIGHTNESS = "appearance_backdrop_brightness";
    private static final String KEY_SHOW_STATUS_BAR = "appearance_show_status_bar";

    private final SharedPreferences prefs;

    public SettingsPrefsStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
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

    public BlurLevel getBackdropBlur() {
        return BlurLevel.fromName(prefs.getString(KEY_BACKDROP_BLUR, BlurLevel.HIGH.name()));
    }

    public void setBackdropBlur(BlurLevel level) {
        prefs.edit().putString(KEY_BACKDROP_BLUR, level.name()).apply();
    }

    public int getBackdropBrightness() {
        return clampPercent(prefs.getInt(KEY_BACKDROP_BRIGHTNESS, 25));
    }

    public void setBackdropBrightness(int percent) {
        prefs.edit().putInt(KEY_BACKDROP_BRIGHTNESS, clampPercent(percent)).apply();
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
