package com.crispy.launcher.home;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.gathin.tvhome.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Controller for CrispyLauncher's Phase 2 Home shell:
 * - Single 5-card tapered bottom carousel
 * - Text-only row switcher above the carousel (distinct active vs focused state)
 * - Hero title & quiet subtitle
 * - Minimal top header (date/time, Search, Wi-Fi, Settings)
 * - Dimmed focused-item backdrop (no blur until Phase 8)
 * - Strict one-focus-target-at-a-time D-pad rules
 */
public final class CrispyHomeController {

    private static final long BACKDROP_FADE_MS = 220L;

    private final Activity activity;
    private final View backdropTint;
    private final TextView headerClock;
    private final ImageButton btnSearch;
    private final ImageButton btnWifi;
    private final ImageButton btnSettings;
    private final TextView heroTitle;
    private final TextView heroSubtitle;
    private final LinearLayout rowSwitcher;
    private final TaperedCarouselView carousel;

    private final Typeface interRegular;
    private final Typeface interBold;
    private final int colorTextPrimary;
    private final int colorTextSecondary;
    private final int colorTextMuted;
    private final int defaultBackdropColor;
    private final float dp;

    private final Map<HomeRow, TextView> rowTabs = new EnumMap<>(HomeRow.class);
    private final Map<HomeRow, Integer> savedRowIndex = new EnumMap<>(HomeRow.class);
    private final Map<HomeRow, List<HomeItem>> rowData = new EnumMap<>(HomeRow.class);

    private HomeRow activeRow = HomeRow.APPS;
    private int currentBackdropColor;
    private ValueAnimator backdropAnimator;
    private boolean clockReceiverRegistered = false;

