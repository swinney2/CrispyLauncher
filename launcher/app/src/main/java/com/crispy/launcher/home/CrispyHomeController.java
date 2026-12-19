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
import android.net.Uri;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppCatalog;
import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.games.ConsoleLibraryActivity;
import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameDetailsActivity;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameCatalog;
import com.crispy.launcher.games.GameMetadata;
import com.crispy.launcher.games.GameLibraryStore;
import com.crispy.launcher.games.LemuroidLauncher;
import com.crispy.launcher.games.RelativeTime;
import com.crispy.launcher.media.ArtPreloader;
import com.crispy.launcher.media.ArtworkSlot;
import com.crispy.launcher.media.BackdropOverlayView;
import com.crispy.launcher.media.BackdropParams;
import com.crispy.launcher.media.ContinueWatchingItem;
import com.crispy.launcher.media.ContinueWatchingRepository;
import com.crispy.launcher.media.GameArtFetcher;
import com.crispy.launcher.media.ImageArtCache;
import com.crispy.launcher.search.CrispySearchActivity;
import com.crispy.launcher.settings.CrispySettingsActivity;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Controller for CrispyLauncher's Home shell (Phase 2) + dynamic Apps row & App Context Menu (Phase 3):
 * - Single 5-card tapered bottom carousel
 * - Text-only row switcher above the carousel (distinct active vs focused state)
 * - Hero title & quiet subtitle
 * - Minimal top header (date/time, Search, Wi-Fi, Settings)
 * - Dimmed focused-item backdrop (no blur until Phase 8)
 * - Dynamic installed Apps row (core apps first, monochrome white icons, never TV banners)
 * - Centered focus-trapped App Context Menu (Open, Favourite, Move/Reorder, Hide, App Info)
 */
public final class CrispyHomeController {

    private static final long BACKDROP_FADE_MS = 220L;
    private static final long RIBBON_FADE_MS = 260L;
    private static final String REORDER_HINT = "Moving \u00B7 Left/Right to reorder \u00B7 OK or Back when done";

    private final Activity activity;
    private final AppPrefsStore appPrefs;
    private final GameLibraryStore gameStore;
    private final SettingsPrefsStore settingsStore;
    private final View backdropTint;
    private final BackdropOverlayView backdropOverlayView;
    private final CrossfadeBackdropHelper backdropHelper;
    private final View[] backdropLayers;
    private final LightRibbonView lightRibbon;
    private boolean ribbonShown = false;
    private final GlassLightSource glassLightSource = new GlassLightSource();
    private final ViewGroup mainContent;
    private final TextView headerClock;
    private final ImageButton btnSearch;
    private final ImageButton btnWifi;
    private final ImageButton btnSettings;
    private final TextView heroTitle;
    private final TextView heroSubtitle;
    private final LinearLayout rowSwitcher;
    private final TaperedCarouselView carousel;
    private static final String ACTION_SCAN_GAMES = "action:scan_games";

    private final AppContextMenuOverlay appContextMenu;
    private final GameContextMenuOverlay gameContextMenu;
    private final GameArtworkPickerOverlay artworkPicker;
    private final WifiQuickPanelOverlay wifiQuickPanel;
    private final BackdropCustomizeOverlay backdropOverlay;
    private final RomScanOverlay romScanOverlay;
    private String lastMenuGameId;
    private String activeBackdropGameId;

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
        this.appPrefs = new AppPrefsStore(activity);
        this.gameStore = new GameLibraryStore(activity);
        this.settingsStore = new SettingsPrefsStore(activity);
        activity.setContentView(R.layout.activity_crispy_home);

        backdropTint = activity.findViewById(R.id.crispy_backdrop_tint);
        backdropOverlayView = activity.findViewById(R.id.crispy_backdrop_scrim);
        ImageView backdropImageBack = activity.findViewById(R.id.crispy_backdrop_image_back);
        ImageView backdropImageFront = activity.findViewById(R.id.crispy_backdrop_image);
        backdropHelper = new CrossfadeBackdropHelper(backdropImageBack, backdropImageFront);
        backdropHelper.setGlassLightSource(glassLightSource);
        backdropLayers = new View[]{backdropTint, backdropImageBack, backdropImageFront, backdropOverlayView};
        lightRibbon = activity.findViewById(R.id.crispy_light_ribbon);
        lightRibbon.setFailureListener(this::onRibbonFailed);
        android.util.DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        glassLightSource.setScreenSize(dm.widthPixels, dm.heightPixels);
        glassLightSource.updateSettings(settingsStore);
        applyOverlayProfile();
        mainContent = activity.findViewById(R.id.crispy_content);
        headerClock = activity.findViewById(R.id.crispy_header_clock);
        btnSearch = activity.findViewById(R.id.crispy_btn_search);
        btnWifi = activity.findViewById(R.id.crispy_btn_wifi);
        btnSettings = activity.findViewById(R.id.crispy_btn_settings);
        heroTitle = activity.findViewById(R.id.crispy_hero_title);
        heroSubtitle = activity.findViewById(R.id.crispy_hero_subtitle);
        rowSwitcher = activity.findViewById(R.id.crispy_row_switcher);
        carousel = activity.findViewById(R.id.crispy_carousel);
        carousel.setGlassLightSource(glassLightSource);
        CrispyGlassSurface.applyHeaderButton(btnSearch, activity, settingsStore, glassLightSource);
        CrispyGlassSurface.applyHeaderButton(btnWifi, activity, settingsStore, glassLightSource);
        CrispyGlassSurface.applyHeaderButton(btnSettings, activity, settingsStore, glassLightSource);
        FrameLayout modalOverlay = activity.findViewById(R.id.crispy_modal_overlay);

