package com.crispy.launcher.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Private storage for the user's SteamGridDB API key.
 * Imports an optional adb-pushed handoff file from external app files on launch,
 * copies it into MODE_PRIVATE storage, and immediately deletes the handoff file.
 * Never logs the key or any substring of it.
 */
public final class SteamGridDbKeyStore {

    private static final String TAG = "Crispy.SGDB";
    private static final String PREFS_NAME = "crispy_sgdb_secret";
    private static final String KEY_API_KEY = "api_key";
    private static final String HANDOFF_FILE = "steamgriddb.key";

    private SteamGridDbKeyStore() {}

    /** Pure helper: returns empty string when unset, bullets + last 4 characters when set. */
    public static String maskKey(String key) {
        if (key == null) return "";
        String trimmed = key.trim();
        if (trimmed.isEmpty()) return "";
        if (trimmed.length() <= 4) return "\u2022\u2022\u2022\u2022";
        return "\u2022\u2022\u2022\u2022" + trimmed.substring(trimmed.length() - 4);
    }

    public static void importPendingKeyIfPresent(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        File extDir;
        try {
            extDir = appCtx.getExternalFilesDir(null);
        } catch (Exception e) {
            return;
        }
        if (extDir == null) return;
        File handoff = new File(extDir, HANDOFF_FILE);
        if (!handoff.isFile()) return;
        String value = null;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(handoff), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
                if (sb.length() > 512) break;
            }
            value = sb.toString().trim();
        } catch (Exception e) {
            Log.w(TAG, "Failed reading pending key handoff file");
        } finally {
            if (!handoff.delete()) {
                Log.w(TAG, "Failed deleting pending key handoff file");
            }
        }
        if (value != null && !value.isEmpty() && value.length() <= 256) {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_API_KEY, value)
                    .commit();
            Log.i(TAG, "Imported SteamGridDB API key");
        }
    }

    public static boolean hasKey(Context context) {
        String key = getKey(context);
        return key != null && !key.isEmpty();
    }

    public static String getKey(Context context) {
        if (context == null) return "";
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_API_KEY, "");
        return raw == null ? "" : raw.trim();
    }

    public static String maskedKey(Context context) {
        return maskKey(getKey(context));
    }

    public static void setKey(Context context, String key) {
        if (context == null) return;
        String cleaned = key == null ? "" : key.trim();
        if (cleaned.isEmpty()) {
            clearKey(context);
            return;
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_API_KEY, cleaned)
                .apply();
    }

    public static void clearKey(Context context) {
        if (context == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_API_KEY)
                .apply();
    }
}
