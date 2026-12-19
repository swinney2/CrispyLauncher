package com.crispy.launcher.games;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/** Read the compact platform index off the UI thread and retain only installed matches. */
public final class LaunchBoxIndex {
    private static final String CDN = "https://images.launchbox-app.com/";
    private static final Map<String, LaunchBoxIndex> MATCHES = new ConcurrentHashMap<>();
    private static final Set<String> CHECKED = new HashSet<>(); // catalog worker only
    final GameMetadata metadata;
    /** Automatic candidate URLs (unchanged: first 4 backgrounds + 2 banners). */
    public final List<String> artUrls;
    /** Expanded picker-only URLs (up to 20 backgrounds + 10 banners). */
    public final List<String> pickerArtUrls;
    /** Automatic signature (unchanged: covers only columns 4 & 5). */
    public final String artSignature;

    private LaunchBoxIndex(String[] row) {
        metadata = new GameMetadata(row[1], row[2], row[3].isEmpty() ? "" : "Developed by " + row[3]);
        List<String> autoUrls = new ArrayList<>();
        appendUrls(autoUrls, row[4]);
        appendUrls(autoUrls, row[5]);
        artUrls = Collections.unmodifiableList(autoUrls);
        artSignature = row[4] + "|" + row[5];

        LinkedHashSet<String> picker = new LinkedHashSet<>();
        appendUrls(picker, row[4]);
        if (row.length > 6) appendUrls(picker, row[6]);
        appendUrls(picker, row[5]);
        if (row.length > 7) appendUrls(picker, row[7]);
        pickerArtUrls = Collections.unmodifiableList(new ArrayList<>(picker));
    }

    private static void appendUrls(Collection<String> out, String csv) {
        if (csv == null || csv.isEmpty()) return;
        for (String name : csv.split(",")) {
            if (!name.isEmpty()) out.add(CDN + name);
        }
    }

    /** Parse a 6-column or 8-column TSV row (exposed for JVM unit tests). */
    public static LaunchBoxIndex parseRow(String line) {
        if (line == null) return null;
        String[] row = line.split("\t", -1);
        if (row.length < 6) return null;
        return new LaunchBoxIndex(row);
    }

    public static LaunchBoxIndex find(GameEntry game) {
        return MATCHES.get(game.id);
    }

    static void putMatchForTest(String gameId, LaunchBoxIndex index) {
        if (index == null) MATCHES.remove(gameId);
        else MATCHES.put(gameId, index);
    }

    static void load(Context context, List<GameEntry> games) {
        Map<ConsolePlatform, Map<String, List<GameEntry>>> groups = new EnumMap<>(ConsolePlatform.class);
        for (GameEntry g : games) {
            if (g == null || g.fileName == null || CHECKED.contains(g.id) || SnesMetadata.isMarioWorldHack(g)) continue;
            String key = GameMetadata.titleKey(GameMetadata.stem(g.fileName));
            groups.computeIfAbsent(g.platform, p -> new HashMap<>())
                    .computeIfAbsent(key, k -> new ArrayList<>()).add(g);
        }
        for (ConsolePlatform platform : groups.keySet()) {
            Map<String, List<GameEntry>> wanted = groups.get(platform);
            Map<String, LaunchBoxIndex> found = new HashMap<>();
            String path = "launchbox/" + platform.id + ".tsv";
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    openAssetStream(context, path), StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null;) {
                    String[] row = line.split("\t", -1);
                    if (row.length < 6) continue;
                    String key = GameMetadata.titleKey(row[0]);
                    if (!wanted.containsKey(key)) continue;
                    // Avoid selecting arbitrarily between two unrelated same-name releases.
                    found.put(key, found.containsKey(key) ? null : new LaunchBoxIndex(row));
                }
                int count = 0;
                for (Map.Entry<String, List<GameEntry>> entry : wanted.entrySet()) {
                    LaunchBoxIndex item = found.get(entry.getKey());
                    for (GameEntry game : entry.getValue()) {
                        CHECKED.add(game.id);
                        if (item == null) continue;
                        MATCHES.put(game.id, item);
                        count++;
                    }
                }
                Log.i("Crispy.Catalog", platform.id + " LaunchBox matches " + count);
            } catch (IOException e) {
                Log.w("Crispy.Catalog", "Cannot read " + path, e);
            }
        }
    }

    private static InputStream openAssetStream(Context context, String tsvPath) throws IOException {
        try {
            return context.getAssets().open(tsvPath);
        } catch (IOException ignored) {
            return new GZIPInputStream(context.getAssets().open(tsvPath + ".gz"));
        }
    }
}
