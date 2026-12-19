package com.crispy.launcher.games;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Truthful background ROM scanner supporting both standard filesystem directories
 * (e.g. /storage/emulated/0/ROMs) and Android SAF tree URIs.
 * Reports exact scanned / total / matched / review / skipped counts and supports safe cancellation.
 */
public final class RomScanner {

    public static final class Progress {
        public final int scannedFiles;
        public final int totalFiles;
        public final int matchedCount;
        public final int reviewCount;
        public final int skippedCount;
        public final String currentFile;

        public Progress(int scannedFiles, int totalFiles, int matchedCount, int reviewCount, int skippedCount, String currentFile) {
            this.scannedFiles = scannedFiles;
            this.totalFiles = totalFiles;
            this.matchedCount = matchedCount;
            this.reviewCount = reviewCount;
            this.skippedCount = skippedCount;
            this.currentFile = currentFile;
        }
    }

    public interface Listener {
        void onProgress(Progress progress);
        void onFinished(Progress finalProgress, List<GameEntry> matchedGames, boolean cancelled);
    }

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public void cancel() {
        cancelled.set(true);
    }

    public void scanFolder(Context context, File rootDir, GameLibraryStore store, Listener listener) {
        List<File> single = new ArrayList<>(1);
        if (rootDir != null) single.add(rootDir);
        scanFolders(context, single, store, listener);
    }

    public void scanFolders(Context context, List<File> rootDirs, GameLibraryStore store, Listener listener) {
        new Thread(() -> {
            List<File> files = new ArrayList<>();
            if (rootDirs != null) {
                for (File rootDir : rootDirs) {
                    collectFiles(rootDir, files);
                }
            }
            int total = files.size();
            int scanned = 0;
            int matched = 0;
            int review = 0;
            int skipped = 0;
            List<GameEntry> matchedList = new ArrayList<>();

            for (File f : files) {
                if (cancelled.get()) break;
                scanned++;
                String name = f.getName();
                ConsolePlatform platform = ConsolePlatform.detectByExtension(name);
                if (platform != null) {
                    matched++;
                    String path = f.getAbsolutePath();
                    String title = ConsolePlatform.cleanGameTitle(name);
                    matchedList.add(new GameEntry(
                            GameEntry.stableId(platform, path),
                            platform,
                            title,
                            name,
                            path,
                            0L
                    ));
                } else if (ConsolePlatform.isAmbiguousArchive(name)) {
                    review++;
                } else {
                    skipped++;
                }

                Progress p = new Progress(scanned, total, matched, review, skipped, name);
                if (listener != null) {
                    mainHandler.post(() -> listener.onProgress(p));
                }
            }

            // Safely commit whatever matched work was completed (even if cancelled mid-scan).
            if (!matchedList.isEmpty()) {
                store.mergeScannedGames(matchedList);
            }
            if (rootDirs != null) {
                for (File rootDir : rootDirs) {
                    if (rootDir != null) store.addConfiguredFolder(rootDir.getAbsolutePath());
                }
            }

            Progress finalProgress = new Progress(scanned, total, matched, review, skipped, "");
            boolean wasCancelled = cancelled.get();
            if (listener != null) {
                mainHandler.post(() -> listener.onFinished(finalProgress, matchedList, wasCancelled));
            }
        }, "CrispyRomScanner").start();
    }

    public void scanSafTree(Context context, Uri treeUri, GameLibraryStore store, Listener listener) {
        new Thread(() -> {
            List<SafDoc> docs = new ArrayList<>();
            String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
            collectSafDocs(context, treeUri, rootDocId, docs);
            int total = docs.size();
            int scanned = 0;
            int matched = 0;
            int review = 0;
            int skipped = 0;
            List<GameEntry> matchedList = new ArrayList<>();

            for (SafDoc doc : docs) {
                if (cancelled.get()) break;
                scanned++;
                ConsolePlatform platform = ConsolePlatform.detectByExtension(doc.displayName);
                if (platform != null) {
                    matched++;
                    String title = ConsolePlatform.cleanGameTitle(doc.displayName);
                    matchedList.add(new GameEntry(
                            GameEntry.stableId(platform, doc.resolvedPathOrUri),
                            platform,
                            title,
                            doc.displayName,
                            doc.resolvedPathOrUri,
                            0L
                    ));
                } else if (ConsolePlatform.isAmbiguousArchive(doc.displayName)) {
                    review++;
                } else {
                    skipped++;
                }

                Progress p = new Progress(scanned, total, matched, review, skipped, doc.displayName);
                if (listener != null) {
                    mainHandler.post(() -> listener.onProgress(p));
                }
            }

            if (!matchedList.isEmpty()) {
                store.mergeScannedGames(matchedList);
            }
            store.addConfiguredFolder(treeUri.toString());

            Progress finalProgress = new Progress(scanned, total, matched, review, skipped, "");
            boolean wasCancelled = cancelled.get();
            if (listener != null) {
                mainHandler.post(() -> listener.onFinished(finalProgress, matchedList, wasCancelled));
            }
        }, "CrispySafScanner").start();
    }

    private void collectFiles(File dir, List<File> out) {
        if (dir == null || !dir.exists() || !dir.isDirectory() || cancelled.get()) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (cancelled.get()) return;
            if (child.getName().startsWith(".")) continue;
            if (child.isDirectory()) {
                if (!RomStorageDiscovery.isSkippedSystemDir(child.getName())) {
                    collectFiles(child, out);
                }
            } else if (child.isFile()) {
                out.add(child);
            }
        }
    }

    private static final class SafDoc {
        final String displayName;
        final String resolvedPathOrUri;

        SafDoc(String displayName, String resolvedPathOrUri) {
            this.displayName = displayName;
            this.resolvedPathOrUri = resolvedPathOrUri;
        }
    }

    private void collectSafDocs(Context context, Uri treeUri, String parentDocId, List<SafDoc> out) {
        if (cancelled.get()) return;
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = context.getContentResolver().query(childrenUri, projection, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext() && !cancelled.get()) {
                String docId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    collectSafDocs(context, treeUri, docId, out);
                } else {
                    String resolved = resolvePrimaryStoragePath(docId);
                    if (resolved == null) {
                        resolved = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString();
                    }
                    out.add(new SafDoc(name, resolved));
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** Convert primary:ROMs/file.sfc -> /storage/emulated/0/ROMs/file.sfc so RetroArch can load it directly. */
    static String resolvePrimaryStoragePath(String docId) {
        if (docId == null) return null;
        if (docId.startsWith("primary:")) {
            return "/storage/emulated/0/" + docId.substring("primary:".length());
        }
        return null;
    }
}
