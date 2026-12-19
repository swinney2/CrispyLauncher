package com.crispy.launcher.media;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists per-game, per-slot artwork overrides and cached remote image dimensions.
 * Always writes asynchronously with apply() so TV UI threads never block.
 */
public final class ArtworkOverridesStore {

    private static final String PREFS_OVERRIDES = "crispy_art_overrides_v1";
    private static final String PREFS_DIMS = "crispy_art_dims_v1";
    private static final String PREFS_SGDB_MATCHES = "crispy_sgdb_matches_v1";
    private static final String SENTINEL_NONE = "__NONE__";
    private static final String SENTINEL_SKIP = "__SKIP__";
    private static final long DIMS_TTL_MS = 7L * 24L * 60L * 60L * 1000L;

    public static final class SteamGridDbMatch {
        public final boolean skipped;
        public final int id;
        public final String name;

        private SteamGridDbMatch(boolean skipped, int id, String name) {
            this.skipped = skipped;
            this.id = id;
            this.name = name == null ? "" : name;
        }

        public static SteamGridDbMatch skipped() {
            return new SteamGridDbMatch(true, 0, "");
        }

        public static SteamGridDbMatch matched(int id, String name) {
            return new SteamGridDbMatch(false, id, name);
        }
    }

    public static final class Choice {
        public enum Mode {
            AUTO,
            NONE,
            PINNED
        }

        public static final Choice AUTO = new Choice(Mode.AUTO, null);
        public static final Choice NONE = new Choice(Mode.NONE, null);

        public final Mode mode;
        public final String uri;

        private Choice(Mode mode, String uri) {
            this.mode = mode;
            this.uri = uri;
        }

        public static Choice pinned(String uri) {
            return new Choice(Mode.PINNED, uri);
        }
    }

    private ArtworkOverridesStore() {}

    private static String prefKey(String gameId, ArtworkSlot slot) {
        return slot.key + ":" + gameId;
    }

    public static Choice get(Context context, String gameId, ArtworkSlot slot) {
        if (context == null || gameId == null || gameId.isEmpty() || slot == null) {
            return Choice.AUTO;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_OVERRIDES, Context.MODE_PRIVATE);
        String raw = prefs.getString(prefKey(gameId, slot), null);
        if (raw == null || raw.isEmpty()) {
            return Choice.AUTO;
        }
        if (SENTINEL_NONE.equals(raw)) {
            return Choice.NONE;
        }
        return Choice.pinned(raw);
    }

    public static void setAuto(Context context, String gameId, ArtworkSlot slot) {
        if (context == null || gameId == null || gameId.isEmpty() || slot == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_OVERRIDES, Context.MODE_PRIVATE)
                .edit()
                .remove(prefKey(gameId, slot))
                .apply();
    }

    public static void setNone(Context context, String gameId, ArtworkSlot slot) {
        if (context == null || gameId == null || gameId.isEmpty() || slot == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_OVERRIDES, Context.MODE_PRIVATE)
                .edit()
                .putString(prefKey(gameId, slot), SENTINEL_NONE)
                .apply();
    }

    public static void setPinned(Context context, String gameId, ArtworkSlot slot, String uri) {
        if (context == null || gameId == null || gameId.isEmpty() || slot == null) return;
        if (uri == null || uri.isEmpty()) {
            setAuto(context, gameId, slot);
            return;
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS_OVERRIDES, Context.MODE_PRIVATE)
                .edit()
                .putString(prefKey(gameId, slot), uri)
                .apply();
    }

    /**
     * Returns cached {width, height} for a URI, {0, 0} for confirmed invalid/404,
     * or null if uncached or expired.
     */
    public static int[] getCachedDims(Context context, String uri) {
        if (context == null || uri == null || uri.isEmpty()) return null;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_DIMS, Context.MODE_PRIVATE);
        String raw = prefs.getString(uri, null);
        if (raw == null || raw.isEmpty()) return null;
        String[] parts = raw.split(",");
        if (parts.length != 3) {
            prefs.edit().remove(uri).apply();
            return null;
        }
        try {
            int w = Integer.parseInt(parts[0]);
            int h = Integer.parseInt(parts[1]);
            long ts = Long.parseLong(parts[2]);
            if (System.currentTimeMillis() - ts > DIMS_TTL_MS) {
                prefs.edit().remove(uri).apply();
                return null;
            }
            return new int[]{w, h};
        } catch (NumberFormatException e) {
            prefs.edit().remove(uri).apply();
            return null;
        }
    }

    public static void putCachedDims(Context context, String uri, int width, int height) {
        if (context == null || uri == null || uri.isEmpty()) return;
        int w = Math.max(0, width);
        int h = Math.max(0, height);
        context.getApplicationContext()
                .getSharedPreferences(PREFS_DIMS, Context.MODE_PRIVATE)
                .edit()
                .putString(uri, w + "," + h + "," + System.currentTimeMillis())
                .apply();
    }

    public static SteamGridDbMatch getSteamGridDbMatch(Context context, String gameId) {
        if (context == null || gameId == null || gameId.isEmpty()) return null;
        String raw = context.getApplicationContext()
                .getSharedPreferences(PREFS_SGDB_MATCHES, Context.MODE_PRIVATE)
                .getString(gameId, null);
        if (raw == null || raw.isEmpty()) return null;
        if (SENTINEL_SKIP.equals(raw)) return SteamGridDbMatch.skipped();
        int sep = raw.indexOf('|');
        if (sep <= 0) return null;
        try {
            int id = Integer.parseInt(raw.substring(0, sep));
            if (id <= 0) return null;
            return SteamGridDbMatch.matched(id, raw.substring(sep + 1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static void setSteamGridDbMatch(Context context, String gameId, int sgdbId, String name) {
        if (context == null || gameId == null || gameId.isEmpty() || sgdbId <= 0) return;
        String cleanName = name == null ? "" : name.replace('|', ' ').trim();
        context.getApplicationContext()
                .getSharedPreferences(PREFS_SGDB_MATCHES, Context.MODE_PRIVATE)
                .edit()
                .putString(gameId, sgdbId + "|" + cleanName)
                .apply();
    }

    public static void skipSteamGridDbMatch(Context context, String gameId) {
        if (context == null || gameId == null || gameId.isEmpty()) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_SGDB_MATCHES, Context.MODE_PRIVATE)
                .edit()
                .putString(gameId, SENTINEL_SKIP)
                .apply();
    }

    public static void clearSteamGridDbMatch(Context context, String gameId) {
        if (context == null || gameId == null || gameId.isEmpty()) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_SGDB_MATCHES, Context.MODE_PRIVATE)
                .edit()
                .remove(gameId)
                .apply();
    }
}
