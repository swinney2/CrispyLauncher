package com.crispy.launcher.games;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.home.CrispyGlassSurface;
import com.crispy.launcher.home.CrossfadeBackdropHelper;
import com.crispy.launcher.home.GameArtworkPickerOverlay;
import com.crispy.launcher.home.GameContextMenuOverlay;
import com.crispy.launcher.home.GlassLightSource;
import com.crispy.launcher.home.HomeItem;
import com.crispy.launcher.home.OneLightGlowDrawable;
import com.crispy.launcher.home.OneLightGlowLayerView;
import com.crispy.launcher.home.OneLightTokens;
import com.crispy.launcher.home.TaperedCarouselView;
import com.crispy.launcher.media.ArtPreloader;
import com.crispy.launcher.media.ArtworkSlot;
import com.crispy.launcher.media.BackdropOverlay;
import com.crispy.launcher.media.BackdropParams;
import com.crispy.launcher.media.SteamGridDbKeyStore;
import com.crispy.launcher.media.GameArtFetcher;
import com.crispy.launcher.media.ImageArtCache;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dedicated Console Library screen (Screens 06, 14, and 15):
 * - Platform header with Back, console icon/name, filter tabs (All / Favorites / Recently played), and Add game folder
 * - Single 5-card tapered game carousel + vertical A-Z jump index (only showing letters with matches)
 * - Purposeful Empty State (Screen 14) with system folder picker (SAF when supported, TV-native folder chooser fallback)
 * - Live truthful Import & Scanning modal (Screen 15) with Matched / Review / Skipped counts and safe Cancel
 */
public final class ConsoleLibraryActivity extends Activity {

    public static final String EXTRA_PLATFORM_ID = "crispy_platform_id";
    public static final String EXTRA_AUTO_ADD_FOLDER = "crispy_auto_add_folder";

    private static final int REQ_SAF_TREE = 401;
    private static final int REQ_STORAGE_PERM = 402;
    private static final int REQ_ALL_FILES_SETTINGS = 403;

    private enum FilterMode { ALL, FAVORITES, RECENT }

    private ConsolePlatform platform;
    private GameLibraryStore libraryStore;
    private AppPrefsStore appPrefs;
    private SettingsPrefsStore settingsStore;
    private CrossfadeBackdropHelper backdropHelper;
    private final GlassLightSource glassLightSource = new GlassLightSource();

    private ViewGroup mainContent;
    private ImageButton btnBack;
    private TextView filterAll;
    private TextView filterFavorites;
    private TextView filterRecent;
    private TextView toggleHacks;
    private static final String HIDE_HACKS = "hide_smw_hacks";
    private boolean hideHacks;
    private View btnAddFolderTop;
    private LinearLayout azIndexContainer;
    private View populatedContainer;
    private TaperedCarouselView carousel;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private View emptyContainer;
    private View btnEmptyAddFolder;
    private FrameLayout overlayHost;

    private Typeface asapRegular;
    private Typeface asapBold;
    private int colorTextPrimary;
    private float dp;

    private FilterMode currentFilter = FilterMode.ALL;
    private List<GameEntry> displayedGames = new ArrayList<>();
    private final List<TextView> azLetterViews = new ArrayList<>();
    private RomScanner activeScanner;
    private GameContextMenuOverlay gameContextMenu;
    private GameArtworkPickerOverlay artworkPicker;
    private String lastMenuGameId;
    private String activeBackdropGameId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SteamGridDbKeyStore.importPendingKeyIfPresent(this);
        setContentView(R.layout.activity_console_library);

        String platformId = getIntent().getStringExtra(EXTRA_PLATFORM_ID);
        platform = ConsolePlatform.fromId(platformId);
        if (platform == null) platform = ConsolePlatform.SNES;

        libraryStore = new GameLibraryStore(this);
        appPrefs = new AppPrefsStore(this);
        settingsStore = new SettingsPrefsStore(this);

        dp = getResources().getDisplayMetrics().density;
        asapRegular = getResources().getFont(R.font.asap_regular);
        asapBold = getResources().getFont(R.font.asap_bold);
        colorTextPrimary = getResources().getColor(R.color.crispy_color_text_primary, null);

