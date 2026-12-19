package com.crispy.launcher.games;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Discovers readable ROM directories across internal storage AND mounted removable USB drives.
 */
public final class RomStorageDiscovery {

    private RomStorageDiscovery() {}

    public static List<File> discoverScanRoots(Context context) {
        Set<String> seenPaths = new LinkedHashSet<>();
        List<File> roots = new ArrayList<>();

        // 1. Internal storage ROMs folders
        File internal = Environment.getExternalStorageDirectory();
        if (internal != null && internal.exists() && internal.isDirectory()) {
            addIfDir(new File(internal, "ROMs"), roots, seenPaths);
            addIfDir(new File(internal, "Roms"), roots, seenPaths);
            addIfDir(new File(internal, "Games"), roots, seenPaths);
        }

        // 2. Removable USB / SD volumes via StorageManager (API 30+)
        if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            StorageManager sm = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
            if (sm != null) {
                for (StorageVolume vol : sm.getStorageVolumes()) {
                    if (vol == null || vol.isPrimary()) continue;
                    if (!Environment.MEDIA_MOUNTED.equals(vol.getState())) continue;
                    File dir = vol.getDirectory();
                    addExternalVolume(dir, roots, seenPaths);
                }
            }
        }

        // 3. Fallback scan of /storage/ for USB mounts (e.g. /storage/ABCD-1234)
        File storageRoot = new File("/storage");
        File[] storageChildren = storageRoot.listFiles();
        if (storageChildren != null) {
            for (File child : storageChildren) {
                if (child == null || !child.isDirectory()) continue;
                String name = child.getName();
                if ("emulated".equals(name) || "self".equals(name) || name.startsWith(".")) continue;
                addExternalVolume(child, roots, seenPaths);
            }
        }

        return roots;
    }

    /** Formats a short human-readable summary like "Internal ROMs + USB drive". */
    public static String describeScanRoots(List<File> roots) {
        if (roots == null || roots.isEmpty()) return "Internal storage";
        boolean hasInternal = false;
        int usbCount = 0;
        for (File f : roots) {
            String path = f.getAbsolutePath();
            if (path.startsWith("/storage/emulated/")) {
                hasInternal = true;
            } else {
                usbCount++;
            }
        }
        if (hasInternal && usbCount > 0) {
            return usbCount == 1 ? "Internal ROMs + USB drive" : "Internal ROMs + " + usbCount + " USB drives";
        }
        if (usbCount > 0) {
            return usbCount == 1 ? "USB drive" : usbCount + " USB drives";
        }
        return "Internal ROMs";
    }

    public static boolean isSkippedSystemDir(String dirName) {
        if (dirName == null || dirName.isEmpty()) return true;
        if (dirName.startsWith(".")) return true;
        String lower = dirName.toLowerCase(Locale.ROOT);
        return "android".equals(lower)
                || "lost.dir".equals(lower)
                || "system volume information".equals(lower)
                || "$recycle.bin".equals(lower);
    }

    private static void addExternalVolume(File volDir, List<File> roots, Set<String> seenPaths) {
        if (volDir == null || !volDir.exists() || !volDir.isDirectory() || !volDir.canRead()) return;
        File roms = new File(volDir, "ROMs");
        File romsLower = new File(volDir, "Roms");
        boolean addedSub = addIfDir(roms, roots, seenPaths) | addIfDir(romsLower, roots, seenPaths);
        if (!addedSub) {
            // Scan the USB root directly (system folders like Android/ and LOST.DIR/ are skipped by RomScanner)
            addIfDir(volDir, roots, seenPaths);
        }
    }

    private static boolean addIfDir(File dir, List<File> roots, Set<String> seenPaths) {
        if (dir != null && dir.exists() && dir.isDirectory() && dir.canRead()) {
            String abs = dir.getAbsolutePath();
            if (seenPaths.add(abs)) {
                roots.add(dir);
                return true;
            }
        }
        return false;
    }
}
