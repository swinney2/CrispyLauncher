package com.crispy.launcher.games;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Persistent storage for scanned ROM libraries and configured ROM folders.
 * Uses Android's built-in org.json inside SharedPreferences (zero extra dependencies).
 */
public final class GameLibraryStore {

    private static final String PREFS_NAME = "crispy_games_prefs";
    private static final String KEY_GAMES_JSON = "games_json";
    private static final String KEY_FOLDERS_JSON = "rom_folders_json";

    private final SharedPreferences prefs;

    public GameLibraryStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<String> getConfiguredFolders() {
        String raw = prefs.getString(KEY_FOLDERS_JSON, "[]");
        List<String> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String path = arr.optString(i, "");
                if (!path.isEmpty() && !out.contains(path)) out.add(path);
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    public void addConfiguredFolder(String folderPathOrUri) {
        if (folderPathOrUri == null || folderPathOrUri.isEmpty()) return;
        List<String> folders = getConfiguredFolders();
        if (!folders.contains(folderPathOrUri)) {
            folders.add(folderPathOrUri);
            JSONArray arr = new JSONArray();
            for (String f : folders) arr.put(f);
            prefs.edit().putString(KEY_FOLDERS_JSON, arr.toString()).apply();
        }
    }

    public List<GameEntry> getAllGames() {
        String raw = prefs.getString(KEY_GAMES_JSON, "[]");
        Map<String, GameEntry> deduped = new LinkedHashMap<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                ConsolePlatform p = ConsolePlatform.fromId(obj.optString("platform"));
                if (p == null) continue;
                String romPath = obj.optString("romPath");
                if (romPath.startsWith("/sdcard/")) {
                    romPath = "/storage/emulated/0/" + romPath.substring("/sdcard/".length());
                }
                String title = obj.optString("title");
                String fileName = obj.optString("fileName");
                ConsolePlatform detected = ConsolePlatform.detectByExtension(
                        !fileName.isEmpty() ? fileName : romPath);
                if (detected != null && detected != p) {
                    p = detected;
                }
                String id = GameEntry.stableId(p, romPath);
                long lastPlayed = obj.optLong("lastPlayedMs", 0L);
                if (!romPath.isEmpty() && !title.isEmpty()) {
                    String dedupeKey = p.id + ":" + (!fileName.isEmpty() ? fileName.toLowerCase(Locale.ROOT) : romPath.toLowerCase(Locale.ROOT));
                    GameEntry prev = deduped.get(dedupeKey);
                    if (prev == null) {
                        deduped.put(dedupeKey, new GameEntry(id, p, title, fileName, romPath, lastPlayed));
                    } else if (lastPlayed > prev.lastPlayedMs) {
                        deduped.put(dedupeKey, prev.withLastPlayed(lastPlayed));
                    }
                }
            }
        } catch (JSONException ignored) {
        }
        return new ArrayList<>(deduped.values());
    }

    public List<GameEntry> getGamesForPlatform(ConsolePlatform platform) {
        List<GameEntry> filtered = new ArrayList<>();
        for (GameEntry g : getAllGames()) {
            if (g.platform == platform) filtered.add(g);
        }
        filtered.sort((a, b) -> a.title.toLowerCase(Locale.ROOT).compareTo(b.title.toLowerCase(Locale.ROOT)));
        return filtered;
    }

    /** Merge newly scanned games while preserving existing lastPlayedMs timestamps. */
    public void mergeScannedGames(List<GameEntry> scanned) {
        Map<String, GameEntry> byId = new LinkedHashMap<>();
        for (GameEntry existing : getAllGames()) {
            byId.put(existing.id, existing);
        }
        for (GameEntry g : scanned) {
            GameEntry prev = byId.get(g.id);
            long lastPlayed = prev != null ? prev.lastPlayedMs : g.lastPlayedMs;
            byId.put(g.id, g.withLastPlayed(lastPlayed));
        }
        saveGames(new ArrayList<>(byId.values()));
    }

    public void recordGameLaunched(String gameId, long timestampMs) {
        if (gameId == null) return;
        List<GameEntry> all = getAllGames();
        boolean changed = false;
        for (int i = 0; i < all.size(); i++) {
            if (gameId.equals(all.get(i).id)) {
                all.set(i, all.get(i).withLastPlayed(timestampMs));
                changed = true;
                break;
            }
        }
        if (changed) saveGames(all);
    }

    public List<GameEntry> getRecentlyPlayedGames() {
        List<GameEntry> recent = new ArrayList<>();
        for (GameEntry g : getAllGames()) {
            if (g.lastPlayedMs > 0L) recent.add(g);
        }
        recent.sort((a, b) -> Long.compare(b.lastPlayedMs, a.lastPlayedMs));
        return recent;
    }

    public GameEntry getLastPlayedForPlatform(ConsolePlatform platform) {
        GameEntry best = null;
        for (GameEntry g : getAllGames()) {
            if (g.platform == platform && g.lastPlayedMs > 0L) {
                if (best == null || g.lastPlayedMs > best.lastPlayedMs) best = g;
            }
        }
        return best;
    }

    private void saveGames(List<GameEntry> games) {
        JSONArray arr = new JSONArray();
        for (GameEntry g : games) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", g.id);
                obj.put("platform", g.platform.id);
                obj.put("title", g.title);
                obj.put("fileName", g.fileName);
                obj.put("romPath", g.romPath);
                obj.put("lastPlayedMs", g.lastPlayedMs);
                arr.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_GAMES_JSON, arr.toString()).apply();
    }

    /** Pure alphabetical jump-index helper: returns sorted unique index letters (e.g. "#", "A".."Z"). */
    public static List<String> availableIndexLetters(List<GameEntry> games) {
        if (games == null || games.isEmpty()) return Collections.emptyList();
        List<String> letters = new ArrayList<>();
        for (GameEntry g : games) {
            String key = indexLetterFor(g.title);
            if (!letters.contains(key)) letters.add(key);
        }
        letters.sort((a, b) -> {
            if ("#".equals(a)) return -1;
            if ("#".equals(b)) return 1;
            return a.compareTo(b);
        });
        return letters;
    }

    public static String indexLetterFor(String title) {
        if (title == null || title.isEmpty()) return "#";
        char c = Character.toUpperCase(title.charAt(0));
        return (c >= 'A' && c <= 'Z') ? String.valueOf(c) : "#";
    }

    /**
     * Niagara-style Down jump: returns the index of the first game starting with the next
     * available letter after the game at currentIndex, or -1 if already on the last letter.
     */
    public static int findNextLetterIndex(List<GameEntry> sortedGames, int currentIndex) {
        if (sortedGames == null || sortedGames.isEmpty()
                || currentIndex < 0 || currentIndex >= sortedGames.size()) {
            return -1;
        }
        String currentLetter = indexLetterFor(sortedGames.get(currentIndex).title);
        for (int i = currentIndex + 1; i < sortedGames.size(); i++) {
            String letter = indexLetterFor(sortedGames.get(i).title);
            if (!letter.equals(currentLetter)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Niagara-style Up jump: returns the index of the first game starting with the previous
     * available letter before the game at currentIndex, or -1 if already on the first letter.
     */
    public static int findPreviousLetterIndex(List<GameEntry> sortedGames, int currentIndex) {
        if (sortedGames == null || sortedGames.isEmpty()
                || currentIndex < 0 || currentIndex >= sortedGames.size()) {
            return -1;
        }
        String currentLetter = indexLetterFor(sortedGames.get(currentIndex).title);
        String prevLetter = null;
        for (int i = currentIndex - 1; i >= 0; i--) {
            String letter = indexLetterFor(sortedGames.get(i).title);
            if (!letter.equals(currentLetter)) {
                prevLetter = letter;
                break;
            }
        }
        if (prevLetter == null) return -1;
        for (int i = 0; i < sortedGames.size(); i++) {
            if (prevLetter.equals(indexLetterFor(sortedGames.get(i).title))) {
                return i;
            }
        }
        return -1;
    }
}