        backdropHelper = new CrossfadeBackdropHelper(
                findViewById(R.id.crispy_lib_backdrop_back),
                findViewById(R.id.crispy_lib_backdrop_front),
                BackdropOverlay.Profile.LIBRARY);
        glassLightSource.updateSettings(settingsStore);
        mainContent = findViewById(R.id.crispy_lib_content);
        btnBack = findViewById(R.id.crispy_lib_back);
        ImageView consoleIcon = findViewById(R.id.crispy_lib_console_icon);
        TextView consoleName = findViewById(R.id.crispy_lib_console_name);
        filterAll = findViewById(R.id.crispy_filter_all);
        filterFavorites = findViewById(R.id.crispy_filter_favorites);
        filterRecent = findViewById(R.id.crispy_filter_recent);
        toggleHacks = findViewById(R.id.crispy_toggle_hacks);
        if (platform == ConsolePlatform.SNES) {
            hideHacks = getPreferences(MODE_PRIVATE).getBoolean(HIDE_HACKS, false);
            toggleHacks.setVisibility(View.VISIBLE);
            filterRecent.setText(R.string.crispy_recent_short);
            int pad = Math.round(9f * getResources().getDisplayMetrics().density);
            for (TextView tab : new TextView[]{filterAll, filterFavorites, filterRecent}) {
                tab.setPaddingRelative(pad, tab.getPaddingTop(), pad, tab.getPaddingBottom());
            }
        }
        btnAddFolderTop = findViewById(R.id.crispy_lib_add_folder_top);
        azIndexContainer = findViewById(R.id.crispy_lib_az_index);
        populatedContainer = findViewById(R.id.crispy_lib_populated);
        carousel = findViewById(R.id.crispy_lib_carousel);
        heroTitle = findViewById(R.id.crispy_lib_hero_title);
        heroSubtitle = findViewById(R.id.crispy_lib_hero_subtitle);
        emptyContainer = findViewById(R.id.crispy_lib_empty);
        btnEmptyAddFolder = findViewById(R.id.crispy_lib_empty_add_btn);
        overlayHost = findViewById(R.id.crispy_lib_overlay);

