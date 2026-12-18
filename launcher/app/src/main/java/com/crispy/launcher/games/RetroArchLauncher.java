package com.crispy.launcher.games;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.widget.Toast;

/**
 * Launches a ROM directly in RetroArch (com.retroarch.aarch64 or com.retroarch)
 * using the matching libretro Android core for the game's ConsolePlatform.
 */
public final class RetroArchLauncher {

    private static final String[] RETROARCH_PACKAGES = {
            "com.retroarch.aarch64",
            "com.retroarch"
    };

    private RetroArchLauncher() {}

    public static String findInstalledPackage(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : RETROARCH_PACKAGES) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return null;
    }

    public static boolean launchGame(Context context, GameEntry game, GameLibraryStore store) {
        if (game == null || game.platform == null) return false;
        String pkg = findInstalledPackage(context);
        if (pkg == null) {
            Toast.makeText(context, "RetroArch is not installed on this device", Toast.LENGTH_LONG).show();
            return false;
        }

        String corePath = "/data/user/0/" + pkg + "/cores/" + game.platform.retroArchCore;
        String configPath = "/storage/emulated/0/Android/data/" + pkg + "/files/retroarch.cfg";
        String apkPath = "";
        try {
            ApplicationInfo appInfo = context.getPackageManager().getApplicationInfo(pkg, 0);
            apkPath = appInfo.publicSourceDir != null ? appInfo.publicSourceDir : "";
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(pkg, "com.retroarch.browser.retroactivity.RetroActivityFuture"));
        intent.putExtra("ROM", game.romPath);
        intent.putExtra("LIBRETRO", corePath);
        intent.putExtra("CONFIGFILE", configPath);
        intent.putExtra("IME", "com.android.inputmethod.latin/.LatinIME");
        intent.putExtra("DATADIR", "/data/data/" + pkg);
        intent.putExtra("APK", apkPath);
        intent.putExtra("SDCARD", "/storage/emulated/0");
        intent.putExtra("EXTERNAL", "/storage/emulated/0/Android/data/" + pkg + "/files");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        try {
            context.startActivity(intent);
            if (store != null) {
                store.recordGameLaunched(game.id, System.currentTimeMillis());
            }
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(
                    context,
                    "Could not launch " + game.title + " in RetroArch (make sure core " + game.platform.retroArchCore + " is downloaded)",
                    Toast.LENGTH_LONG
            ).show();
            return false;
        }
    }
}