        dp = activity.getResources().getDisplayMetrics().density;
        interRegular = activity.getResources().getFont(R.font.inter_regular);
        interBold = activity.getResources().getFont(R.font.inter_bold);
        colorTextPrimary = activity.getResources().getColor(R.color.crispy_color_text_primary, null);
        colorTextSecondary = activity.getResources().getColor(R.color.crispy_color_text_secondary, null);
        colorTextMuted = activity.getResources().getColor(R.color.crispy_color_text_muted, null);
        defaultBackdropColor = activity.getResources().getColor(R.color.crispy_color_bg, null);
        currentBackdropColor = defaultBackdropColor;

        appContextMenu = new AppContextMenuOverlay(activity, modalOverlay, mainContent, new AppContextMenuOverlay.Callback() {
            @Override
            public void onOpenApp(HomeItem item) {
                launchItem(item);
            }

            @Override
            public void onToggleFavourite(HomeItem item) {
                if (item.packageName == null) return;
                boolean nowFav = appPrefs.toggleAppFavourite(item.packageName);
                reloadAppsAndFavorites(item.packageName);
                Toast.makeText(
                        activity,
                        nowFav ? item.title + " added to favorites" : item.title + " removed from favorites",
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onStartMove(HomeItem item) {
                if (activeRow != HomeRow.APPS) return;
                carousel.setReorderMode(true);
                carousel.requestFocus();
                updateHeroAndBackdrop(carousel.getSelectedItem());
            }

            @Override
            public void onHideApp(HomeItem item) {
                if (item.packageName == null) return;
                int prevIdx = carousel.getSelectedIndex();
                appPrefs.hideApp(item.packageName);
                reloadAppsRowAtIndex(prevIdx);
                Toast.makeText(activity, item.title + " hidden from Apps", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onOpenAppInfo(HomeItem item) {
                openAppInfo(item.packageName);
            }

            @Override
            public void onDismissed() {
                carousel.requestFocus();
            }
        });

        artworkPicker = new GameArtworkPickerOverlay(activity, modalOverlay, mainContent, new GameArtworkPickerOverlay.Callback() {
            @Override
            public void onArtworkChanged(GameEntry game, ArtworkSlot slot) {
                applyGameArtworkUpdate(game, slot);
            }

            @Override
            public void onReturnToMenu(GameEntry game) {
                if (game != null) {
                    lastMenuGameId = game.id;
                    gameContextMenu.show(game, appPrefs.isFavoriteId(game.id), true);
                } else {
                    carousel.requestFocus();
                }
            }
        });

        gameContextMenu = new GameContextMenuOverlay(activity, modalOverlay, mainContent, new GameContextMenuOverlay.Callback() {
            @Override
            public void onStartGame(GameEntry game) {
                LemuroidLauncher.launchGame(activity, game, gameStore);
                reloadGamesAndContinuePlaying();
            }

            @Override
            public void onViewDetails(GameEntry game) {
                Intent i = new Intent(activity, GameDetailsActivity.class);
                i.putExtra(GameDetailsActivity.EXTRA_GAME_ID, game.id);
                activity.startActivity(i);
            }

            @Override
            public void onChangeArtwork(GameEntry game) {
                lastMenuGameId = game != null ? game.id : null;
                artworkPicker.show(game);
            }

            @Override
            public void onToggleFavorite(GameEntry game) {
                boolean nowFav = appPrefs.toggleFavoriteId(game.id);
                reloadAllRowsPreservingSelection();
                Toast.makeText(
                        activity,
                        nowFav ? game.title + " added to favorites" : game.title + " removed from favorites",
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onDismissed() {
                restoreFocusToGameId(lastMenuGameId);
                carousel.requestFocus();
            }
        });

        wifiQuickPanel = new WifiQuickPanelOverlay(activity, modalOverlay, mainContent, () -> btnWifi.requestFocus());
        backdropOverlay = new BackdropCustomizeOverlay(activity, modalOverlay, mainContent, settingsStore,
                new BackdropCustomizeOverlay.Callback() {
                    @Override
                    public void onAppearanceChanged() {
                        applyAppearanceSettings();
                        updateHeroAndBackdrop(carousel.getSelectedItem(), true);
                    }

                    @Override
                    public void onDismissed() {
                        carousel.requestFocus();
                    }
                });

        romScanOverlay = new RomScanOverlay(activity, modalOverlay, mainContent, gameStore,
                new RomScanOverlay.Callback() {
                    @Override
                    public void onScanFinished() {
                        reloadAllRowsPreservingSelection();
                        carousel.requestFocus();
                    }

                    @Override
                    public void onDismissed() {
                        carousel.requestFocus();
                    }
                });

        romScanOverlay.setGlassLightSource(glassLightSource);
        appContextMenu.setGlassLightSource(glassLightSource);
        gameContextMenu.setGlassLightSource(glassLightSource);
        artworkPicker.setGlassLightSource(glassLightSource);
        wifiQuickPanel.setGlassLightSource(glassLightSource);
        backdropOverlay.setGlassLightSource(glassLightSource);

        initRows();
        lightRibbon.setTiles(rowData.get(HomeRow.GAMES));
        buildRowSwitcher();
        wireHeaderButtons();
        wireCarousel();

        selectRow(HomeRow.APPS, false);
        updateClock();
        carousel.post(carousel::requestFocus);
    }

    private final Runnable catalogRefresh = this::refreshCatalogRows;

    private void refreshCatalogRows() {
        if (!appContextMenu.isShowing() && !gameContextMenu.isShowing() && !artworkPicker.isShowing()
                && !wifiQuickPanel.isShowing() && !backdropOverlay.isShowing()
                && !romScanOverlay.isShowing() && !carousel.isReorderMode()) {
            reloadAllRowsPreservingSelection();
        }
    }

    public void onDestroy() {
        lightRibbon.release();
    }

    public void onResume() {
        lightRibbon.setPaused(false);
        GameCatalog.observe(catalogRefresh);
        updateClock();
        if (!clockReceiverRegistered) {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            activity.registerReceiver(clockReceiver, filter);
            clockReceiverRegistered = true;
        }
        if (!appContextMenu.isShowing() && !gameContextMenu.isShowing() && !artworkPicker.isShowing()
                && !wifiQuickPanel.isShowing() && !backdropOverlay.isShowing()
                && !romScanOverlay.isShowing() && !carousel.isReorderMode()) {
            applyHeaderSettings();
            applyAppearanceSettings();
            buildRowSwitcher();
            List<HomeRow> visible = settingsStore.getVisibleRows();
            if (!visible.contains(activeRow)) {
                activeRow = visible.get(0);
                applyRibbonForActiveRow();
            }
            reloadAllRowsPreservingSelection();
            updateRowTabStyling();
        }
    }

    public void onPause() {
        lightRibbon.setPaused(true);
        GameCatalog.remove(catalogRefresh);
        if (clockReceiverRegistered) {
            activity.unregisterReceiver(clockReceiver);
            clockReceiverRegistered = false;
        }
    }

    public void onNewIntent() {
        if (appContextMenu.isShowing()) {
            appContextMenu.dismiss();
        }
        if (artworkPicker.isShowing()) {
            artworkPicker.dismiss();
        }
        if (gameContextMenu.isShowing()) {
            gameContextMenu.dismiss();
        }
        if (wifiQuickPanel.isShowing()) {
            wifiQuickPanel.dismiss();
        }
        if (backdropOverlay.isShowing()) {
            backdropOverlay.dismiss();
        }
        if (romScanOverlay.isShowing()) {
            romScanOverlay.dismiss();
        }
        if (carousel.isReorderMode()) {
            finishReorderMode();
        }
        if (activeRow != HomeRow.APPS) {
            selectRow(HomeRow.APPS, false);
        }
        carousel.requestFocus();
    }

    /**
     * Predictable Back behavior:
     * 1. Dismiss App Context Menu and restore carousel focus.
     * 2. Exit Reorder Mode and persist order.
     * 3. Return focus from top header or row switcher to the carousel.
     * Never exits the Home screen.
     */
    public boolean handleBackPressed() {
        if (appContextMenu.isShowing()) {
            appContextMenu.dismiss();
            return true;
        }
        if (artworkPicker.isShowing()) {
            artworkPicker.dismiss();
            return true;
        }
        if (gameContextMenu.isShowing()) {
            gameContextMenu.dismiss();
            return true;
        }
        if (wifiQuickPanel.isShowing()) {
            wifiQuickPanel.dismiss();
            return true;
        }
        if (backdropOverlay.isShowing()) {
            backdropOverlay.dismiss();
            return true;
        }
        if (romScanOverlay.isShowing()) {
            romScanOverlay.dismiss();
            return true;
        }
        if (carousel.isReorderMode()) {
            finishReorderMode();
            return true;
        }
        if (!carousel.hasFocus()) {
            carousel.requestFocus();
            return true;
        }
        return true;
    }

    private void initRows() {
        rowData.put(HomeRow.APPS, AppCatalog.loadVisibleApps(activity, appPrefs));
        savedRowIndex.put(HomeRow.APPS, 0);
        rowData.put(HomeRow.GAMES, buildConsoleItems());
        savedRowIndex.put(HomeRow.GAMES, 0);
        rowData.put(HomeRow.CONTINUE_PLAYING, buildContinuePlayingItems());
        savedRowIndex.put(HomeRow.CONTINUE_PLAYING, 0);
        rowData.put(HomeRow.FAVOURITES, buildMixedFavoriteItems());
        savedRowIndex.put(HomeRow.FAVOURITES, 0);

        rowData.put(HomeRow.CONTINUE_WATCHING, buildContinueWatchingItems());
        savedRowIndex.put(HomeRow.CONTINUE_WATCHING, 0);

        // Silently warm game artwork cache in the background on 2 low-priority threads
        ArtPreloader.warmLibraryInBackground(activity, gameStore.getAllGames());
    }

    private List<HomeItem> buildContinueWatchingItems() {
        List<ContinueWatchingItem> media = ContinueWatchingRepository.loadContinueWatching(activity);
        List<HomeItem> out = new ArrayList<>(media.size());
        for (ContinueWatchingItem m : media) {
            android.graphics.Bitmap cachedArt = ImageArtCache.getCached(m.posterArtUri);
            HomeItem hi = new HomeItem(
                    m.id,
                    HomeItem.Kind.MEDIA,
                    m.title,
                    m.subtitle,
                    m.packageName,
                    activity.getDrawable(R.drawable.ic_crispy_play),
                    0xFF101C22,
                    m.posterArtUri,
                    cachedArt,
                    m.progressFraction,
                    m.intentUri
            );
            out.add(hi);
            if (cachedArt == null && m.posterArtUri != null && !m.posterArtUri.isEmpty()) {
                ImageArtCache.load(activity, m.posterArtUri, (uri, bmp) -> {
                    hi.artworkBitmap = bmp;
                    if (activeRow == HomeRow.CONTINUE_WATCHING) {
                        carousel.notifyArtworkUpdated();
                        if (carousel.getSelectedItem() == hi) {
                            updateHeroAndBackdrop(hi);
                        }
                    } else if (activeRow == HomeRow.APPS) {
                        HomeItem focused = carousel.getSelectedItem();
                        if (focused != null && "com.nuvio.tv".equals(focused.packageName)) {
                            updateHeroAndBackdrop(focused);
                        }
                    }
                });
            }
        }
        return out;
    }

    private void reloadAllRowsPreservingSelection() {
        HomeItem cur = carousel.getSelectedItem();
        String focusId = cur != null ? cur.id : null;

        List<HomeItem> apps = AppCatalog.loadVisibleApps(activity, appPrefs);
        rowData.put(HomeRow.APPS, apps);
        savedRowIndex.put(HomeRow.APPS, findItemIdIndex(apps, focusId, savedRowIndex.getOrDefault(HomeRow.APPS, 0)));

        List<HomeItem> consoles = buildConsoleItems();
        rowData.put(HomeRow.GAMES, consoles);
        savedRowIndex.put(HomeRow.GAMES, findItemIdIndex(consoles, focusId, savedRowIndex.getOrDefault(HomeRow.GAMES, 0)));

        List<HomeItem> playing = buildContinuePlayingItems();
        rowData.put(HomeRow.CONTINUE_PLAYING, playing);
        savedRowIndex.put(HomeRow.CONTINUE_PLAYING, findItemIdIndex(playing, focusId, savedRowIndex.getOrDefault(HomeRow.CONTINUE_PLAYING, 0)));

        List<HomeItem> watching = buildContinueWatchingItems();
        rowData.put(HomeRow.CONTINUE_WATCHING, watching);
        savedRowIndex.put(HomeRow.CONTINUE_WATCHING, findItemIdIndex(watching, focusId, savedRowIndex.getOrDefault(HomeRow.CONTINUE_WATCHING, 0)));

        List<HomeItem> favs = buildMixedFavoriteItems();
        rowData.put(HomeRow.FAVOURITES, favs);
        savedRowIndex.put(HomeRow.FAVOURITES, findItemIdIndex(favs, focusId, savedRowIndex.getOrDefault(HomeRow.FAVOURITES, 0)));

        List<HomeItem> currentList = rowData.get(activeRow);
        int idx = savedRowIndex.getOrDefault(activeRow, 0);
        carousel.setItems(currentList, idx, activeRow.emptyHint);
    }

    private void reloadGamesAndContinuePlaying() {
        rowData.put(HomeRow.GAMES, buildConsoleItems());
        rowData.put(HomeRow.CONTINUE_PLAYING, buildContinuePlayingItems());
        if (activeRow == HomeRow.GAMES || activeRow == HomeRow.CONTINUE_PLAYING) {
            List<HomeItem> list = rowData.get(activeRow);
            int idx = savedRowIndex.getOrDefault(activeRow, 0);
            carousel.setItems(list, idx, activeRow.emptyHint);
        }
    }

    private List<HomeItem> buildContinuePlayingItems() {
        List<GameEntry> recent = gameStore.getRecentlyPlayedGames();
        List<HomeItem> out = new ArrayList<>(recent.size());
        long now = System.currentTimeMillis();
        for (GameEntry g : recent) {
            String subtitle = g.platform.displayName + " \u00B7 " + RelativeTime.formatLastPlayed(g.lastPlayedMs, now);
            out.add(buildGameHomeItem(g, subtitle, HomeRow.CONTINUE_PLAYING));
        }
        return out;
    }

    private HomeItem buildGameHomeItem(GameEntry g, String subtitle, HomeRow targetRow) {
        GameMetadata info = GameCatalog.find(g);
        if (info != null && !info.summary().isEmpty()) {
            subtitle = g.platform.displayName + " · " + info.summary();
            if (g.lastPlayedMs > 0) subtitle += " · " + RelativeTime.formatLastPlayed(g.lastPlayedMs, System.currentTimeMillis());
        }
        String artKey = GameArtFetcher.cacheKeyFor(activity, g, ArtworkSlot.CARD);
        android.graphics.Bitmap cached = ImageArtCache.getCached(artKey);
        HomeItem hi = new HomeItem(
                g.id,
                HomeItem.Kind.GAME,
                g.title,
                subtitle,
                null,
                activity.getDrawable(g.platform.iconRes),
                g.platform.backdropTint,
                artKey,
                cached,
                false,
                -1f,
                null
        );
        if (cached == null && artKey != null) {
            ArtPreloader.loadGameArt(activity, g, (game, key, bmp) -> {
                String currentCardKey = GameArtFetcher.cacheKeyFor(activity, game, ArtworkSlot.CARD);
                if (!java.util.Objects.equals(currentCardKey, key)) return;
                hi.artworkBitmap = bmp;
                if (activeRow == targetRow) {
                    carousel.notifyArtworkUpdated();
                    if (carousel.getSelectedItem() == hi) {
                        updateHeroAndBackdrop(hi);
                    }
                }
            });
        }
        return hi;
    }

    private List<HomeItem> buildMixedFavoriteItems() {
        List<String> favIds = appPrefs.getFavourites();
        if (favIds.isEmpty()) return new ArrayList<>();

        Map<String, HomeItem> appItemsById = new java.util.HashMap<>();
        for (HomeItem appItem : AppCatalog.loadFavoriteApps(activity, appPrefs)) {
            appItemsById.put(appItem.id, appItem);
        }
        Map<String, GameEntry> gamesById = new java.util.HashMap<>();
        for (GameEntry g : gameStore.getAllGames()) {
            gamesById.put(g.id, g);
        }

        long now = System.currentTimeMillis();
        List<HomeItem> mixed = new ArrayList<>();
        for (String id : favIds) {
            if (id == null) continue;
            if (id.startsWith("app:")) {
                HomeItem app = appItemsById.get(id);
                if (app != null) mixed.add(app);
            } else if (id.startsWith("game:")) {
                GameEntry g = gamesById.get(id);
                if (g != null) {
                    String subtitle = g.lastPlayedMs > 0L
                            ? g.platform.displayName + " \u00B7 " + RelativeTime.formatLastPlayed(g.lastPlayedMs, now)
                            : g.platform.displayName + " \u00B7 Favorite";
                    mixed.add(buildGameHomeItem(g, subtitle, HomeRow.FAVOURITES));
                }
            }
        }
        return mixed;
    }

    private static int findItemIdIndex(List<HomeItem> list, String id, int fallback) {
        if (list == null || list.isEmpty()) return 0;
        if (id != null) {
            for (int i = 0; i < list.size(); i++) {
                if (id.equals(list.get(i).id)) return i;
            }
        }
        return Math.max(0, Math.min(fallback, list.size() - 1));
    }

    private List<HomeItem> buildConsoleItems() {
        List<String> favs = appPrefs.getFavourites();
        List<HomeItem> list = new ArrayList<>();
        for (ConsolePlatform p : ConsolePlatform.values()) {
            List<GameEntry> games = gameStore.getGamesForPlatform(p);
            int count = games.size();
            if (count == 0) continue; // Only show consoles that actually have scanned games
            int favCount = 0;
            for (GameEntry g : games) {
                if (favs.contains(AppPrefsStore.appFavouriteId(g.id)) || favs.contains(g.id)) {
                    favCount++;
                }
            }
            GameEntry lastPlayed = gameStore.getLastPlayedForPlatform(p);
            StringBuilder sb = new StringBuilder();
            sb.append(count).append(count == 1 ? " game" : " games");
            if (favCount > 0) {
                sb.append(" \u00B7 ").append(favCount).append(favCount == 1 ? " favorite" : " favorites");
            }
            if (lastPlayed != null) {
                sb.append(" \u00B7 Last played: ").append(lastPlayed.title);
            }
            HomeItem consoleItem = new HomeItem(
                    p.id,
                    HomeItem.Kind.CONSOLE,
                    p.shortLabel,
                    sb.toString(),
                    p.displayName,
                    activity.getDrawable(p.iconRes),
                    p.backdropTint
            );
            consoleItem.consoleGlowColor = p.glowColor;
            list.add(consoleItem);
        }

        // Always append a "Scan for games" tile at the end of the Games carousel
        list.add(new HomeItem(
                ACTION_SCAN_GAMES,
                HomeItem.Kind.ACTION,
                activity.getString(R.string.crispy_add_game_folder),
                "Scan internal storage and USB drives for new consoles and games",
                null,
                activity.getDrawable(R.drawable.ic_crispy_folder_add),
                defaultBackdropColor
        ));
        return list;
    }

    private void reloadAppsAndFavorites(String focusPackage) {
        List<HomeItem> apps = AppCatalog.loadVisibleApps(activity, appPrefs);
        rowData.put(HomeRow.APPS, apps);

        int appIdx = findPackageIndex(apps, focusPackage, savedRowIndex.getOrDefault(HomeRow.APPS, 0));
        savedRowIndex.put(HomeRow.APPS, appIdx);

        List<HomeItem> favs = buildMixedFavoriteItems();
        rowData.put(HomeRow.FAVOURITES, favs);
        int favIdx = findPackageIndex(favs, focusPackage, savedRowIndex.getOrDefault(HomeRow.FAVOURITES, 0));
        savedRowIndex.put(HomeRow.FAVOURITES, favIdx);

        if (activeRow == HomeRow.APPS) {
            carousel.setItems(apps, appIdx, HomeRow.APPS.emptyHint);
        } else if (activeRow == HomeRow.FAVOURITES) {
            carousel.setItems(favs, favIdx, HomeRow.FAVOURITES.emptyHint);
        }
    }

    private static int findPackageIndex(List<HomeItem> list, String pkg, int fallback) {
        if (list.isEmpty()) return 0;
        if (pkg != null) {
            for (int i = 0; i < list.size(); i++) {
                if (pkg.equals(list.get(i).packageName)) return i;
            }
        }
        return Math.max(0, Math.min(fallback, list.size() - 1));
    }

    private void reloadAppsRowAtIndex(int targetIndex) {
        List<HomeItem> apps = AppCatalog.loadVisibleApps(activity, appPrefs);
        rowData.put(HomeRow.APPS, apps);
        int idx = apps.isEmpty() ? 0 : Math.max(0, Math.min(targetIndex, apps.size() - 1));
        savedRowIndex.put(HomeRow.APPS, idx);
        if (activeRow == HomeRow.APPS) {
            carousel.setItems(apps, idx, HomeRow.APPS.emptyHint);
        }
    }

    private void finishReorderMode() {
        carousel.setReorderMode(false);
        persistCurrentAppsOrder();
        updateHeroAndBackdrop(carousel.getSelectedItem());
    }

    private void persistCurrentAppsOrder() {
        if (activeRow != HomeRow.APPS) return;
        List<HomeItem> snapshot = carousel.getItemsSnapshot();
        rowData.put(HomeRow.APPS, snapshot);
        List<String> order = new ArrayList<>(snapshot.size());
        for (HomeItem it : snapshot) {
            if (it.packageName != null) order.add(it.packageName);
        }
        appPrefs.saveAppOrder(order);
    }

    private void buildRowSwitcher() {
        rowSwitcher.removeAllViews();
        rowTabs.clear();

        int padH = Math.round(12f * dp);
        int padV = Math.round(6f * dp);
        int dotMargin = Math.round(6f * dp);

        List<HomeRow> visibleRows = settingsStore.getVisibleRows();
        HomeRow[] rows = visibleRows.toArray(new HomeRow[0]);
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
                activity.startActivity(new Intent(activity, CrispySearchActivity.class)));

        btnWifi.setOnClickListener(v -> wifiQuickPanel.show());
        btnSettings.setOnClickListener(v ->
                activity.startActivity(new Intent(activity, CrispySettingsActivity.class)));
        applyHeaderSettings();
    }

    public void openBackdropPreview() {
        // The Games row has no backdrop art to preview.
        if (activeRow == HomeRow.GAMES) selectRow(HomeRow.APPS, false);
        applyAppearanceSettings();
        backdropOverlay.show();
    }

    private void applyHeaderSettings() {
        headerClock.setVisibility(settingsStore.isStatusBarShown() ? View.VISIBLE : View.INVISIBLE);
    }

    private void applyAppearanceSettings() {
        glassLightSource.updateSettings(settingsStore);
        carousel.setGlassSettings(settingsStore.isFrostedGlassEnabled(), settingsStore.getSurfaceOpacity());
        applyOverlayProfile();
    }

    private void applyOverlayProfile() {
        if (backdropOverlayView != null) {
            backdropOverlayView.configure(
                    BackdropOverlayView.Profile.HOME,
                    BackdropParams.fromSettings(settingsStore, 0, 0f)
            );
        }
    }

    private void openSystemSettings(String action) {
        Intent intent = new Intent(action);
        if (activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            activity.startActivity(intent);
        } else {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private boolean canOpenAppInfo(String pkg) {
        if (pkg == null) return false;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
        return activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null;
    }

    private void openAppInfo(String pkg) {
        if (pkg == null) return;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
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
            public void onContextMenu(HomeItem item) {
                if (item == null) return;
                if (item.kind == HomeItem.Kind.APP && item.packageName != null) {
                    boolean isFav = appPrefs.isAppFavourite(item.packageName);
                    appContextMenu.show(item, isFav, canOpenAppInfo(item.packageName));
                } else if (item.kind == HomeItem.Kind.GAME) {
                    GameEntry game = findGameById(item.id);
                    if (game != null) {
                        lastMenuGameId = game.id;
                        gameContextMenu.show(game, appPrefs.isFavoriteId(game.id));
                    }
                }
            }

            @Override
            public void onReorderItem(int fromIndex, int toIndex) {
                persistCurrentAppsOrder();
            }

            @Override
            public void onReorderFinished() {
                persistCurrentAppsOrder();
                updateHeroAndBackdrop(carousel.getSelectedItem());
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
        updateRowTabStyling();
        applyRibbonForActiveRow();

        List<HomeItem> items = rowData.get(activeRow);
        int idx = savedRowIndex.containsKey(activeRow) ? savedRowIndex.get(activeRow) : 0;
        carousel.setItems(items, idx, activeRow.emptyHint);

        if (!fromTabFocus && !carousel.hasFocus()) {
            carousel.requestFocus();
        }
    }

    /** The Games row shows the light ribbon; every other row shows cards over the backdrop. */
    private void applyRibbonForActiveRow() {
        boolean show = activeRow == HomeRow.GAMES && !lightRibbon.hasFailed();
        carousel.setRibbon(show ? lightRibbon : null);
        if (show == ribbonShown) return;
        ribbonShown = show;

        for (View layer : backdropLayers) layer.setVisibility(View.VISIBLE);
        lightRibbon.setVisibility(View.VISIBLE);
        lightRibbon.animate().alpha(show ? 1f : 0f).setDuration(RIBBON_FADE_MS).withEndAction(() -> {
            // Whatever is fully covered or fully faded costs nothing from here on.
            if (show) {
                for (View layer : backdropLayers) layer.setVisibility(View.INVISIBLE);
            } else {
                lightRibbon.setVisibility(View.INVISIBLE);
            }
        });
        carousel.setAlpha(0f);
        carousel.animate().alpha(1f).setDuration(RIBBON_FADE_MS);
    }

    private void onRibbonFailed() {
        if (!ribbonShown) return;
        lightRibbon.animate().cancel();
        lightRibbon.setVisibility(View.INVISIBLE);
        ribbonShown = false;
        for (View layer : backdropLayers) layer.setVisibility(View.VISIBLE);
        carousel.setRibbon(null);
        carousel.setItems(rowData.get(activeRow), carousel.getSelectedIndex(), activeRow.emptyHint);
    }

    private void updateRowTabStyling() {
        for (Map.Entry<HomeRow, TextView> entry : rowTabs.entrySet()) {
            boolean isActive = entry.getKey() == activeRow;
            TextView tab = entry.getValue();
            tab.setTypeface(isActive ? interBold : interRegular);
            tab.setTextColor(isActive ? colorTextPrimary : colorTextSecondary);
        }
    }

    private void updateHeroAndBackdrop(HomeItem item) {
        updateHeroAndBackdrop(item, false);
    }

    private void updateHeroAndBackdrop(HomeItem item, boolean immediateBackdrop) {
        if (item == null) {
            heroTitle.setText(activeRow.label);
            heroSubtitle.setText(activeRow.emptyHint);
            animateBackdropColor(defaultBackdropColor);
            backdropHelper.update(null, null, null, false, immediateBackdrop);
            return;
        }
        // For console cards, show full platform name in hero (e.g. "Super Nintendo") while card shows shortLabel ("SNES").
        String heroName = (item.kind == HomeItem.Kind.CONSOLE && item.packageName != null)
                ? item.packageName
                : item.title;
        String subtitleText = carousel.isReorderMode() ? REORDER_HINT : item.subtitle;

        // Live Nuvio backdrop & truthful subtitle on Apps row (Screen 01)
        String artKey = item.artworkUri != null ? item.artworkUri : item.id;
        android.graphics.Bitmap artBmp = item.artworkBitmap;
        int tintColor = item.backdropTintColor;
        float consoleTintBlend = 0f;
        activeBackdropGameId = null;
        boolean asyncGameBackdrop = false;
        if (item.kind == HomeItem.Kind.GAME) {
            GameEntry game = findGameById(item.id);
            if (game != null) {
                tintColor = game.platform.backdropTint;
                activeBackdropGameId = game.id;
                String bgKey = GameArtFetcher.cacheKeyFor(activity, game, ArtworkSlot.BACKDROP);
                if (bgKey == null) {
                    artKey = null;
                    artBmp = null;
                } else {
                    android.graphics.Bitmap cachedBg = ImageArtCache.getCached(bgKey);
                    if (cachedBg != null && !cachedBg.isRecycled()) {
                        artKey = bgKey;
                        artBmp = cachedBg;
                    } else {
                        artKey = null;
                        artBmp = null;
                        asyncGameBackdrop = true;
                        final String requestedGameId = game.id;
                        final String requestedKey = bgKey;
                        final int gameTint = tintColor;
                        ArtPreloader.loadGameBackdrop(activity, game, (g, k, bmp) -> {
                            if (g == null || !requestedGameId.equals(activeBackdropGameId)) return;
                            String currentKey = GameArtFetcher.cacheKeyFor(activity, g, ArtworkSlot.BACKDROP);
                            if (!java.util.Objects.equals(requestedKey, currentKey) || !java.util.Objects.equals(k, currentKey)) {
                                return;
                            }
                            if (bmp != null && !bmp.isRecycled() && k != null) {
                                updateBackdropArtwork(k, bmp, gameTint, 0f, false);
                            } else {
                                backdropHelper.update(null, null, null, false, false);
                            }
                        });
                    }
                }
            }
        } else if (item.kind == HomeItem.Kind.APP && "com.nuvio.tv".equals(item.packageName)) {
            HomeItem topNuvio = findTopNuvioContinueWatching();
            if (topNuvio != null) {
                if (!carousel.isReorderMode()) {
                    String sub = topNuvio.subtitle;
                    if (sub != null && !sub.isEmpty() && !sub.equalsIgnoreCase("Nuvio")) {
                        subtitleText = "Continue Watching \u00B7 " + topNuvio.title + " \u00B7 " + sub;
                    } else {
                        subtitleText = "Continue Watching \u00B7 " + topNuvio.title;
                    }
                }
                if (topNuvio.artworkBitmap != null && !topNuvio.artworkBitmap.isRecycled()) {
                    artKey = topNuvio.artworkUri != null ? topNuvio.artworkUri : topNuvio.id;
                    artBmp = topNuvio.artworkBitmap;
                }
            }
        } else if (ribbonShown) {
            // The light ribbon is the backdrop, so no game art is loaded for this row.
            artBmp = null;
            tintColor = defaultBackdropColor;
        } else if (item.kind == HomeItem.Kind.CONSOLE) {
            // Drive console backdrop from last-played game (or featured game in that console) matching Screen 02
            ConsolePlatform cp = ConsolePlatform.fromId(item.id);
            if (cp != null) {
                tintColor = cp.backdropTint;
                consoleTintBlend = 0.40f;
                GameEntry heroGame = gameStore.getLastPlayedForPlatform(cp);
                if (heroGame == null) {
                    List<GameEntry> consoleGames = gameStore.getGamesForPlatform(cp);
                    if (!consoleGames.isEmpty()) heroGame = consoleGames.get(0);
                }
                if (heroGame != null) {
                    String lpKey = GameArtFetcher.primaryKeyFor(heroGame);
                    android.graphics.Bitmap cached = ImageArtCache.getCached(lpKey);
                    if (cached != null && !cached.isRecycled()) {
                        artKey = lpKey;
                        artBmp = cached;
                    } else {
                        final String consoleId = item.id;
                        final String requestedKey = lpKey;
                        final int consoleTint = cp.backdropTint;
                        ArtPreloader.loadAutoGameArt(activity, heroGame, (g, k, bmp) -> {
                            HomeItem focused = carousel.getSelectedItem();
                            if (activeRow == HomeRow.GAMES && focused != null && consoleId.equals(focused.id)
                                    && requestedKey != null && requestedKey.equals(k)
                                    && bmp != null && !bmp.isRecycled()) {
                                updateBackdropArtwork(k, bmp, consoleTint, 0.40f, false);
                            }
                        });
                    }
                }
            }
        }

        heroTitle.setText(heroName);
        heroSubtitle.setText(subtitleText);
        animateBackdropColor(settingsStore.isBackdropEnabled() ? item.backdropTintColor : defaultBackdropColor);
        if (!asyncGameBackdrop) {
            updateBackdropArtwork(artKey, artBmp, tintColor, consoleTintBlend, immediateBackdrop);
        } else {
            backdropHelper.update(null, null, null, false, immediateBackdrop);
        }
    }

    private void restoreFocusToGameId(String gameId) {
        if (gameId == null) return;
        List<HomeItem> snap = carousel.getItemsSnapshot();
        for (int i = 0; i < snap.size(); i++) {
            if (gameId.equals(snap.get(i).id)) {
                carousel.jumpToIndex(i);
                return;
            }
        }
    }

    private void applyGameArtworkUpdate(GameEntry game, ArtworkSlot slot) {
        if (game == null) return;
        if (slot == ArtworkSlot.CARD) {
            String cardKey = GameArtFetcher.cacheKeyFor(activity, game, ArtworkSlot.CARD);
            if (cardKey == null) {
                updateGameItemBitmaps(game.id, null);
                HomeItem sel = carousel.getSelectedItem();
                if (sel != null && game.id.equals(sel.id)) {
                    updateHeroAndBackdrop(sel, false);
                }
            } else {
                android.graphics.Bitmap cached = ImageArtCache.getCached(cardKey);
                if (cached != null) {
                    updateGameItemBitmaps(game.id, cached);
                    HomeItem sel = carousel.getSelectedItem();
                    if (sel != null && game.id.equals(sel.id)) {
                        updateHeroAndBackdrop(sel, false);
                    }
                } else {
                    updateGameItemBitmaps(game.id, null);
                    ArtPreloader.loadGameArt(activity, game, (g, k, bmp) -> {
                        if (g == null) return;
                        String currentKey = GameArtFetcher.cacheKeyFor(activity, g, ArtworkSlot.CARD);
                        if (!java.util.Objects.equals(currentKey, k)) return;
                        updateGameItemBitmaps(g.id, bmp);
                        HomeItem sel = carousel.getSelectedItem();
                        if (sel != null && g.id.equals(sel.id)) {
                            updateHeroAndBackdrop(sel, false);
                        }
                    });
                }
            }
        } else {
            HomeItem sel = carousel.getSelectedItem();
            if (sel != null && game.id.equals(sel.id)) {
                updateHeroAndBackdrop(sel, false);
            }
        }
    }

    private void updateGameItemBitmaps(String gameId, android.graphics.Bitmap bmp) {
        GameEntry g = findGameById(gameId);
        boolean pinned = g != null && GameArtFetcher.isPinnedCardKey(
                GameArtFetcher.cacheKeyFor(activity, g, ArtworkSlot.CARD));
        for (List<HomeItem> list : rowData.values()) {
            if (list == null) continue;
            for (HomeItem hi : list) {
                if (hi.kind == HomeItem.Kind.GAME && gameId.equals(hi.id)) {
                    hi.artworkBitmap = bmp;
                    hi.artworkCenterCrop = pinned;
                }
            }
        }
        carousel.notifyArtworkUpdated();
    }

    private HomeItem findTopNuvioContinueWatching() {
        List<HomeItem> watching = rowData.get(HomeRow.CONTINUE_WATCHING);
        if (watching == null || watching.isEmpty()) return null;
        for (HomeItem hi : watching) {
            if ("com.nuvio.tv".equals(hi.packageName)) return hi;
        }
        return watching.get(0);
    }

    private void updateBackdropArtwork(String artKey, android.graphics.Bitmap artBmp, int tintColor, float consoleTintBlend, boolean immediate) {
        BackdropParams params = BackdropParams.fromSettings(settingsStore, tintColor, consoleTintBlend);
        backdropHelper.update(artKey, artBmp, params, settingsStore.isBackdropEnabled(), immediate);
    }

    private void animateBackdropColor(int targetColor) {
        if (targetColor == currentBackdropColor) return;
        if (backdropAnimator != null) backdropAnimator.cancel();
        backdropAnimator = ValueAnimator.ofObject(new ArgbEvaluator(), currentBackdropColor, targetColor);
        backdropAnimator.setDuration(BACKDROP_FADE_MS);
        backdropAnimator.addUpdateListener(anim -> {
            currentBackdropColor = (int) anim.getAnimatedValue();
            backdropTint.setBackgroundColor(currentBackdropColor);
            glassLightSource.setFallbackColor(currentBackdropColor);
        });
        backdropAnimator.start();
    }

    private void launchItem(HomeItem item) {
        if (item == null) return;
        if (item.kind == HomeItem.Kind.ACTION && ACTION_SCAN_GAMES.equals(item.id)) {
            romScanOverlay.startScan();
            return;
        }
        if (item.kind == HomeItem.Kind.CONSOLE) {
            Intent intent = new Intent(activity, ConsoleLibraryActivity.class);
            intent.putExtra(ConsoleLibraryActivity.EXTRA_PLATFORM_ID, item.id);
            activity.startActivity(intent);
            return;
        }
        if (item.kind == HomeItem.Kind.GAME) {
            GameEntry game = findGameById(item.id);
            if (game != null) {
                LemuroidLauncher.launchGame(activity, game, gameStore);
                reloadGamesAndContinuePlaying();
            }
            return;
        }
        if (item.kind == HomeItem.Kind.MEDIA) {
            launchMediaItem(item);
            return;
        }
        if (item.kind != HomeItem.Kind.APP || item.packageName == null) return;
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

    private void launchMediaItem(HomeItem item) {
        if (item.intentUri != null && !item.intentUri.isEmpty()) {
            try {
                Intent deep = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
                deep.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(deep);
                return;
            } catch (Exception ignored) {
            }
        }
        if (item.packageName != null && !item.packageName.isEmpty()) {
            launchItem(new HomeItem(item.id, HomeItem.Kind.APP, item.title, item.subtitle, item.packageName, item.icon, item.backdropTintColor));
        }
    }

    private GameEntry findGameById(String id) {
        if (id == null) return null;
        for (GameEntry g : gameStore.getAllGames()) {
            if (id.equals(g.id)) return g;
        }
        return null;
    }

    private void updateClock() {
        headerClock.setText(clockFormat.format(new Date()));
    }
}
