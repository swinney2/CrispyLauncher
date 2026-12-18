package com.crispy.launcher.apps;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import com.crispy.launcher.home.HomeItem;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Discovers installed launchable apps on the TV, orders core apps first
 * (Nuvio, YouTube, Spotify, Audible, RetroArch), applies saved custom order and hidden filters,
 * and builds uniform dark monochrome HomeItems (never official TV banners).
 */
public final class AppCatalog {

    /** Canonical core-app priority order from docs/crispy/CrispyLauncher master plan.md. */
    public static final List<String> CORE_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.nuvio.tv",
            "com.google.android.youtube.tv",
            "com.spotify.tv.android",
            "com.audible.application",
            "com.retroarch.aarch64",
            "com.retroarch"
    ));

    private static final Map<String, Integer> CORE_BRAND_DRAWABLES = new HashMap<>();
    private static final Map<String, Integer> CORE_BACKDROP_TINTS = new HashMap<>();

    static {
        CORE_BRAND_DRAWABLES.put("com.nuvio.tv", R.drawable.ic_brand_nuvio);
        CORE_BRAND_DRAWABLES.put("com.google.android.youtube.tv", R.drawable.ic_brand_youtube);
        CORE_BRAND_DRAWABLES.put("com.spotify.tv.android", R.drawable.ic_brand_spotify);
        CORE_BRAND_DRAWABLES.put("com.audible.application", R.drawable.ic_brand_audible);
        CORE_BRAND_DRAWABLES.put("com.retroarch.aarch64", R.drawable.ic_brand_retroarch);
        CORE_BRAND_DRAWABLES.put("com.retroarch", R.drawable.ic_brand_retroarch);

        CORE_BACKDROP_TINTS.put("com.nuvio.tv", 0xFF101C22);
        CORE_BACKDROP_TINTS.put("com.google.android.youtube.tv", 0xFF1E1214);
        CORE_BACKDROP_TINTS.put("com.spotify.tv.android", 0xFF101D16);
        CORE_BACKDROP_TINTS.put("com.audible.application", 0xFF1F1710);
        CORE_BACKDROP_TINTS.put("com.retroarch.aarch64", 0xFF171622);
        CORE_BACKDROP_TINTS.put("com.retroarch", 0xFF171622);
    }

    private static final int DEFAULT_BACKDROP_TINT = 0xFF121418;

    private AppCatalog() {}

    public static final class AppEntry {
        public final String packageName;
        public final String label;

        public AppEntry(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    /**
     * Pure sorting/filtering logic, unit-tested on the JVM:
     * - Drops hidden packages
     * - Applies saved custom order first (for still-installed packages)
     * - Places remaining core apps next in CORE_PACKAGES order
     * - Places all other apps alphabetically by label (case-insensitive)
     */
    public static List<AppEntry> sortAndFilter(
            List<AppEntry> installed,
            List<String> savedOrder,
            Set<String> hiddenPackages
    ) {
        Map<String, AppEntry> byPkg = new LinkedHashMap<>();
        for (AppEntry entry : installed) {
            if (hiddenPackages != null && hiddenPackages.contains(entry.packageName)) continue;
            if (!byPkg.containsKey(entry.packageName)) {
                byPkg.put(entry.packageName, entry);
            }
        }

        List<AppEntry> ordered = new ArrayList<>(byPkg.size());
        if (savedOrder != null) {
            for (String pkg : savedOrder) {
                AppEntry e = byPkg.remove(pkg);
                if (e != null) ordered.add(e);
            }
        }
        for (String corePkg : CORE_PACKAGES) {
            AppEntry e = byPkg.remove(corePkg);
            if (e != null) ordered.add(e);
        }

        List<AppEntry> rest = new ArrayList<>(byPkg.values());
        rest.sort((a, b) -> a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT)));
        ordered.addAll(rest);
        return ordered;
    }

    public static List<HomeItem> loadVisibleApps(Context context, AppPrefsStore prefs) {
        PackageManager pm = context.getPackageManager();
        String selfPkg = context.getPackageName();

        Map<String, AppEntry> discovered = new LinkedHashMap<>();
        queryByCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, discovered);
        queryByCategory(pm, Intent.CATEGORY_LAUNCHER, selfPkg, discovered);

        List<AppEntry> sorted = sortAndFilter(
                new ArrayList<>(discovered.values()),
                prefs.getAppOrder(),
                prefs.getHiddenApps()
        );

        List<HomeItem> items = new ArrayList<>(sorted.size());
        for (AppEntry entry : sorted) {
            boolean fav = prefs.isAppFavourite(entry.packageName);
            String subtitle = fav ? "Favorite \u00B7 Press OK to open" : "Hold OK for options";
            Drawable icon = loadUniformIcon(context, pm, entry.packageName);
            Integer tintObj = CORE_BACKDROP_TINTS.get(entry.packageName);
            int tint = tintObj != null ? tintObj : DEFAULT_BACKDROP_TINT;
            items.add(new HomeItem(
                    AppPrefsStore.appFavouriteId(entry.packageName),
                    HomeItem.Kind.APP,
                    entry.label,
                    subtitle,
                    entry.packageName,
                    icon,
                    tint
            ));
        }
        return items;
    }

    /**
     * Returns favorited apps in the order they were pinned, ready for the Favorites row.
     */
    public static List<HomeItem> loadFavoriteApps(Context context, AppPrefsStore prefs) {
        List<String> favIds = prefs.getFavourites();
        if (favIds.isEmpty()) return new ArrayList<>();

        PackageManager pm = context.getPackageManager();
        String selfPkg = context.getPackageName();
        Map<String, AppEntry> discovered = new LinkedHashMap<>();
        queryByCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, discovered);
        queryByCategory(pm, Intent.CATEGORY_LAUNCHER, selfPkg, discovered);

        List<HomeItem> items = new ArrayList<>();
        for (String id : favIds) {
            if (id == null || !id.startsWith("app:")) continue;
            String pkg = id.substring(4);
            AppEntry entry = discovered.get(pkg);
            if (entry == null) continue;
            Drawable icon = loadUniformIcon(context, pm, entry.packageName);
            Integer tintObj = CORE_BACKDROP_TINTS.get(entry.packageName);
            int tint = tintObj != null ? tintObj : DEFAULT_BACKDROP_TINT;
            items.add(new HomeItem(
                    id,
                    HomeItem.Kind.APP,
                    entry.label,
                    "Favorite \u00B7 Press OK to open",
                    entry.packageName,
                    icon,
                    tint
            ));
        }
        return items;
    }

    private static void queryByCategory(
            PackageManager pm,
            String category,
            String selfPkg,
            Map<String, AppEntry> out
    ) {
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> resolved = pm.queryIntentActivities(query, 0);
        if (resolved == null) return;
        for (ResolveInfo info : resolved) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg == null || pkg.equals(selfPkg) || out.containsKey(pkg)) continue;
            CharSequence rawLabel = info.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            if (label.isEmpty()) label = pkg;
            out.put(pkg, new AppEntry(pkg, label));
        }
    }

    private static Drawable loadUniformIcon(Context context, PackageManager pm, String pkg) {
        Integer brandRes = CORE_BRAND_DRAWABLES.get(pkg);
        if (brandRes != null) {
            return context.getDrawable(brandRes);
        }
        try {
            ApplicationInfo appInfo = pm.getApplicationInfo(pkg, 0);
            // Explicitly load the app icon, NEVER its official colored TV banner.
            Drawable raw = appInfo.loadIcon(pm);
            return MonochromeIconRenderer.renderWhiteMark(context, pkg, raw);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }
}
