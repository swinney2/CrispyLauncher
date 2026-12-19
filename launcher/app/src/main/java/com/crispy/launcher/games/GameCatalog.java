package com.crispy.launcher.games;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Download shared catalogs once, then match only the scanned library on a background worker. */
public final class GameCatalog {
    private static final String TAG = "Crispy.Catalog";
    private static final String ZIP = "https://github.com/OpenVGDB/OpenVGDB/releases/download/v29.0/openvgdb.zip";
    private static final String DIGEST = "2441ff51ce4b8d942d342c057eaccc83bd3f4eba3118bc73bbc2ae269cb0f329";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final Map<String, GameMetadata> RESULTS = new ConcurrentHashMap<>();
    private static final Set<String> CHECKED = new HashSet<>(); // worker only
    private static final Set<Runnable> LISTENERS = new HashSet<>(); // main thread only
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private GameCatalog() {}

    public static void observe(Runnable listener) { LISTENERS.add(listener); }
    public static void remove(Runnable listener) { LISTENERS.remove(listener); }

    public static GameMetadata find(GameEntry game) {
        SnesMetadata curated = SnesMetadata.find(game);
        if (curated != null) return new GameMetadata(String.valueOf(curated.year), curated.genre, curated.synopsis);
        GameMetadata result = RESULTS.get(game.id);
        LaunchBoxIndex index = LaunchBoxIndex.find(game);
        return result != null || index == null ? result : index.metadata;
    }

    public static void warm(Context context, List<GameEntry> games, Runnable startArtwork) {
        Context app = context.getApplicationContext();
        List<GameEntry> snapshot = new ArrayList<>(games);
        WORKER.execute(() -> {
            LaunchBoxIndex.load(app, snapshot);
            startArtwork.run();
            Map<ConsolePlatform, List<GameEntry>> groups = new EnumMap<>(ConsolePlatform.class);
            for (GameEntry g : snapshot) {
                if (g == null || g.fileName == null || CHECKED.contains(g.id)
                        || SnesMetadata.find(g) != null || SnesMetadata.isMarioWorldHack(g)) continue;
                groups.computeIfAbsent(g.platform, p -> new ArrayList<>()).add(g);
            }
            if (groups.isEmpty()) return;
            File dir = app.getNoBackupFilesDir();
            List<GameEntry> dc = groups.remove(ConsolePlatform.DREAMCAST);
            if (dc != null) for (GameEntry g : dc) CHECKED.add(g.id);
            notifyViews();
            if (!groups.isEmpty()) {
                try {
                    File file = database(dir);
                    try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                            SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
                        for (List<GameEntry> batch : groups.values()) match(db, batch);
                    }
                } catch (Exception e) {
                    Log.w(TAG, "Metadata unavailable. Will retry on next scan or launch", e);
                }
            }
            notifyViews();
        });
    }

    private static void notifyViews() {
        MAIN.post(() -> {
            for (Runnable listener : new ArrayList<>(LISTENERS)) listener.run();
        });
    }

    private static void publish(GameEntry game, GameMetadata info) {
        if (info != null && (!info.summary().isEmpty() || !info.synopsis.isEmpty())) RESULTS.put(game.id, info);
        CHECKED.add(game.id);
    }

    private static void match(SQLiteDatabase db, List<GameEntry> games) {
        String system = GameMetadata.system(games.get(0).platform);
        Map<String, List<GameEntry>> wanted = new HashMap<>();
        for (GameEntry g : games) {
            String key = GameMetadata.titleKey(GameMetadata.stem(g.fileName));
            wanted.computeIfAbsent(key, k -> new ArrayList<>()).add(g);
        }
        Map<String, Integer> best = new HashMap<>();
        Map<String, GameMetadata> matches = new HashMap<>();
        String sql = "SELECT r.romExtensionlessFileName, a.releaseDate, a.releaseGenre, "
                + "a.releaseDescription FROM ROMs r JOIN RELEASES a ON r.romID=a.romID "
                + "JOIN SYSTEMS s ON s.systemID=r.systemID WHERE s.systemShortName=?";
        try (Cursor c = db.rawQuery(sql, new String[]{system})) {
            while (c.moveToNext()) {
                String stem = c.getString(0);
                if (stem == null) continue;
                List<GameEntry> targets = wanted.get(GameMetadata.titleKey(stem));
                if (targets == null) continue;
                for (GameEntry game : targets) {
                    int score = GameMetadata.score(GameMetadata.stem(game.fileName), stem);
                    if (score == 0) continue;
                    GameMetadata info = new GameMetadata(c.getString(1), c.getString(2), c.getString(3));
                    if (info.summary().isEmpty() && info.synopsis.isEmpty()) continue;
                    if (!info.synopsis.isEmpty()) score++;
                    if (score <= best.getOrDefault(game.id, 0)) continue;
                    best.put(game.id, score);
                    matches.put(game.id, info);
                }
            }
        }
        for (GameEntry g : games) publish(g, matches.get(g.id));
        Log.i(TAG, system + " matched " + matches.size() + "/" + games.size());
    }

    private static File database(File dir) throws Exception {
        File db = new File(dir, "openvgdb-v29.sqlite");
        if (db.isFile() && db.length() == 42288128L) return db;
        File zip = new File(dir, "openvgdb.zip.part");
        File temp = new File(dir, "openvgdb.sqlite.part");
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            download(ZIP, zip, 12 * 1024 * 1024, hash);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (!DIGEST.equals(hex.toString())) throw new IOException("Unexpected catalog version");
            try (ZipInputStream in = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
                ZipEntry entry = in.getNextEntry();
                if (entry == null || !"openvgdb.sqlite".equals(entry.getName())) throw new IOException("Missing catalog");
                copy(in, temp, 42288128, null);
            }
            if (temp.length() != 42288128L) throw new IOException("Incomplete catalog");
            Files.move(temp.toPath(), db.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return db;
        } finally {
            zip.delete();
            temp.delete();
        }
    }

    static void download(String address, File file, int limit, MessageDigest hash) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(25000);
        conn.setRequestProperty("User-Agent", "CrispyLauncher/3");
        try {
            if (conn.getResponseCode() != 200) throw new IOException("Catalog HTTP " + conn.getResponseCode());
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                copy(in, file, limit, hash);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static void copy(InputStream in, File file, int limit, MessageDigest hash) throws IOException {
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
            byte[] buf = new byte[32768];
            for (int n; (n = in.read(buf)) != -1;) {
                limit -= n;
                if (limit < 0) throw new IOException("Catalog exceeds size limit");
                if (hash != null) hash.update(buf, 0, n);
                out.write(buf, 0, n);
            }
        }
    }
}
