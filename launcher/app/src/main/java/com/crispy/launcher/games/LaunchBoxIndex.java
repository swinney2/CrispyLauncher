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
    public final List<String> artUrls;
    public final String artSignature;

    private LaunchBoxIndex(String[] row) {
        metadata = new GameMetadata(row[1], row[2], row[3].isEmpty() ? "" : "Developed by " + row[3]);
        List<String> urls = new ArrayList<>();
        appendUrls(urls, row[4]);
        appendUrls(urls, row[5]);
        artUrls = Collections.unmodifiableList(urls);
        artSignature = row[4] + "|" + row[5];
    }

    private static void appendUrls(List<String> out, String csv) {
        if (csv == null || csv.isEmpty()) return;
        for (String name : csv.split(",")) {
            if (!name.isEmpty()) out.add(CDN + name);
        }
    }

    public static LaunchBoxIndex find(GameEntry game) {
        return MATCHES.get(game.id);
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
                    if (row.length != 6) continue;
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