        carousel.setGlassLightSource(glassLightSource);
        carousel.setOneLightRail();
        OneLightGlowLayerView glow = findViewById(R.id.crispy_lib_glow);
        int color = platform.glowColor != 0 ? platform.glowColor : platform.backdropTint;
        for (View control : new View[]{btnBack, filterAll, filterFavorites, filterRecent,
                toggleHacks, btnAddFolderTop, btnEmptyAddFolder}) {
            control.setBackground(null);
            control.setOnFocusChangeListener((v, hasFocus) -> {
                float scale = hasFocus ? OneLightTokens.FOCUS_TEXT_SCALE : 1f;
                v.animate().scaleX(scale).scaleY(scale).setDuration(OneLightTokens.TEXT_FADE_MS / 2L).start();
                updateFilterTabVisuals();
                if (hasFocus) {
                    glow.focusOn(v, v == btnEmptyAddFolder
                            ? OneLightGlowDrawable.Preset.ACTION : OneLightGlowDrawable.Preset.SMALL, color);
                } else {
                    v.post(() -> {
                        View focused = mainContent.findFocus();
                        if (focused == null || focused == carousel || azIndexContainer.findFocus() != null) {
                            glow.returnToRow(color);
                        }
                    });
                }
            });
        }
        carousel.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus) glow.returnToRow(color);
        });
        heroTitle.setLetterSpacing(0f);
        heroSubtitle.setTextColor(colorTextPrimary);
        heroSubtitle.setAlpha(OneLightTokens.SUBTITLE_ALPHA);
        mainContent.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            if (width <= 0 || width == oldRight - oldLeft) return;
            int maxTitleSize = Math.max(2, Math.round(width * OneLightTokens.TITLE_SIZE_CQW / 100f));
            heroTitle.setAutoSizeTextTypeUniformWithConfiguration(maxTitleSize / 2, maxTitleSize,
                    1, TypedValue.COMPLEX_UNIT_PX);
        });
        ImageView emptyIcon = findViewById(R.id.crispy_lib_empty_icon);
        emptyIcon.setImageResource(platform.iconRes);
        consoleIcon.setImageResource(platform.iconRes);
        consoleName.setText(platform.displayName);

        artworkPicker = new GameArtworkPickerOverlay(this, overlayHost, mainContent, new GameArtworkPickerOverlay.Callback() {
            @Override
            public void onArtworkChanged(GameEntry game, ArtworkSlot slot) {
                applyArtworkUpdate(game, slot);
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

        gameContextMenu = new GameContextMenuOverlay(this, overlayHost, mainContent, new GameContextMenuOverlay.Callback() {
            @Override
            public void onStartGame(GameEntry game) {
                LemuroidLauncher.launchGame(ConsoleLibraryActivity.this, game, libraryStore);
            }

            @Override
            public void onViewDetails(GameEntry game) {
                Intent i = new Intent(ConsoleLibraryActivity.this, GameDetailsActivity.class);
                i.putExtra(GameDetailsActivity.EXTRA_GAME_ID, game.id);
                startActivity(i);
            }

            @Override
            public void onChangeArtwork(GameEntry game) {
                lastMenuGameId = game != null ? game.id : null;
                artworkPicker.show(game);
            }

            @Override
            public void onToggleFavorite(GameEntry game) {
                boolean nowFav = appPrefs.toggleFavoriteId(game.id);
                Toast.makeText(
                        ConsoleLibraryActivity.this,
                        nowFav ? game.title + " added to favorites" : game.title + " removed from favorites",
                        Toast.LENGTH_SHORT
                ).show();
                refreshLibrary(false);
            }

            @Override
            public void onDismissed() {
                restoreFocusToGameId(lastMenuGameId);
                carousel.requestFocus();
            }
        });

        gameContextMenu.setGlassLightSource(glassLightSource);
        artworkPicker.setGlassLightSource(glassLightSource);
        wireHeaderControls();
        wireCarousel();
        refreshLibrary(true);

        if (getIntent().getBooleanExtra(EXTRA_AUTO_ADD_FOLDER, false)) {
            overlayHost.post(this::startAddGameFolderFlow);
        }
    }

    private final Runnable catalogRefresh = this::refreshCatalog;

    private void refreshCatalog() {
        if (overlayHost.getVisibility() != View.VISIBLE) refreshLibrary(false);
    }

    @Override protected void onPause() {
        GameCatalog.remove(catalogRefresh);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        GameCatalog.observe(catalogRefresh);
        glassLightSource.updateSettings(settingsStore);
        if (overlayHost.getVisibility() != View.VISIBLE) {
            refreshLibrary(false);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (artworkPicker != null && artworkPicker.isShowing()) {
                artworkPicker.dismiss();
                return true;
            }
            if (gameContextMenu != null && gameContextMenu.isShowing()) {
                gameContextMenu.dismiss();
                return true;
            }
            if (overlayHost.getVisibility() == View.VISIBLE) {
                if (activeScanner != null) {
                    activeScanner.cancel();
                } else {
                    dismissOverlay();
                }
                return true;
            }
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void wireHeaderControls() {
        btnBack.setOnClickListener(v -> finish());
        btnAddFolderTop.setOnClickListener(v -> startAddGameFolderFlow());
        btnEmptyAddFolder.setOnClickListener(v -> startAddGameFolderFlow());

        filterAll.setOnClickListener(v -> setFilter(FilterMode.ALL));
        filterFavorites.setOnClickListener(v -> setFilter(FilterMode.FAVORITES));
        filterRecent.setOnClickListener(v -> setFilter(FilterMode.RECENT));

        // Explicit horizontal header D-pad links
        btnBack.setNextFocusRightId(filterAll.getId());
        filterAll.setNextFocusLeftId(btnBack.getId());
        filterAll.setNextFocusRightId(filterFavorites.getId());
        filterFavorites.setNextFocusLeftId(filterAll.getId());
        filterFavorites.setNextFocusRightId(filterRecent.getId());
        filterRecent.setNextFocusLeftId(filterFavorites.getId());
        filterRecent.setNextFocusRightId(btnAddFolderTop.getId());
        btnAddFolderTop.setNextFocusLeftId(filterRecent.getId());
        if (platform == ConsolePlatform.SNES) {
            filterRecent.setNextFocusRightId(toggleHacks.getId());
            toggleHacks.setNextFocusLeftId(filterRecent.getId());
            toggleHacks.setNextFocusRightId(btnAddFolderTop.getId());
            btnAddFolderTop.setNextFocusLeftId(toggleHacks.getId());
            toggleHacks.setOnClickListener(v -> {
                hideHacks = !hideHacks;
                getPreferences(MODE_PRIVATE).edit().putBoolean(HIDE_HACKS, hideHacks).apply();
                refreshLibrary(false);
            });
        }

        View.OnKeyListener downToContent = (v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusPrimaryContent();
                return true;
            }
            return false;
        };
        btnBack.setOnKeyListener(downToContent);
        filterAll.setOnKeyListener(downToContent);
        filterFavorites.setOnKeyListener(downToContent);
        filterRecent.setOnKeyListener(downToContent);
        toggleHacks.setOnKeyListener(downToContent);
        btnAddFolderTop.setOnKeyListener(downToContent);

        btnEmptyAddFolder.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                btnBack.requestFocus();
                return true;
            }
            return false;
        });
    }

    private void wireCarousel() {
        carousel.setListener(new TaperedCarouselView.Listener() {
            @Override
            public void onFocusChangedItem(HomeItem item) {
                updateHeroForItem(item);
            }

            @Override
            public void onActivateItem(HomeItem item) {
                GameEntry game = findDisplayedGameById(item != null ? item.id : null);
                if (game != null) {
                    LemuroidLauncher.launchGame(ConsoleLibraryActivity.this, game, libraryStore);
                }
            }

            @Override
            public void onContextMenu(HomeItem item) {
                GameEntry game = findDisplayedGameById(item != null ? item.id : null);
                if (game != null && gameContextMenu != null) {
                    lastMenuGameId = game.id;
                    gameContextMenu.show(game, appPrefs.isFavoriteId(game.id));
                }
            }

            @Override
            public void onReorderItem(int fromIndex, int toIndex) {}

            @Override
            public void onReorderFinished() {}

            @Override
            public void onNavigateUp() {
                if (currentFilter != FilterMode.RECENT) {
                    int prevIdx = GameLibraryStore.findPreviousLetterIndex(displayedGames, carousel.getSelectedIndex());
                    if (prevIdx >= 0) {
                        carousel.jumpToIndex(prevIdx);
                        return;
                    }
                }
                focusActiveFilterTab();
            }

            @Override
            public void onNavigateDown() {
                if (currentFilter != FilterMode.RECENT) {
                    int nextIdx = GameLibraryStore.findNextLetterIndex(displayedGames, carousel.getSelectedIndex());
                    if (nextIdx >= 0) {
                        carousel.jumpToIndex(nextIdx);
                    }
                }
            }
        });
    }

    private void setFilter(FilterMode mode) {
        if (currentFilter == mode) return;
        currentFilter = mode;
        refreshLibrary(false);
    }

    private void updateFilterTabVisuals() {
        styleFilterTab(filterAll, currentFilter == FilterMode.ALL);
        styleFilterTab(filterFavorites, currentFilter == FilterMode.FAVORITES);
        styleFilterTab(filterRecent, currentFilter == FilterMode.RECENT);
        styleFilterTab(toggleHacks, false);
    }

    private void styleFilterTab(TextView tab, boolean selected) {
        tab.setSelected(selected);
        tab.setTypeface(selected || tab.hasFocus() ? asapBold : asapRegular);
        tab.setTextColor(colorTextPrimary);
        tab.setAlpha(selected || tab.hasFocus() ? 1f : OneLightTokens.QUIET_ALPHA);
    }

    private void refreshLibrary(boolean requestInitialFocus) {
        updateFilterTabVisuals();
        toggleHacks.setText(hideHacks ? R.string.crispy_show_hacks : R.string.crispy_hide_hacks);
        List<GameEntry> allForConsole = libraryStore.getGamesForPlatform(platform);
        displayedGames = new ArrayList<>();

        if (currentFilter == FilterMode.ALL) {
            displayedGames.addAll(allForConsole);
        } else if (currentFilter == FilterMode.FAVORITES) {
            for (GameEntry g : allForConsole) {
                if (appPrefs.isFavoriteId(g.id)) {
                    displayedGames.add(g);
                }
            }
        } else if (currentFilter == FilterMode.RECENT) {
            for (GameEntry g : allForConsole) {
                if (g.lastPlayedMs > 0L) displayedGames.add(g);
            }
            displayedGames.sort((a, b) -> Long.compare(b.lastPlayedMs, a.lastPlayedMs));
        }

        if (hideHacks) displayedGames.removeIf(SnesMetadata::isMarioWorldHack);

        if (allForConsole.isEmpty()) {
            populatedContainer.setVisibility(View.GONE);
            buildAzIndex();
            emptyContainer.setVisibility(View.VISIBLE);
            if (requestInitialFocus) {
                btnEmptyAddFolder.post(btnEmptyAddFolder::requestFocus);
            }
            return;
        }

        emptyContainer.setVisibility(View.GONE);
        populatedContainer.setVisibility(View.VISIBLE);

        List<HomeItem> items = new ArrayList<>(displayedGames.size());
        Drawable consoleDrawable = getDrawable(platform.iconRes);
        for (GameEntry g : displayedGames) {
            Drawable iconCopy = (consoleDrawable != null && consoleDrawable.getConstantState() != null)
                    ? consoleDrawable.getConstantState().newDrawable(getResources()).mutate()
                    : consoleDrawable;
            GameMetadata info = GameCatalog.find(g);
            String subtitle = info == null || info.summary().isEmpty() ? platform.displayName : info.summary();
            if (info != null && !info.summary().isEmpty() && g.lastPlayedMs == 0) subtitle += " \u00B7 " + platform.displayName;
            if (g.lastPlayedMs > 0) {
                subtitle += " \u00B7 " + RelativeTime.formatLastPlayed(g.lastPlayedMs, System.currentTimeMillis());
            }
            String artKey = GameArtFetcher.cacheKeyFor(this, g, ArtworkSlot.CARD);
            android.graphics.Bitmap cachedArt = ImageArtCache.getCached(artKey);
            items.add(new HomeItem(
                    g.id,
                    HomeItem.Kind.GAME,
                    g.title,
                    subtitle,
                    null,
                    iconCopy,
                    platform.backdropTint,
                    artKey,
                    cachedArt,
                    false,
                    -1f,
                    null
            ));
        }

        int prevIdx = carousel.getSelectedIndex();
        int idx = items.isEmpty() ? 0 : Math.min(prevIdx, items.size() - 1);
        HomeItem previous = carousel.getSelectedItem();
        if (previous != null) {
            for (int i = 0; i < items.size(); i++) {
                if (previous.id.equals(items.get(i).id)) {
                    idx = i;
                    break;
                }
            }
        }
        String emptyFilterHint = currentFilter == FilterMode.FAVORITES
                ? "No favorite " + platform.shortLabel + " games yet"
                : "No recently played " + platform.shortLabel + " games yet";
        if (hideHacks && currentFilter == FilterMode.ALL) emptyFilterHint = "All games are hidden";
        carousel.setItems(items, idx, emptyFilterHint);
        preloadWindowAround(idx);
        buildAzIndex();

        if (requestInitialFocus) {
            carousel.post(carousel::requestFocus);
        }
    }

    private void buildAzIndex() {
        azIndexContainer.removeAllViews();
        azLetterViews.clear();
        List<String> letters = GameLibraryStore.availableIndexLetters(displayedGames);
        azIndexContainer.setVisibility(View.VISIBLE);
        List<TextView> enabled = new ArrayList<>();
        for (char initial : "#ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray()) {
            final String letter = String.valueOf(initial);
            boolean available = letters.contains(letter);
            TextView tv = new TextView(this);
            tv.setId(View.generateViewId());
            tv.setText(letter);
            tv.setTypeface(asapRegular);
            tv.setTextSize(12f);
            tv.setIncludeFontPadding(false);
            tv.setTextColor(colorTextPrimary);
            tv.setGravity(Gravity.CENTER);
            tv.setAlpha(available ? 0.65f : 0.20f);
            tv.setBackgroundResource(R.drawable.crispy_row_tab_focus_bg);
            tv.setFocusable(available);
            tv.setEnabled(available);
            if (available) enabled.add(tv);
            tv.setTag(letter);
            tv.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    jumpCarouselToLetter(letter);
                }
            });
            tv.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    carousel.requestFocus();
                    return true;
                }
                return false;
            });
            azIndexContainer.addView(tv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            azLetterViews.add(tv);
        }

        for (int i = 0; i < enabled.size(); i++) {
            TextView tv = enabled.get(i);
            tv.setNextFocusUpId(i == 0 ? btnAddFolderTop.getId() : enabled.get(i - 1).getId());
            tv.setNextFocusDownId(enabled.get(Math.min(enabled.size() - 1, i + 1)).getId());
            tv.setNextFocusRightId(tv.getId());
        }
        btnAddFolderTop.setNextFocusDownId(enabled.isEmpty() ? View.NO_ID : enabled.get(0).getId());
        btnAddFolderTop.setOnKeyListener(enabled.isEmpty() ? (v, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_DOWN || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            focusPrimaryContent();
            return true;
        } : null);
        updateAzHighlight(carousel.getSelectedItem());
    }

    private void jumpCarouselToLetter(String letter) {
        for (int i = 0; i < displayedGames.size(); i++) {
            if (letter.equals(GameLibraryStore.indexLetterFor(displayedGames.get(i).title))) {
                carousel.jumpToIndex(i);
                break;
            }
        }
    }

    private void updateAzHighlight(HomeItem item) {
        String activeLetter = item != null ? GameLibraryStore.indexLetterFor(item.title) : "";
        for (TextView tv : azLetterViews) {
            boolean match = activeLetter.equals(tv.getTag());
            tv.setTypeface(match ? asapBold : asapRegular);
            tv.setTextSize(match ? 14f : 12f);
            tv.setAlpha(match ? 1f : tv.isEnabled() ? 0.65f : 0.20f);
        }
    }

    private void updateHeroForItem(HomeItem item) {
        if (item == null) {
            heroTitle.setText(platform.displayName);
            updateLibraryBackdrop(null);
            heroSubtitle.setText(hideHacks ? "Select Show hacks to include Super Mario World hacks"
                    : currentFilter == FilterMode.FAVORITES
                    ? "Hold OK on a game to add it to Favorites"
                    : "Launch a game to see it here");
            updateAzHighlight(null);
            return;
        }
        heroTitle.setText(appPrefs.isFavoriteId(item.id) ? item.title + "  \u2606" : item.title);
        heroSubtitle.setText(item.subtitle);
        updateAzHighlight(item);
        updateLibraryBackdrop(item);
        preloadWindowAround(carousel.getSelectedIndex());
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

    private void applyArtworkUpdate(GameEntry game, ArtworkSlot slot) {
        if (game == null) return;
        if (slot == ArtworkSlot.CARD) {
            String cardKey = GameArtFetcher.cacheKeyFor(this, game, ArtworkSlot.CARD);
            if (cardKey == null) {
                setItemBitmap(game.id, null);
                HomeItem sel = carousel.getSelectedItem();
                if (sel != null && game.id.equals(sel.id)) {
                    updateLibraryBackdrop(sel);
                }
            } else {
                android.graphics.Bitmap cached = ImageArtCache.getCached(cardKey);
                if (cached != null) {
                    setItemBitmap(game.id, cached);
                    HomeItem sel = carousel.getSelectedItem();
                    if (sel != null && game.id.equals(sel.id)) {
                        updateLibraryBackdrop(sel);
                    }
                } else {
                    setItemBitmap(game.id, null);
                    ArtPreloader.loadGameArt(this, game, (g, k, bmp) -> {
                        if (isFinishing() || isDestroyed() || g == null) return;
                        String currentKey = GameArtFetcher.cacheKeyFor(this, g, ArtworkSlot.CARD);
                        if (!java.util.Objects.equals(currentKey, k)) return;
                        setItemBitmap(g.id, bmp);
                        HomeItem sel = carousel.getSelectedItem();
                        if (sel != null && g.id.equals(sel.id)) {
                            updateLibraryBackdrop(sel);
                        }
                    });
                }
            }
        } else {
            HomeItem sel = carousel.getSelectedItem();
            if (sel != null && game.id.equals(sel.id)) {
                updateLibraryBackdrop(sel);
            }
        }
    }

    private void setItemBitmap(String gameId, android.graphics.Bitmap bmp) {
        GameEntry g = findDisplayedGameById(gameId);
        boolean pinned = g != null && GameArtFetcher.isPinnedCardKey(
                GameArtFetcher.cacheKeyFor(this, g, ArtworkSlot.CARD));
        List<HomeItem> snap = carousel.getItemsSnapshot();
        for (HomeItem hi : snap) {
            if (gameId.equals(hi.id)) {
                hi.artworkBitmap = bmp;
                hi.artworkCenterCrop = pinned;
                carousel.notifyArtworkUpdated();
                break;
            }
        }
    }

    private void preloadWindowAround(int centerIndex) {
        if (displayedGames.isEmpty()) return;
        ArtPreloader.preloadWindow(this, displayedGames, centerIndex, 8, (game, artKey, bmp) -> {
            if (isFinishing() || isDestroyed() || game == null) return;
            String currentCardKey = GameArtFetcher.cacheKeyFor(this, game, ArtworkSlot.CARD);
            if (!java.util.Objects.equals(currentCardKey, artKey)) return;
            List<HomeItem> snap = carousel.getItemsSnapshot();
            for (HomeItem hi : snap) {
                if (game.id.equals(hi.id)) {
                    hi.artworkBitmap = bmp;
                    carousel.notifyArtworkUpdated();
                    if (carousel.getSelectedItem() == hi) {
                        updateLibraryBackdrop(hi);
                    }
                    break;
                }
            }
        });
    }

    private void updateLibraryBackdrop(HomeItem item) {
        if (backdropHelper == null) return;
        BackdropParams params = BackdropParams.fromSettings(settingsStore, platform.backdropTint, 0f);
        if (item == null || !settingsStore.isBackdropEnabled()) {
            activeBackdropGameId = null;
            backdropHelper.update(null, null, params, false);
            return;
        }
        GameEntry game = findDisplayedGameById(item.id);
        if (game == null) {
            activeBackdropGameId = null;
            backdropHelper.update(null, null, params, false);
            return;
        }
        activeBackdropGameId = game.id;
        String bgKey = GameArtFetcher.cacheKeyFor(this, game, ArtworkSlot.BACKDROP);
        if (bgKey == null) {
            backdropHelper.update(null, null, params, false);
            return;
        }
        android.graphics.Bitmap cached = ImageArtCache.getCached(bgKey);
        if (cached != null && !cached.isRecycled()) {
            backdropHelper.update(bgKey, cached, params, false);
            return;
        }
        backdropHelper.update(null, null, params, false);
        final String requestedGameId = game.id;
        final String requestedKey = bgKey;
        ArtPreloader.loadGameBackdrop(this, game, (g, k, bmp) -> {
            if (isFinishing() || isDestroyed() || g == null) return;
            if (!requestedGameId.equals(activeBackdropGameId)) return;
            String currentKey = GameArtFetcher.cacheKeyFor(this, g, ArtworkSlot.BACKDROP);
            if (!java.util.Objects.equals(requestedKey, currentKey) || !java.util.Objects.equals(k, currentKey)) {
                return;
            }
            if (bmp == null || bmp.isRecycled() || k == null) {
                backdropHelper.update(null, null, params, false);
            } else {
                backdropHelper.update(k, bmp, params, false);
            }
        });
    }

    private GameEntry findDisplayedGameById(String id) {
        if (id == null) return null;
        for (GameEntry g : displayedGames) {
            if (id.equals(g.id)) return g;
        }
        return null;
    }

    private void focusPrimaryContent() {
        if (emptyContainer.getVisibility() == View.VISIBLE) {
            btnEmptyAddFolder.requestFocus();
        } else {
            carousel.requestFocus();
        }
    }

    private void focusActiveFilterTab() {
        if (currentFilter == FilterMode.FAVORITES) filterFavorites.requestFocus();
        else if (currentFilter == FilterMode.RECENT) filterRecent.requestFocus();
        else filterAll.requestFocus();
    }

    // ---- Folder Picker & Storage Access ----------------------------------------------------------

    private void startAddGameFolderFlow() {
        // If we already have storage access, scan internal ROMs + any mounted USB drives immediately.
        if (hasStorageReadAccess()) {
            List<File> roots = RomStorageDiscovery.discoverScanRoots(this);
            if (!roots.isEmpty()) {
                startMultiDirectoryScan(roots);
                return;
            }
        }

        if (hasRealSafFolderPicker()) {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQ_SAF_TREE);
            return;
        }

        // Google TV (including onn 4K Pro) ships Stubs$DocumentsStub instead of DocumentsUI.
        // Request authorized storage access first, then scan or present our D-pad folder chooser.
        if (!hasStorageReadAccess()) {
            requestStorageAccess();
            return;
        }
        showTvFolderChooserOverlay();
    }

    private void startMultiDirectoryScan(List<File> roots) {
        String label = RomStorageDiscovery.describeScanRoots(roots);
        ScanUi ui = showScanModal(label);
        activeScanner = new RomScanner();
        activeScanner.scanFolders(this, roots, libraryStore, new RomScanner.Listener() {
            @Override
            public void onProgress(RomScanner.Progress p) {
                ui.update(p);
            }

            @Override
            public void onFinished(RomScanner.Progress finalP, List<GameEntry> matched, boolean cancelled) {
                activeScanner = null;
                if (matched != null && !matched.isEmpty()) {
                    ArtPreloader.warmLibraryInBackground(ConsoleLibraryActivity.this, matched);
                }
                ui.finish(finalP, cancelled);
            }
        });
    }

    private boolean hasRealSafFolderPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        ResolveInfo info = getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
        if (info == null || info.activityInfo == null) return false;
        String pkg = info.activityInfo.packageName;
        String cls = info.activityInfo.name;
        return pkg != null && !pkg.contains("frameworkpackagestubs") && (cls == null || !cls.contains("Stub"));
    }

    private boolean hasStorageReadAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, REQ_ALL_FILES_SETTINGS);
                Toast.makeText(this, "Allow file access for CrispyLauncher, then press Back", Toast.LENGTH_LONG).show();
                return;
            } catch (RuntimeException ignored) {
            }
        }
        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE_PERM);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SAF_TREE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            startSafScan(treeUri);
        } else if (requestCode == REQ_ALL_FILES_SETTINGS) {
            if (hasStorageReadAccess()) {
                showTvFolderChooserOverlay();
            } else {
                Toast.makeText(this, "Storage access is required to scan a ROM folder", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showTvFolderChooserOverlay();
            } else {
                Toast.makeText(this, "Storage access was denied; cannot scan ROM folders", Toast.LENGTH_LONG).show();
            }
        }
    }

    /** D-pad-native folder chooser shown on Google TV devices where DocumentsUI is stubbed. */
    private void showTvFolderChooserOverlay() {
        List<File> candidates = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null && ext.exists()) {
            File roms = new File(ext, "ROMs");
            if (roms.exists() && roms.isDirectory()) candidates.add(roms);
            File romsLower = new File(ext, "Roms");
            if (romsLower.exists() && romsLower.isDirectory() && !romsLower.equals(roms)) candidates.add(romsLower);
            File downloads = new File(ext, "Download");
            if (downloads.exists() && downloads.isDirectory()) candidates.add(downloads);
            candidates.add(ext);
        }

        LinearLayout panel = buildModalPanel(420);
        TextView heading = new TextView(this);
        heading.setText(R.string.crispy_choose_rom_folder);
        heading.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        panel.addView(heading);

        TextView sub = new TextView(this);
        sub.setText(R.string.crispy_choose_rom_folder_sub);
        sub.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(6f * dp);
        slp.bottomMargin = Math.round(14f * dp);
        panel.addView(sub, slp);

        List<View> rows = new ArrayList<>();
        for (File dir : candidates) {
            TextView row = new TextView(this);
            row.setId(View.generateViewId());
            row.setText(dir.getAbsolutePath().replace("/storage/emulated/0", "Internal storage"));
            row.setTextAppearance(R.style.TextAppearance_Crispy_Body);
            CrispyGlassSurface.applyMenuRow(row, this, settingsStore, glassLightSource);
            row.setPadding(Math.round(14f * dp), Math.round(10f * dp), Math.round(14f * dp), Math.round(10f * dp));
            row.setFocusable(true);
            row.setOnClickListener(v -> startDirectoryScan(dir));
            panel.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            rows.add(row);
        }

        TextView cancelRow = new TextView(this);
        cancelRow.setId(View.generateViewId());
        cancelRow.setText(R.string.crispy_cancel);
        cancelRow.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        CrispyGlassSurface.applyMenuRow(cancelRow, this, settingsStore, glassLightSource);
        cancelRow.setPadding(Math.round(14f * dp), Math.round(10f * dp), Math.round(14f * dp), Math.round(10f * dp));
        cancelRow.setFocusable(true);
        cancelRow.setOnClickListener(v -> dismissOverlay());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = Math.round(8f * dp);
        panel.addView(cancelRow, clp);
        rows.add(cancelRow);

        trapVerticalFocus(rows);
        showOverlay(panel, rows.get(0));
    }

    // ---- Scanning Modal (Screen 15) --------------------------------------------------------------

    private void startDirectoryScan(File dir) {
        String label = dir.getAbsolutePath().replace("/storage/emulated/0/", "");
        ScanUi ui = showScanModal(label);
        activeScanner = new RomScanner();
        activeScanner.scanFolder(this, dir, libraryStore, new RomScanner.Listener() {
            @Override
            public void onProgress(RomScanner.Progress p) {
                ui.update(p);
            }

            @Override
            public void onFinished(RomScanner.Progress finalP, List<GameEntry> matched, boolean cancelled) {
                activeScanner = null;
                if (matched != null && !matched.isEmpty()) {
                    ArtPreloader.warmLibraryInBackground(ConsoleLibraryActivity.this, matched);
                }
                ui.finish(finalP, cancelled);
            }
        });
    }

    private void startSafScan(Uri treeUri) {
        ScanUi ui = showScanModal(treeUri.getLastPathSegment());
        activeScanner = new RomScanner();
        activeScanner.scanSafTree(this, treeUri, libraryStore, new RomScanner.Listener() {
            @Override
            public void onProgress(RomScanner.Progress p) {
                ui.update(p);
            }

            @Override
            public void onFinished(RomScanner.Progress finalP, List<GameEntry> matched, boolean cancelled) {
                activeScanner = null;
                if (matched != null && !matched.isEmpty()) {
                    ArtPreloader.warmLibraryInBackground(ConsoleLibraryActivity.this, matched);
                }
                ui.finish(finalP, cancelled);
            }
        });
    }

    private ScanUi showScanModal(String folderLabel) {
        LinearLayout panel = buildModalPanel(480);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(platform.iconRes);
        panel.addView(icon, new LinearLayout.LayoutParams(Math.round(44f * dp), Math.round(44f * dp)));

        TextView title = new TextView(this);
        title.setText(R.string.crispy_scanning_games);
        title.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Math.round(10f * dp);
        panel.addView(title, tlp);

        TextView folder = new TextView(this);
        folder.setText(folderLabel != null ? folderLabel : "");
        folder.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        panel.addView(folder);

        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(8f * dp));
        blp.topMargin = Math.round(18f * dp);
        panel.addView(bar, blp);

        TextView progressText = new TextView(this);
        progressText.setText(R.string.crispy_preparing_scan);
        progressText.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Math.round(8f * dp);
        panel.addView(progressText, plp);

        TextView countsText = new TextView(this);
        countsText.setText("0 matched  \u00B7  0 need review  \u00B7  0 skipped");
        countsText.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        countsText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.topMargin = Math.round(16f * dp);
        panel.addView(countsText, ctlp);

        TextView actionBtn = new TextView(this);
        actionBtn.setId(View.generateViewId());
        actionBtn.setText(R.string.crispy_cancel_scan);
        actionBtn.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        CrispyGlassSurface.applyButton(actionBtn, this, settingsStore, glassLightSource);
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setPadding(Math.round(24f * dp), Math.round(10f * dp), Math.round(24f * dp), Math.round(10f * dp));
        actionBtn.setFocusable(true);
        actionBtn.setNextFocusLeftId(actionBtn.getId());
        actionBtn.setNextFocusRightId(actionBtn.getId());
        actionBtn.setNextFocusUpId(actionBtn.getId());
        actionBtn.setNextFocusDownId(actionBtn.getId());
        actionBtn.setOnClickListener(v -> {
            if (activeScanner != null) {
                activeScanner.cancel();
            } else {
                dismissOverlay();
                refreshLibrary(true);
            }
        });
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.topMargin = Math.round(20f * dp);
        panel.addView(actionBtn, ablp);

        showOverlay(panel, actionBtn);
        return new ScanUi(title, bar, progressText, countsText, actionBtn);
    }

    private final class ScanUi {
        final TextView title;
        final ProgressBar bar;
        final TextView progressText;
        final TextView countsText;
        final TextView actionBtn;

        ScanUi(TextView title, ProgressBar bar, TextView progressText, TextView countsText, TextView actionBtn) {
            this.title = title;
            this.bar = bar;
            this.progressText = progressText;
            this.countsText = countsText;
            this.actionBtn = actionBtn;
        }

        void update(RomScanner.Progress p) {
            if (p.totalFiles > 0) {
                bar.setIndeterminate(false);
                bar.setMax(p.totalFiles);
                bar.setProgress(p.scannedFiles);
                int pct = Math.round(100f * p.scannedFiles / p.totalFiles);
                progressText.setText(String.format(Locale.US, "%d of %d files scanned (%d%%)", p.scannedFiles, p.totalFiles, pct));
            }
            countsText.setText(String.format(Locale.US, "%d matched  \u00B7  %d need review  \u00B7  %d skipped",
                    p.matchedCount, p.reviewCount, p.skippedCount));
        }

        void finish(RomScanner.Progress p, boolean cancelled) {
            update(p);
            title.setText(cancelled ? R.string.crispy_scan_cancelled : R.string.crispy_scan_complete);
            if (p.totalFiles == 0) {
                bar.setIndeterminate(false);
                bar.setMax(1);
                bar.setProgress(1);
                progressText.setText("No files found in this folder");
            }
            actionBtn.setText(R.string.crispy_done);
            actionBtn.requestFocus();
        }
    }

    private LinearLayout buildModalPanel(int widthDp) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(panel, this, settingsStore, glassLightSource);
        int pad = Math.round(22f * dp);
        panel.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.round(widthDp * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        panel.setLayoutParams(lp);
        return panel;
    }

    private void showOverlay(View panel, View initialFocus) {
        overlayHost.removeAllViews();
        overlayHost.addView(panel);
        overlayHost.setVisibility(View.VISIBLE);
        mainContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (initialFocus != null) {
            initialFocus.post(initialFocus::requestFocus);
        }
    }

    private void dismissOverlay() {
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        mainContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        focusPrimaryContent();
    }

    private void trapVerticalFocus(List<View> rows) {
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            row.setNextFocusUpId(rows.get(Math.max(0, i - 1)).getId());
            row.setNextFocusDownId(rows.get(Math.min(rows.size() - 1, i + 1)).getId());
            row.setNextFocusLeftId(row.getId());
            row.setNextFocusRightId(row.getId());
        }
    }
}
