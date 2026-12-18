package com.crispy.launcher.games;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;

/**
 * Launches games via Lemuroid (com.swordfish.lemuroid), which works natively on Android TV
 * with both standard remotes and Bluetooth gamepads without manual core setup.
 */
public final class LemuroidLauncher {

    public static final String LEMUROID_PACKAGE = "com.swordfish.lemuroid";

    private LemuroidLauncher() {}

    public static boolean isInstalled(Context context) {
        try {
            context.getPackageManager().getPackageInfo(LEMUROID_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean launchGame(Context context, GameEntry game, GameLibraryStore store) {
        if (game == null) return false;
        if (!isInstalled(context)) {
            Toast.makeText(context, "Lemuroid is not installed on this device", Toast.LENGTH_LONG).show();
            return false;
        }

        PackageManager pm = context.getPackageManager();
        Intent launch = pm.getLeanbackLaunchIntentForPackage(LEMUROID_PACKAGE);
        if (launch == null) {
            launch = pm.getLaunchIntentForPackage(LEMUROID_PACKAGE);
        }
        if (launch == null) {
            Toast.makeText(context, "Could not open Lemuroid", Toast.LENGTH_SHORT).show();
            return false;
        }

        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            context.startActivity(launch);
            if (store != null) {
                store.recordGameLaunched(game.id, System.currentTimeMillis());
            }
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(context, "Could not launch " + game.title + " in Lemuroid", Toast.LENGTH_LONG).show();
            return false;
        }
    }
}
