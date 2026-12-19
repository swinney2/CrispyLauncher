package com.crispy.launcher.games;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;

/**
 * Direct per-console standalone emulator launcher:
 * - SNES:   Snes9x EX+ (com.explusalpha.Snes9xPlus)
 * - GBA:    GBA.emu (com.explusalpha.GbaEmu)
 * - GB/GBC: GBC.emu (com.explusalpha.GbcEmu)
 * - NES:    NES.emu (com.explusalpha.NesEmu)
 * - N64:    M64Plus FZ (org.mupen64plusae.v3.alpha / fzurita / fzurita.pro)
 * - PSX:    DuckStation (com.github.stenzek.duckstation)
 * Falls back to Lemuroid if installed and no standalone emulator matches.
 */
public final class LemuroidLauncher {

    public static final String LEMUROID_PACKAGE = "com.swordfish.lemuroid";

    private LemuroidLauncher() {}

    public static boolean isInstalled(Context context, String pkg) {
        try {
            context.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean launchGame(Context context, GameEntry game, GameLibraryStore store) {
        if (game == null || game.platform == null) return false;

        if (game.romPath != null && !game.romPath.startsWith("content://")) {
            File romFile = new File(game.romPath);
            if (!romFile.exists()) {
                Toast.makeText(
                        context,
                        "Game file not found \u2014 check if your USB drive is connected",
                        Toast.LENGTH_LONG
                ).show();
                return false;
            }
        }

        Intent launch = buildStandaloneIntent(context, game);
        if (launch != null) {
            try {
                context.startActivity(launch);
                if (store != null) {
                    store.recordGameLaunched(game.id, System.currentTimeMillis());
                }
                return true;
            } catch (ActivityNotFoundException | SecurityException e) {
                Toast.makeText(context, "Could not launch " + game.title + ": " + e.getMessage(), Toast.LENGTH_LONG).show();
                return false;
            }
        }

        // Fallback to Lemuroid if installed
        if (isInstalled(context, LEMUROID_PACKAGE)) {
            PackageManager pm = context.getPackageManager();
            Intent fallback = pm.getLeanbackLaunchIntentForPackage(LEMUROID_PACKAGE);
            if (fallback == null) fallback = pm.getLaunchIntentForPackage(LEMUROID_PACKAGE);
            if (fallback != null) {
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                context.startActivity(fallback);
                if (store != null) store.recordGameLaunched(game.id, System.currentTimeMillis());
                return true;
            }
        }

        Toast.makeText(
                context,
                "No emulator installed for " + game.platform.displayName,
                Toast.LENGTH_LONG
        ).show();
        return false;
    }

    private static Intent buildStandaloneIntent(Context context, GameEntry game) {
        Uri romUri = buildRomUri(context, game.romPath);
        switch (game.platform) {
            case SNES:
                return buildEmuExIntent(context, "com.explusalpha.Snes9xPlus", romUri);
            case GBA:
                return buildEmuExIntent(context, "com.explusalpha.GbaEmu", romUri);
            case GBC:
            case GB:
                return buildEmuExIntent(context, "com.explusalpha.GbcEmu", romUri);
            case NES:
                return buildEmuExIntent(context, "com.explusalpha.NesEmu", romUri);
            case N64:
                return buildMupen64Intent(context, romUri, game.romPath);
            case PSX:
                return buildDuckStationIntent(context, game.romPath);
            case GENESIS:
            case SMS:
            case GG:
                return buildEmuExIntent(context, "com.explusalpha.MdEmu", romUri);
            case PCE:
                return buildEmuExIntent(context, "com.explusalpha.PceEmu", romUri);
            case ATARI2600:
                return buildEmuExIntent(context, "com.explusalpha.A2600Emu", romUri);
            case NDS:
                return buildGenericViewIntent(context, romUri,
                        "me.magnum.melonds", "com.dsemu.drastic");
            case PSP:
                return buildGenericViewIntent(context, romUri,
                        "org.ppsspp.ppssppgold", "org.ppsspp.ppsspp");
            case DREAMCAST:
                return buildGenericViewIntent(context, romUri,
                        "com.flycast.emulator", "io.recompiled.redream");
            default:
                return null;
        }
    }

    private static Intent buildGenericViewIntent(Context context, Uri romUri, String... pkgs) {
        for (String pkg : pkgs) {
            if (!isInstalled(context, pkg)) continue;
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setPackage(pkg);
            intent.setDataAndType(romUri, "application/octet-stream");
            intent.setClipData(ClipData.newRawUri("rom", romUri));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.grantUriPermission(pkg, romUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return intent;
        }
        return null;
    }

    private static Intent buildEmuExIntent(Context context, String pkg, Uri romUri) {
        if (!isInstalled(context, pkg)) return null;
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setComponent(new ComponentName(pkg, "com.imagine.BaseActivity"));
        intent.setDataAndType(romUri, "application/octet-stream");
        intent.setClipData(ClipData.newRawUri("rom", romUri));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.grantUriPermission(pkg, romUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return intent;
    }

    private static Intent buildMupen64Intent(Context context, Uri romUri, String romPath) {
        String[] pkgs = {
                "org.mupen64plusae.v3.alpha",
                "org.mupen64plusae.v3.fzurita.pro",
                "org.mupen64plusae.v3.fzurita"
        };
        for (String pkg : pkgs) {
            if (!isInstalled(context, pkg)) continue;
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setComponent(new ComponentName(pkg, "paulscode.android.mupen64plusae.SplashActivity"));
            intent.setDataAndType(romUri, "application/octet-stream");
            intent.setClipData(ClipData.newRawUri("rom", romUri));
            intent.putExtra("romPath", romPath);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.grantUriPermission(pkg, romUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return intent;
        }
        return null;
    }

    private static Intent buildDuckStationIntent(Context context, String romPath) {
        String pkg = "com.github.stenzek.duckstation";
        if (!isInstalled(context, pkg)) return null;
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setComponent(new ComponentName(pkg, "com.github.stenzek.duckstation.EmulationActivity"));
        intent.putExtra("bootPath", romPath);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return intent;
    }

    private static Uri buildRomUri(Context context, String romPath) {
        if (romPath != null && romPath.startsWith("content://")) {
            return Uri.parse(romPath);
        }
        return RomFileProvider.uriForFile(context, new File(romPath != null ? romPath : ""));
    }
}
