package com.crispy.launcher.games;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.home.CrispyGlassSurface;
import com.crispy.launcher.home.OneLightTokens;
import com.crispy.launcher.media.ArtPreloader;
import com.crispy.launcher.media.BackdropBlurRenderer;
import com.crispy.launcher.media.BackdropOverlay;
import com.crispy.launcher.media.BackdropParams;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

/**
 * Game Details screen (Screen 09):
 * - Artwork/console card, title, truthful ROM metadata & last-played status
 * - Single canonical Favorite toggle (never two independent stars)
 * - Resume is omitted because Lemuroid save states are private and unverified (never faked)
 * - Back returns to prior selection cleanly
 */
public final class GameDetailsActivity extends Activity {

    public static final String EXTRA_GAME_ID = "crispy_game_id";

    private GameLibraryStore gameStore;
    private AppPrefsStore appPrefs;
    private GameEntry game;

    private ImageView favIcon;
    private TextView favLabel;
    private TextView lastPlayedView;
    private com.crispy.launcher.home.CrossfadeBackdropHelper backdropHelper;
    private ImageView artPhoto;
    private ImageView artView;
    private SettingsPrefsStore settingsStore;
    private final com.crispy.launcher.home.GlassLightSource glassLightSource =
            new com.crispy.launcher.home.GlassLightSource();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game_details);

        gameStore = new GameLibraryStore(this);
        appPrefs = new AppPrefsStore(this);

        String gameId = getIntent().getStringExtra(EXTRA_GAME_ID);
        game = findGame(gameId);
        if (game == null) {
            finish();
            return;
        }

        backdropHelper = new com.crispy.launcher.home.CrossfadeBackdropHelper(
                findViewById(R.id.crispy_details_backdrop_back),
                findViewById(R.id.crispy_details_backdrop_front),
                BackdropOverlay.Profile.DETAILS);
        View artFrame = findViewById(R.id.crispy_details_art_frame);
        artPhoto = findViewById(R.id.crispy_details_art_photo);
        settingsStore = new SettingsPrefsStore(this);
        glassLightSource.updateSettings(settingsStore);
        CrispyGlassSurface.applyCardFrame(artFrame, this, settingsStore, glassLightSource);
        final float cardRadiusPx = getResources().getDimension(R.dimen.crispy_radius_card);
        artPhoto.setClipToOutline(true);
        artPhoto.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cardRadiusPx);
            }
        });

        ImageButton btnBack = findViewById(R.id.crispy_details_back);
        TextView platformView = findViewById(R.id.crispy_details_platform);
        artView = findViewById(R.id.crispy_details_art);
        TextView titleView = findViewById(R.id.crispy_details_title);
        lastPlayedView = findViewById(R.id.crispy_details_last_played);
        View content = findViewById(R.id.crispy_details_content);
        View metadata = findViewById(R.id.crispy_details_metadata);
        View actions = findViewById(R.id.crispy_details_actions);
        content.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = bottom - top;
            if (width == oldRight - oldLeft && height == oldBottom - oldTop) return;
            int artWidth = Math.round(width * 0.196f * OneLightTokens.DETAILS_ART_SIZE);
            int artHeight = Math.min(Math.round(artWidth * 6.07f / 9.8f), Math.round(height * 0.45f));
            positionPanel(artFrame, artWidth, artHeight,
                    Math.round(width * 0.27f - artWidth * 0.5f),
                    Math.round(height * (22f / 56.25f) - artHeight * 0.5f));
            positionPanel(metadata, Math.round(width * 0.40f), FrameLayout.LayoutParams.WRAP_CONTENT,
                    Math.round(width * 0.53f), Math.round(height * 0.185f));
            positionPanel(actions, Math.round(width * 0.68f), FrameLayout.LayoutParams.WRAP_CONTENT,
                    Math.round(width * 0.16f),
                    Math.round(height * (46.6f / 56.25f) - actions.getHeight() * 0.5f));
            int maxTitleSize = Math.max(2, Math.round(width * 0.037f));
            titleView.setAutoSizeTextTypeUniformWithConfiguration(maxTitleSize / 2, maxTitleSize,
                    1, TypedValue.COMPLEX_UNIT_PX);
        });
        ViewGroup btnStart = findViewById(R.id.crispy_details_start);
        ViewGroup btnFav = findViewById(R.id.crispy_details_favorite);
        int actionGlowColor = game.platform.glowColor != 0 ? game.platform.glowColor : game.platform.backdropTint;
        com.crispy.launcher.home.OneLightGlowLayerView glowLayer = findViewById(R.id.crispy_details_glow);
        btnBack.setBackground(null);
        btnStart.setBackground(null);
        btnFav.setBackground(null);
        btnBack.setOnFocusChangeListener((v, hasFocus) -> {
            float targetScale = hasFocus ? com.crispy.launcher.home.OneLightTokens.FOCUS_TEXT_SCALE : 1f;
            v.animate().scaleX(targetScale).scaleY(targetScale)
                    .setDuration(com.crispy.launcher.home.OneLightTokens.TEXT_FADE_MS / 2L).start();
            if (hasFocus && glowLayer != null) {
                glowLayer.focusOn(v, com.crispy.launcher.home.OneLightGlowDrawable.Preset.SMALL, actionGlowColor);
            }
        });
        Typeface actionRegular = getResources().getFont(R.font.asap_regular);
        Typeface actionBold = getResources().getFont(R.font.asap_bold);
        View.OnFocusChangeListener actionFocusScale = (v, hasFocus) -> {
            ViewGroup action = (ViewGroup) v;
            action.setAlpha(hasFocus ? 1f : OneLightTokens.QUIET_ALPHA);
            for (int i = 0; i < action.getChildCount(); i++) {
                if (action.getChildAt(i) instanceof TextView) {
                    ((TextView) action.getChildAt(i)).setTypeface(hasFocus ? actionBold : actionRegular);
                }
            }
            float targetScale = hasFocus ? com.crispy.launcher.home.OneLightTokens.FOCUS_TEXT_SCALE : 1f;
            v.animate().scaleX(targetScale).scaleY(targetScale)
                    .setDuration(com.crispy.launcher.home.OneLightTokens.TEXT_FADE_MS / 2L).start();
            if (hasFocus && glowLayer != null) {
                glowLayer.focusOn(v, com.crispy.launcher.home.OneLightGlowDrawable.Preset.ACTION, actionGlowColor);
            }
        };
        btnStart.setAlpha(OneLightTokens.QUIET_ALPHA);
        btnFav.setAlpha(OneLightTokens.QUIET_ALPHA);
        actions.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            View focused = view.findFocus();
            if (focused != null) {
                glowLayer.focusOn(focused, com.crispy.launcher.home.OneLightGlowDrawable.Preset.ACTION,
                        actionGlowColor, true);
            }
        });
        btnStart.setOnFocusChangeListener(actionFocusScale);
        btnFav.setOnFocusChangeListener(actionFocusScale);
        favIcon = findViewById(R.id.crispy_details_favorite_icon);
        favLabel = findViewById(R.id.crispy_details_favorite_label);

        platformView.setText(game.platform.displayName);
        artView.setImageResource(game.platform.iconRes);
        titleView.setText(game.title);
        bindMetadata();
        loadArtwork();

        btnBack.setOnClickListener(v -> finish());
        btnStart.setOnClickListener(v -> {
            LemuroidLauncher.launchGame(this, game, gameStore);
            refreshState();
        });
        btnFav.setOnClickListener(v -> {
            boolean nowFav = appPrefs.toggleFavoriteId(game.id);
            refreshFavoriteUi(nowFav);
            Toast.makeText(
                    this,
                    nowFav ? game.title + " added to favorites" : game.title + " removed from favorites",
                    Toast.LENGTH_SHORT
            ).show();
        });

        btnStart.setNextFocusRightId(btnFav.getId());
        btnStart.setNextFocusLeftId(btnStart.getId());
        btnStart.setNextFocusUpId(btnBack.getId());
        btnFav.setNextFocusLeftId(btnStart.getId());
        btnFav.setNextFocusRightId(btnFav.getId());
        btnFav.setNextFocusUpId(btnBack.getId());
        btnBack.setNextFocusDownId(btnStart.getId());

        refreshState();
        btnStart.post(btnStart::requestFocus);
    }

    private static void positionPanel(View view, int width, int height, int left, int top) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) view.getLayoutParams();
        params.width = width;
        params.height = height;
        params.leftMargin = left;
        params.topMargin = top;
        view.setLayoutParams(params);
    }

    private final Runnable catalogRefresh = this::bindMetadata;

    private void bindMetadata() {
        if (game == null) return;
        GameMetadata info = GameCatalog.find(game);
        TextView meta = findViewById(R.id.crispy_details_meta);
        meta.setText(info == null || info.summary().isEmpty() ? game.platform.displayName
                : info.summary() + " · " + game.platform.displayName);
        TextView description = findViewById(R.id.crispy_details_description);
        description.setText(info == null ? "" : info.synopsis);
        description.setVisibility(description.length() == 0 ? View.GONE : View.VISIBLE);
    }

    @Override protected void onPause() {
        GameCatalog.remove(catalogRefresh);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        GameCatalog.observe(catalogRefresh);
        bindMetadata();
        if (game != null) {
            glassLightSource.updateSettings(settingsStore);
            GameEntry updated = findGame(game.id);
            if (updated != null) game = updated;
            refreshState();
            loadArtwork();
        }
    }

    private void loadArtwork() {
        if (game == null || artPhoto == null || artView == null || backdropHelper == null) return;
        final String requestedGameId = game.id;

        artPhoto.setImageBitmap(null);
        artPhoto.setVisibility(View.GONE);
        artView.setVisibility(View.VISIBLE);

        ArtPreloader.loadGameArt(this, game, (g, artKey, bmp) -> {
            if (isFinishing() || isDestroyed() || g == null || !requestedGameId.equals(g.id)) return;
            if (bmp == null || bmp.isRecycled()) {
                artPhoto.setImageBitmap(null);
                artPhoto.setVisibility(View.GONE);
                artView.setVisibility(View.VISIBLE);
                return;
            }
            artPhoto.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artPhoto.setImageBitmap(bmp);
            artPhoto.setVisibility(View.VISIBLE);
            artView.setVisibility(View.GONE);
        });

        BackdropParams params = BackdropParams.fromSettings(settingsStore, game.platform.backdropTint, 0f);
        if (!settingsStore.isBackdropEnabled()) {
            backdropHelper.update(null, null, params, true);
            return;
        }
        ArtPreloader.loadGameBackdrop(this, game, (g, bgKey, bmp) -> {
            if (isFinishing() || isDestroyed() || g == null || !requestedGameId.equals(g.id)) return;
            backdropHelper.update(bgKey, bgKey != null ? bmp : null, params, true);
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void refreshState() {
        lastPlayedView.setText(RelativeTime.formatLastPlayed(game.lastPlayedMs, System.currentTimeMillis()));
        refreshFavoriteUi(appPrefs.isFavoriteId(game.id));
    }

    private void refreshFavoriteUi(boolean isFav) {
        favIcon.setImageResource(isFav ? R.drawable.ic_crispy_star_filled : R.drawable.ic_crispy_star_outline);
        favLabel.setText(isFav ? R.string.crispy_favorited : R.string.crispy_favorite);
    }

    private GameEntry findGame(String gameId) {
        if (gameId == null) return null;
        for (GameEntry g : gameStore.getAllGames()) {
            if (gameId.equals(g.id)) return g;
        }
        return null;
    }
}
