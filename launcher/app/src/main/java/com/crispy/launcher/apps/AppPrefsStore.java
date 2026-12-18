package com.crispy.launcher.apps;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent launcher preferences for Apps ordering, hidden apps (launcher-only, never uninstalls),
 * and typed favourites (e.g. "app:com.nuvio.tv") shared with Phase 5's Favourites row.
 */
public final class AppPrefsStore {

    private static final String PREFS_NAME = "crispy_launcher_prefs";
    private static final String KEY_APP_ORDER = "apps_order";
    private static final String KEY_HIDDEN_APPS = "apps_hidden";
    private static final String KEY_FAVOURITES = "typed_favourites";
    private static final String SEP = "\n";

    private final SharedPreferences prefs;

    public AppPrefsStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String appFavouriteId(String packageName) {
        return "app:" + packageName;
    }

    public List<String> getAppOrder() {
        return decodeList(prefs.getString(KEY_APP_ORDER, ""));
    }

    public void saveAppOrder(List<String> packageNames) {
        prefs.edit().putString(KEY_APP_ORDER, encodeList(packageNames)).apply();
    }

    public Set<String> getHiddenApps() {
        return new HashSet<>(decodeList(prefs.getString(KEY_HIDDEN_APPS, "")));
    }

    public void hideApp(String packageName) {
        if (packageName == null || packageName.isEmpty()) return;
        LinkedHashSet<String> hidden = new LinkedHashSet<>(decodeList(prefs.getString(KEY_HIDDEN_APPS, "")));
        hidden.add(packageName);
        prefs.edit().putString(KEY_HIDDEN_APPS, encodeList(new ArrayList<>(hidden))).apply();
    }

    public void unhideApp(String packageName) {
        if (packageName == null || packageName.isEmpty()) return;
        LinkedHashSet<String> hidden = new LinkedHashSet<>(decodeList(prefs.getString(KEY_HIDDEN_APPS, "")));
        hidden.remove(packageName);
        prefs.edit().putString(KEY_HIDDEN_APPS, encodeList(new ArrayList<>(hidden))).apply();
    }

    public List<String> getFavourites() {
        return decodeList(prefs.getString(KEY_FAVOURITES, ""));
    }

    public boolean isAppFavourite(String packageName) {
        if (packageName == null) return false;
        return isFavoriteId(appFavouriteId(packageName));
    }

    public boolean isFavoriteId(String typedId) {
        if (typedId == null || typedId.isEmpty()) return false;
        return getFavourites().contains(typedId);
    }

    /** Toggles favorite state for an app and returns the new state (true = now favorited). */
    public boolean toggleAppFavourite(String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        return toggleFavoriteId(appFavouriteId(packageName));
    }

    /** Toggles favorite state for any typed ID (e.g. "app:..." or "game:..."). */
    public boolean toggleFavoriteId(String typedId) {
        if (typedId == null || typedId.isEmpty()) return false;
        List<String> favs = new ArrayList<>(getFavourites());
        boolean nowFav;
        if (favs.contains(typedId)) {
            favs.remove(typedId);
            nowFav = false;
        } else {
            favs.add(typedId);
            nowFav = true;
        }
        prefs.edit().putString(KEY_FAVOURITES, encodeList(favs)).apply();
        return nowFav;
    }

    static String encodeList(List<String> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String item : items) {
            if (item == null || item.isEmpty()) continue;
            if (sb.length() > 0) sb.append(SEP);
            sb.append(item);
        }
        return sb.toString();
    }

    static List<String> decodeList(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        String[] parts = raw.split(SEP);
        List<String> out = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isEmpty() && !out.contains(p)) {
                out.add(p);
            }
        }
        return out;
    }
}
