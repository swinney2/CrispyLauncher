package com.crispy.launcher.search;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.util.TypedValue;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppCatalog;
import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameLibraryStore;
import com.crispy.launcher.games.LemuroidLauncher;
import com.crispy.launcher.home.HomeItem;
import com.crispy.launcher.home.OneLightTokens;
import com.crispy.launcher.home.TaperedCarouselView;
import com.crispy.launcher.media.ArtPreloader;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Universal Search across installed Apps and scanned Games (Screen 08).
 * Uses Android TV's native IME/keyboard; never fakes voice search or unavailable provider indexing.
 */
public final class CrispySearchActivity extends Activity {

    private AppPrefsStore appPrefs;
    private GameLibraryStore gameStore;

    private final List<HomeItem> catalog = new ArrayList<>();
    private final Map<String, GameEntry> gamesById = new HashMap<>();
    private final Map<String, HomeItem> resultsById = new HashMap<>();
    private List<GameEntry> displayedGames = new ArrayList<>();
    private EditText searchInput;
    private TaperedCarouselView results;
    private TextView selectionTitle;
    private TextView selectionSubtitle;
    private boolean imeVisible;
    private int fullHeight;
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        appPrefs = new AppPrefsStore(this);
        gameStore = new GameLibraryStore(this);

        for (GameEntry game : gameStore.getAllGames()) {
            gamesById.put(game.id, game);
            catalog.add(new HomeItem(game.id, HomeItem.Kind.GAME, game.title, game.platform.displayName,
                    null, getDrawable(game.platform.iconRes), game.platform.backdropTint));
        }
        catalog.addAll(AppCatalog.loadVisibleApps(this, appPrefs));
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        buildUi();
        updateResults("");
        searchInput.post(searchInput::requestFocus);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundResource(R.color.crispy_color_bg);

        FrameLayout header = new FrameLayout(this);
        int headerEdge = Math.round(24f * dp);
        header.setPadding(headerEdge, 0, headerEdge, 0);
        int controlSize = Math.round(44f * dp);

        ImageButton back = new ImageButton(this);
        back.setId(View.generateViewId());
        back.setImageResource(R.drawable.ic_crispy_back);
        back.setBackgroundResource(R.drawable.crispy_header_button_bg);
        back.setContentDescription(getString(R.string.crispy_back));
        back.setOnClickListener(v -> finish());
        header.addView(back, new FrameLayout.LayoutParams(controlSize, controlSize,
                Gravity.START | Gravity.CENTER_VERTICAL));

