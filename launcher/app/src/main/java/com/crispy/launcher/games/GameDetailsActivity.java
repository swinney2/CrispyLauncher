package com.crispy.launcher.games;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.home.CrispyGlassSurface;
import com.crispy.launcher.media.ArtPreloader;
import com.crispy.launcher.media.BackdropBlurRenderer;
import com.crispy.launcher.media.BackdropOverlayView;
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
    private ImageView backdropImage;
    private BackdropOverlayView backdropOverlayView;
    private ImageView artPhoto;
    private ImageView artView;
    private SettingsPrefsStore settingsStore;
    private final com.crispy.launcher.home.GlassLightSource glassLightSource =
            new com.crispy.launcher.home.GlassLightSource();
    private String activeBackdropKey;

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

        findViewById(R.id.crispy_details_backdrop).setBackgroundColor(game.platform.backdropTint);
        backdropImage = findViewById(R.id.crispy_details_backdrop_image);
        backdropOverlayView = findViewById(R.id.crispy_backdrop_scrim);
        View artFrame = findViewById(R.id.crispy_details_art_frame);
        artPhoto = findViewById(R.id.crispy_details_art_photo);
        settingsStore = new SettingsPrefsStore(this);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        glassLightSource.setScreenSize(dm.widthPixels, dm.heightPixels);
        glassLightSource.setFallbackColor(game.platform.glowColor);
        glassLightSource.updateSettings(settingsStore);
        backdropOverlayView.configure(
                BackdropOverlayView.Profile.DETAILS,
                BackdropParams.fromSettings(settingsStore, game.platform.backdropTint, 0f));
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
        View btnStart = findViewById(R.id.crispy_details_start);
        View btnFav = findViewById(R.id.crispy_details_favorite);
        CrispyGlassSurface.applyHeaderButton(btnBack, this, settingsStore, glassLightSource);
        CrispyGlassSurface.applyButton(btnStart, this, settingsStore, glassLightSource);
        CrispyGlassSurface.applyButton(btnFav, this, settingsStore, glassLightSource);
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
        if (game == null || artPhoto == null || artView == null || backdropImage == null) return;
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

        activeBackdropKey = null;
        BackdropParams overlayParams = BackdropParams.fromSettings(settingsStore, game.platform.backdropTint, 0f);
        if (backdropOverlayView != null) {
            backdropOverlayView.configure(BackdropOverlayView.Profile.DETAILS, overlayParams);
        }
        if (!settingsStore.isBackdropEnabled()) {
            backdropImage.animate().cancel();
            backdropImage.setAlpha(0f);
            backdropImage.setImageBitmap(null);
            return;
        }
        ArtPreloader.loadGameBackdrop(this, game, (g, bgKey, bmp) -> {
            if (isFinishing() || isDestroyed() || g == null || !requestedGameId.equals(g.id)) return;
            if (bmp == null || bmp.isRecycled() || bgKey == null) {
                activeBackdropKey = null;
                backdropImage.animate().cancel();
                backdropImage.animate().alpha(0f).setDuration(200L).withEndAction(() -> {
                    if (activeBackdropKey == null) backdropImage.setImageBitmap(null);
                }).start();
                return;
            }
            BackdropParams params = BackdropParams.fromSettings(settingsStore, game.platform.backdropTint, 0f);
            final String expectedRenderKey = BackdropBlurRenderer.cacheKey(bgKey, bmp, params);
            activeBackdropKey = expectedRenderKey;
            BackdropBlurRenderer.render(bgKey, bmp, params, (k, blurred) -> {
                if (isFinishing() || isDestroyed() || blurred == null || blurred.isRecycled()) return;
                if (!expectedRenderKey.equals(activeBackdropKey) || !expectedRenderKey.equals(k)) return;
                backdropImage.setImageBitmap(blurred);
                backdropImage.animate().alpha(1f).setDuration(260L).start();
                android.graphics.Bitmap light = BackdropBlurRenderer.getCachedGlassLight(k);
                glassLightSource.setBackdropLight(null, light, 1f);
            });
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
