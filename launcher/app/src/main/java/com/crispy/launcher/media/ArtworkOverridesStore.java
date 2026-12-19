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
    private static final String SENTINEL_NONE = "__NONE__";
    private static final long DIMS_TTL_MS = 7L * 24L * 60L * 60L * 1000L;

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
}
