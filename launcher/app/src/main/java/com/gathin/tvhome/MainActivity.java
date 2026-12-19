package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;

import com.crispy.launcher.home.CrispyHomeController;
import com.crispy.launcher.media.SteamGridDbKeyStore;

/**
 * CrispyLauncher Home entry point.
 * Keeps the com.gathin.tvhome.MainActivity class name so manifest intent-filters, HomeKeyService,
 * and install/Home-guard scripts remain stable while all new UI lives under com.crispy.launcher.*.
 */
public class MainActivity extends Activity {

    static final String ACTION_LAUNCHER_SETTINGS = "com.gathin.tvhome.action.LAUNCHER_SETTINGS";
    static final String ACTION_VIEW_INPUTS = "com.android.tv.action.VIEW_INPUTS";
    public static final String EXTRA_OPEN_BACKDROP_PREVIEW = "crispy_open_backdrop_preview";
    static int COLUMNS = 4;

    private CrispyHomeController homeController;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SteamGridDbKeyStore.importPendingKeyIfPresent(this);
        homeController = new CrispyHomeController(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SteamGridDbKeyStore.importPendingKeyIfPresent(this);
        if (homeController != null) {
            homeController.onResume();
        }
    }

    @Override
    protected void onPause() {
        if (homeController != null) {
            homeController.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (homeController != null) {
            homeController.onDestroy();
        }
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (homeController != null) {
            if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_BACKDROP_PREVIEW, false)) {
                homeController.openBackdropPreview();
            } else {
                homeController.onNewIntent();
            }
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && homeController != null) {
            return homeController.handleBackPressed();
        }
        return super.onKeyDown(keyCode, event);
    }
}
