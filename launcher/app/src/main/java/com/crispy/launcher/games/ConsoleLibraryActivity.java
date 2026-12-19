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
import com.crispy.launcher.home.GameContextMenuOverlay;
import com.crispy.launcher.home.HomeItem;
import com.crispy.launcher.home.TaperedCarouselView;
import com.crispy.launcher.media.ArtPreloader;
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

    private View backdropView;
    private ViewGroup mainContent;
    private ImageButton btnBack;
    private TextView filterAll;
    private TextView filterFavorites;
    private TextView filterRecent;
    private View btnAddFolderTop;
    private LinearLayout azIndexContainer;
    private View populatedContainer;
    private TaperedCarouselView carousel;
    private TextView heroTitle;
    private TextView heroSubtitle;
    private View emptyContainer;
    private View btnEmptyAddFolder;
    private FrameLayout overlayHost;

    private Typeface interRegular;
    private Typeface interBold;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private int colorTextMuted;
    private float dp;

    private FilterMode currentFilter = FilterMode.ALL;
    private List<GameEntry> displayedGames = new ArrayList<>();
    private final List<TextView> azLetterViews = new ArrayList<>();
    private RomScanner activeScanner;
    private GameContextMenuOverlay gameContextMenu;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_console_library);

        String platformId = getIntent().getStringExtra(EXTRA_PLATFORM_ID);
        platform = ConsolePlatform.fromId(platformId);
        if (platform == null) platform = ConsolePlatform.SNES;

        libraryStore = new GameLibraryStore(this);
        appPrefs = new AppPrefsStore(this);
        settingsStore = new SettingsPrefsStore(this);

        dp = getResources().getDisplayMetrics().density;
        interRegular = getResources().getFont(R.font.inter_regular);
        interBold = getResources().getFont(R.font.inter_bold);
        colorTextPrimary = getResources().getColor(R.color.crispy_color_text_primary, null);
        colorTextSecondary = getResources().getColor(R.color.crispy_color_text_secondary, null);
        colorTextMuted = getResources().getColor(R.color.crispy_color_text_muted, null);

        backdropView = findViewById(R.id.crispy_lib_backdrop);
        backdropHelper = new CrossfadeBackdropHelper(
                findViewById(R.id.crispy_lib_backdrop_back),
                findViewById(R.id.crispy_lib_backdrop_front));
        mainContent = findViewById(R.id.crispy_lib_content);
        btnBack = findViewById(R.id.crispy_lib_back);
        ImageView consoleIcon = findViewById(R.id.crispy_lib_console_icon);
        TextView consoleName = findViewById(R.id.crispy_lib_console_name);
        filterAll = findViewById(R.id.crispy_filter_all);
        filterFavorites = findViewById(R.id.crispy_filter_favorites);
        filterRecent = findViewById(R.id.crispy_filter_recent);
        btnAddFolderTop = findViewById(R.id.crispy_lib_add_folder_top);
        azIndexContainer = findViewById(R.id.crispy_lib_az_index);
        populatedContainer = findViewById(R.id.crispy_lib_populated);
        carousel = findViewById(R.id.crispy_lib_carousel);
        heroTitle = findViewById(R.id.crispy_lib_hero_title);
        heroSubtitle = findViewById(R.id.crispy_lib_hero_subtitle);
        emptyContainer = findViewById(R.id.crispy_lib_empty);
        btnEmptyAddFolder = findViewById(R.id.crispy_lib_empty_add_btn);
        overlayHost = findViewById(R.id.crispy_lib_overlay);

        backdropView.setBackgroundColor(platform.backdropTint);
        float surfaceFraction = settingsStore.isFrostedGlassEnabled()
                ? (0.25f + 0.75f * (settingsStore.getSurfaceOpacity() / 100f))
                : 1f;
        carousel.setSurfaceOpacityFraction(surfaceFraction);
        consoleIcon.setImageResource(platform.iconRes);
        consoleName.setText(platform.displayName);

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
                carousel.requestFocus();
            }
        });

        wireHeaderControls();
        wireCarousel();
        refreshLibrary(true);

        if (getIntent().getBooleanExtra(EXTRA_AUTO_ADD_FOLDER, false)) {
            overlayHost.post(this::startAddGameFolderFlow);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (overlayHost.getVisibility() != View.VISIBLE) {
            refreshLibrary(false);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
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
    }

    private void styleFilterTab(TextView tab, boolean selected) {
        tab.setSelected(selected);
        tab.setTypeface(selected ? interBold : interRegular);
        tab.setTextColor(selected ? colorTextPrimary : colorTextSecondary);
    }

    private void refreshLibrary(boolean requestInitialFocus) {
        updateFilterTabVisuals();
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

        if (allForConsole.isEmpty()) {
            populatedContainer.setVisibility(View.GONE);
            azIndexContainer.setVisibility(View.GONE);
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
            String subtitle = platform.displayName + " \u00B7 " + g.fileName;
            String artKey = GameArtFetcher.primaryKeyFor(g);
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
        String emptyFilterHint = currentFilter == FilterMode.FAVORITES
                ? "No favorite " + platform.shortLabel + " games yet"
                : "No recently played " + platform.shortLabel + " games yet";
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
        if (letters.isEmpty() || currentFilter == FilterMode.RECENT) {
            azIndexContainer.setVisibility(View.GONE);
            return;
        }
        azIndexContainer.setVisibility(View.VISIBLE);

        for (int i = 0; i < letters.size(); i++) {
            final String letter = letters.get(i);
            TextView tv = new TextView(this);
            tv.setId(View.generateViewId());
            tv.setText(letter);
            tv.setTypeface(interRegular);
            tv.setTextSize(12f);
            tv.setTextColor(colorTextMuted);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, Math.round(3f * dp), 0, Math.round(3f * dp));
            tv.setBackgroundResource(R.drawable.crispy_row_tab_focus_bg);
            tv.setFocusable(true);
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
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            azLetterViews.add(tv);
        }

        for (int i = 0; i < azLetterViews.size(); i++) {
            TextView tv = azLetterViews.get(i);
            tv.setNextFocusUpId(azLetterViews.get(Math.max(0, i - 1)).getId());
            tv.setNextFocusDownId(azLetterViews.get(Math.min(azLetterViews.size() - 1, i + 1)).getId());
            tv.setNextFocusRightId(tv.getId());
        }
        btnAddFolderTop.setNextFocusDownId(azLetterViews.get(0).getId());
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
            tv.setTypeface(match ? interBold : interRegular);
            tv.setTextSize(match ? 14f : 11f);
            tv.setTextColor(match ? colorTextPrimary : colorTextMuted);
        }
    }

    private void updateHeroForItem(HomeItem item) {
        if (item == null) {
            heroTitle.setText(platform.displayName);
            heroSubtitle.setText(currentFilter == FilterMode.FAVORITES
                    ? "Hold OK on a game to add it to Favorites"
                    : "Launch a game to see it here");
            updateAzHighlight(null);
            return;
        }
        heroTitle.setText(item.title);
        heroSubtitle.setText(item.subtitle);
        updateAzHighlight(item);
        updateLibraryBackdrop(item);
        preloadWindowAround(carousel.getSelectedIndex());
    }

    private void preloadWindowAround(int centerIndex) {
        if (displayedGames.isEmpty()) return;
        ArtPreloader.preloadWindow(this, displayedGames, centerIndex, 8, (game, artKey, bmp) -> {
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
        int radius = settingsStore.getBackdropBlur().radius;
        float targetAlpha = Math.max(0.05f, Math.min(1f, settingsStore.getBackdropBrightness() / 100f));
        String key = item != null && item.artworkUri != null ? item.artworkUri : (item != null ? item.id : null);
        android.graphics.Bitmap bmp = item != null ? item.artworkBitmap : null;
        backdropHelper.update(key, bmp, radius, targetAlpha, settingsStore.isBackdropEnabled(), false);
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
            row.setBackgroundResource(R.drawable.crispy_menu_item_bg);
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
        cancelRow.setBackgroundResource(R.drawable.crispy_menu_item_bg);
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
        actionBtn.setBackgroundResource(R.drawable.crispy_button_bg);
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
        CrispyGlassSurface.applyPanel(panel, this, settingsStore, 16f);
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