        searchInput = new EditText(this);
        searchInput.setId(View.generateViewId());
        searchInput.setHint(R.string.crispy_search_hint);
        searchInput.setTextColor(getResources().getColor(R.color.crispy_color_text_primary, null));
        searchInput.setTypeface(getResources().getFont(R.font.asap_regular));
        searchInput.setTextSize(28f);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setGravity(Gravity.CENTER_VERTICAL);
        Drawable icon = getDrawable(R.drawable.ic_crispy_search);
        if (icon != null) {
            int iconSize = Math.round(26f * dp);
            icon.setBounds(0, 0, iconSize, iconSize);
            searchInput.setCompoundDrawablesRelative(icon, null, null, null);
            searchInput.setCompoundDrawablePadding(Math.round(16f * dp));
        }
        header.addView(searchInput, new FrameLayout.LayoutParams(-2, controlSize, Gravity.CENTER));
        root.addView(header, new LinearLayout.LayoutParams(-1, Math.round(98f * dp)));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        selectionTitle = new TextView(this);
        selectionTitle.setTextAppearance(R.style.TextAppearance_Crispy_HeroTitle);
        selectionTitle.setGravity(Gravity.CENTER);
        selectionTitle.setMaxLines(1);
        selectionTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        selectionTitle.setPadding(headerEdge, 0, headerEdge, 0);
        hero.addView(selectionTitle, new LinearLayout.LayoutParams(-1, -2));
        selectionSubtitle = new TextView(this);
        selectionSubtitle.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        selectionSubtitle.setAlpha(OneLightTokens.SUBTITLE_ALPHA);
        hero.addView(selectionSubtitle);
        root.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1f));

        results = new TaperedCarouselView(this);
        results.setId(View.generateViewId());
        results.setOneLightRail();
        LinearLayout.LayoutParams railParams = new LinearLayout.LayoutParams(-1, -2);
        railParams.bottomMargin = Math.round(35f * dp);
        root.addView(results, railParams);
        back.setNextFocusRightId(searchInput.getId());
        searchInput.setNextFocusLeftId(back.getId());
        searchInput.setNextFocusDownId(results.getId());
        results.setNextFocusUpId(searchInput.getId());
        results.setListener(new TaperedCarouselView.Listener() {
            @Override public void onFocusChangedItem(HomeItem item) { showSelection(item); }
            @Override public void onNavigateUp() { searchInput.requestFocus(); }
            @Override public void onActivateItem(HomeItem item) {
                GameEntry game = gamesById.get(item.id);
                if (game != null) LemuroidLauncher.launchGame(CrispySearchActivity.this, game, gameStore);
                else launchApp(item);
            }
            @Override public void onContextMenu(HomeItem item) {}
            @Override public void onReorderItem(int from, int to) {}
            @Override public void onReorderFinished() {}
        });

        searchInput.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
            if (!resultsById.isEmpty()) results.requestFocus();
            return true;
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateResults(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        Rect visibleFrame = new Rect();
        Runnable updateKeyboardLayout = () -> {
            int height = root.getHeight();
            if (height <= 0) return;
            fullHeight = Math.max(fullHeight, height);
            root.getWindowVisibleDisplayFrame(visibleFrame);
            WindowInsets insets = root.getRootWindowInsets();
            boolean keyboard = fullHeight - height > Math.round(80f * dp)
                    || height - visibleFrame.height() > Math.round(80f * dp)
                    || (Build.VERSION.SDK_INT >= 30 && insets != null
                    && insets.isVisible(WindowInsets.Type.ime()));
            if (imeVisible == keyboard) return;
            imeVisible = keyboard;
            root.removeView(hero);
            root.addView(hero, keyboard ? 2 : 1, new LinearLayout.LayoutParams(
                    -1, keyboard ? -2 : 0, keyboard ? 0f : 1f));
            selectionSubtitle.setVisibility(keyboard ? View.GONE : View.VISIBLE);
            selectionTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    root.getWidth() * (keyboard ? 0.019f : OneLightTokens.TITLE_SIZE_CQW / 100f));
            railParams.bottomMargin = keyboard ? 0 : Math.round(35f * dp);
            results.setLayoutParams(railParams);
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(updateKeyboardLayout::run);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.post(updateKeyboardLayout);
            return insets;
        });
        root.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) {
                selectionTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                        (right - left) * (imeVisible ? 0.019f : OneLightTokens.TITLE_SIZE_CQW / 100f));
            }
        });
        setContentView(root);
    }

    private void updateResults(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        HomeItem previous = results.getSelectedItem();
        int index = 0;
        List<HomeItem> matches = new ArrayList<>();
        displayedGames = new ArrayList<>();
        resultsById.clear();
        for (HomeItem item : catalog) {
            if (!item.title.toLowerCase(Locale.ROOT).contains(q)
                    && !(item.kind == HomeItem.Kind.GAME && item.subtitle.toLowerCase(Locale.ROOT).contains(q))) {
                continue;
            }
            if (previous != null && previous.id.equals(item.id)) index = matches.size();
            matches.add(item);
            resultsById.put(item.id, item);
            GameEntry game = gamesById.get(item.id);
            if (game != null) displayedGames.add(game);
        }
        results.setFocusable(!matches.isEmpty());
        results.setItems(matches, index, getString(R.string.crispy_search_hint));
    }

    private void showSelection(HomeItem item) {
        selectionTitle.setText(item == null ? "No matches" : item.title);
        selectionSubtitle.setText(item == null ? "" : item.subtitle);
        if (item == null) return;
        int center = Math.min(results.getSelectedIndex(), displayedGames.size() - 1);
        if (center < 0) return;
        ArtPreloader.preloadWindow(this, displayedGames, center, 3, (game, key, bitmap) -> {
            if (isDestroyed() || isFinishing()) return;
            HomeItem match = resultsById.get(game.id);
            if (match != null && bitmap != null && match.artworkBitmap != bitmap) {
                match.artworkBitmap = bitmap;
                results.notifyArtworkUpdated();
            }
        });
    }

    private void launchApp(HomeItem app) {
        if (app.packageName == null) return;
        PackageManager pm = getPackageManager();
        Intent launch = pm.getLeanbackLaunchIntentForPackage(app.packageName);
        if (launch == null) launch = pm.getLaunchIntentForPackage(app.packageName);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } else {
            Toast.makeText(this, "Could not open " + app.title, Toast.LENGTH_SHORT).show();
        }
    }
}