    private final SimpleDateFormat clockFormat = new SimpleDateFormat("EEE d MMM h:mm a", Locale.getDefault());

    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updateClock();
        }
    };

    public CrispyHomeController(Activity activity) {
        this.activity = activity;
        activity.setContentView(R.layout.activity_crispy_home);

        backdropTint = activity.findViewById(R.id.crispy_backdrop_tint);
        headerClock = activity.findViewById(R.id.crispy_header_clock);
        btnSearch = activity.findViewById(R.id.crispy_btn_search);
        btnWifi = activity.findViewById(R.id.crispy_btn_wifi);
        btnSettings = activity.findViewById(R.id.crispy_btn_settings);
        heroTitle = activity.findViewById(R.id.crispy_hero_title);
        heroSubtitle = activity.findViewById(R.id.crispy_hero_subtitle);
        rowSwitcher = activity.findViewById(R.id.crispy_row_switcher);
        carousel = activity.findViewById(R.id.crispy_carousel);

        dp = activity.getResources().getDisplayMetrics().density;
        interRegular = activity.getResources().getFont(R.font.inter_regular);
        interBold = activity.getResources().getFont(R.font.inter_bold);
        colorTextPrimary = activity.getResources().getColor(R.color.crispy_color_text_primary, null);
        colorTextSecondary = activity.getResources().getColor(R.color.crispy_color_text_secondary, null);
        colorTextMuted = activity.getResources().getColor(R.color.crispy_color_text_muted, null);
        defaultBackdropColor = activity.getResources().getColor(R.color.crispy_color_bg, null);
        currentBackdropColor = defaultBackdropColor;

        seedPhase2Rows();
        buildRowSwitcher();
        wireHeaderButtons();
        wireCarousel();

        selectRow(HomeRow.APPS, false);
        updateClock();
        carousel.post(carousel::requestFocus);
    }

    public void onResume() {
        updateClock();
        if (!clockReceiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            activity.registerReceiver(clockReceiver, filter);
            clockReceiverRegistered = true;
        }
    }

    public void onPause() {
        if (clockReceiverRegistered) {
            activity.unregisterReceiver(clockReceiver);
            clockReceiverRegistered = false;
        }
    }

    public void onNewIntent() {
        // Pressing Home returns cleanly to the Apps row carousel.
        if (activeRow != HomeRow.APPS) {
            selectRow(HomeRow.APPS, false);
        }
        carousel.requestFocus();
    }

    /**
     * Predictable Back behavior: from top header or row switcher, return focus to the carousel.
     * Never exit the Home screen.
     */
    public boolean handleBackPressed() {
        if (!carousel.hasFocus()) {
            carousel.requestFocus();
            return true;
        }
        return true;
    }

    private void seedPhase2Rows() {
        // Phase 2 Apps row: 5 core apps centered on Nuvio (index 2), matching Screen 01.
        // Phase 3 expands this with all installed apps, ordering, hiding, and context menus.
        List<HomeItem> apps = new ArrayList<>();
        apps.add(makeAppItem("audible", "Audible", "com.audible.application", R.drawable.ic_brand_audible, 0xFF1F1710));
        apps.add(makeAppItem("youtube", "YouTube", "com.google.android.youtube.tv", R.drawable.ic_brand_youtube, 0xFF1E1214));
        apps.add(makeAppItem("nuvio", "Nuvio", "com.nuvio.tv", R.drawable.ic_brand_nuvio, 0xFF101C22));
        apps.add(makeAppItem("spotify", "Spotify", "com.spotify.tv.android", R.drawable.ic_brand_spotify, 0xFF101D16));
        apps.add(makeAppItem("retroarch", "RetroArch", "com.retroarch.aarch64", R.drawable.ic_brand_retroarch, 0xFF171622));

        rowData.put(HomeRow.APPS, apps);
        savedRowIndex.put(HomeRow.APPS, 2); // Start centered on Nuvio

        // Other 4 rows stay honest until their dedicated phases (never fake progress or resume).
        rowData.put(HomeRow.CONTINUE_WATCHING, new ArrayList<>());
        rowData.put(HomeRow.GAMES, new ArrayList<>());
        rowData.put(HomeRow.CONTINUE_PLAYING, new ArrayList<>());
        rowData.put(HomeRow.FAVOURITES, new ArrayList<>());
    }

    private HomeItem makeAppItem(String id, String title, String pkg, int iconRes, int tintColor) {
        boolean installed = isPackageInstalled(pkg);
        String subtitle = installed ? "Press OK to open" : "Not installed on this device";
        Drawable icon = activity.getDrawable(iconRes);
        return new HomeItem(id, HomeItem.Kind.APP, title, subtitle, pkg, icon, tintColor);
    }

    private boolean isPackageInstalled(String pkg) {
        if (pkg == null) return false;
        try {
            activity.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void buildRowSwitcher() {
        rowSwitcher.removeAllViews();
        rowTabs.clear();

        int padH = Math.round(12f * dp);
        int padV = Math.round(6f * dp);
        int dotMargin = Math.round(6f * dp);

        HomeRow[] rows = HomeRow.values();
        for (int i = 0; i < rows.length; i++) {
            final HomeRow row = rows[i];
            if (i > 0) {
                TextView dot = new TextView(activity);
                dot.setText("\u00B7");
                dot.setTypeface(interRegular);
                dot.setTextSize(15f);
                dot.setTextColor(colorTextMuted);
                dot.setFocusable(false);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                dlp.setMargins(dotMargin, 0, dotMargin, 0);
                rowSwitcher.addView(dot, dlp);
            }

            TextView tab = new TextView(activity);
            tab.setId(View.generateViewId());
            tab.setText(row.label);
            tab.setTextAppearance(R.style.TextAppearance_Crispy_RowTab);
            tab.setPadding(padH, padV, padH, padV);
            tab.setBackgroundResource(R.drawable.crispy_row_tab_focus_bg);
            tab.setFocusable(true);
            tab.setFocusableInTouchMode(true);

            tab.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && activeRow != row) {
                    selectRow(row, true);
                }
            });

            tab.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                        || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    carousel.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    btnSearch.requestFocus();
                    return true;
                }
                return false;
            });

            rowSwitcher.addView(tab);
            rowTabs.put(row, tab);
        }

        // Wire horizontal neighbor focus across tabs so Left/Right stays cleanly within the switcher.
        for (int i = 0; i < rows.length; i++) {
            TextView tab = rowTabs.get(rows[i]);
            if (tab == null) continue;
            TextView leftTab = rowTabs.get(rows[Math.max(0, i - 1)]);
            TextView rightTab = rowTabs.get(rows[Math.min(rows.length - 1, i + 1)]);
            if (leftTab != null) tab.setNextFocusLeftId(leftTab.getId());
            if (rightTab != null) tab.setNextFocusRightId(rightTab.getId());
        }
    }

    private void wireHeaderButtons() {
        View.OnKeyListener downToRowSwitcher = (v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusActiveRowTab();
                return true;
            }
            return false;
        };

        btnSearch.setOnKeyListener(downToRowSwitcher);
        btnWifi.setOnKeyListener(downToRowSwitcher);
        btnSettings.setOnKeyListener(downToRowSwitcher);

        btnSearch.setOnClickListener(v ->
                Toast.makeText(activity, R.string.crispy_search_coming_soon, Toast.LENGTH_SHORT).show());

        btnWifi.setOnClickListener(v -> openSystemSettings(Settings.ACTION_WIFI_SETTINGS));
        btnSettings.setOnClickListener(v -> openSystemSettings(Settings.ACTION_SETTINGS));
    }

    private void openSystemSettings(String action) {
        Intent intent = new Intent(action);
        if (activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            activity.startActivity(intent);
        } else {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void wireCarousel() {
        carousel.setListener(new TaperedCarouselView.Listener() {
            @Override
            public void onFocusChangedItem(HomeItem item) {
                savedRowIndex.put(activeRow, carousel.getSelectedIndex());
                updateHeroAndBackdrop(item);
            }

            @Override
            public void onActivateItem(HomeItem item) {
                launchItem(item);
            }

            @Override
            public void onNavigateUp() {
                focusActiveRowTab();
            }
        });
    }

    private void focusActiveRowTab() {
        TextView tab = rowTabs.get(activeRow);
        if (tab != null) {
            tab.requestFocus();
        }
    }

    private void selectRow(HomeRow row, boolean fromTabFocus) {
        if (activeRow != null && activeRow != row) {
            savedRowIndex.put(activeRow, carousel.getSelectedIndex());
        }
        activeRow = row;

        // Update active row styling (Bold white) vs inactive (Regular secondary) — distinct from focus ring.
        for (Map.Entry<HomeRow, TextView> entry : rowTabs.entrySet()) {
            boolean isActive = entry.getKey() == activeRow;
            TextView tab = entry.getValue();
            tab.setTypeface(isActive ? interBold : interRegular);
            tab.setTextColor(isActive ? colorTextPrimary : colorTextSecondary);
        }

        List<HomeItem> items = rowData.get(activeRow);
        int idx = savedRowIndex.containsKey(activeRow) ? savedRowIndex.get(activeRow) : 0;
        carousel.setItems(items, idx, activeRow.emptyHint);

        if (!fromTabFocus && !carousel.hasFocus()) {
            carousel.requestFocus();
        }
    }

    private void updateHeroAndBackdrop(HomeItem item) {
        if (item == null) {
            heroTitle.setText(activeRow.label);
            heroSubtitle.setText(activeRow.emptyHint);
            animateBackdropColor(defaultBackdropColor);
            return;
        }
        heroTitle.setText(item.title);
        heroSubtitle.setText(item.subtitle);
        animateBackdropColor(item.backdropTintColor);
    }

    private void animateBackdropColor(int targetColor) {
        if (targetColor == currentBackdropColor) return;
        if (backdropAnimator != null) backdropAnimator.cancel();
        backdropAnimator = ValueAnimator.ofObject(new ArgbEvaluator(), currentBackdropColor, targetColor);
        backdropAnimator.setDuration(BACKDROP_FADE_MS);
        backdropAnimator.addUpdateListener(anim -> {
            currentBackdropColor = (int) anim.getAnimatedValue();
            backdropTint.setBackgroundColor(currentBackdropColor);
        });
        backdropAnimator.start();
    }

    private void launchItem(HomeItem item) {
        if (item == null || item.kind != HomeItem.Kind.APP || item.packageName == null) return;
        PackageManager pm = activity.getPackageManager();
        Intent launch = pm.getLeanbackLaunchIntentForPackage(item.packageName);
        if (launch == null) {
            launch = pm.getLaunchIntentForPackage(item.packageName);
        }
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(launch);
        } else {
            Toast.makeText(activity, item.title + " is not installed", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateClock() {
        headerClock.setText(clockFormat.format(new Date()));
    }
}
