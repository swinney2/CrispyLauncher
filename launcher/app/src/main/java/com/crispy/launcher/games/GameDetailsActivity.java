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
import com.crispy.launcher.media.BackdropBlurRenderer;
import com.crispy.launcher.media.GameArtFetcher;
import com.crispy.launcher.media.ImageArtCache;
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
        ImageView backdropImage = findViewById(R.id.crispy_details_backdrop_image);
        View artFrame = findViewById(R.id.crispy_details_art_frame);
        ImageView artPhoto = findViewById(R.id.crispy_details_art_photo);
        SettingsPrefsStore settingsStore = new SettingsPrefsStore(this);
        CrispyGlassSurface.applyPanel(artFrame, this, settingsStore, 16f);

        ImageButton btnBack = findViewById(R.id.crispy_details_back);
        TextView platformView = findViewById(R.id.crispy_details_platform);
        ImageView artView = findViewById(R.id.crispy_details_art);
        TextView titleView = findViewById(R.id.crispy_details_title);
        TextView metaView = findViewById(R.id.crispy_details_meta);
        lastPlayedView = findViewById(R.id.crispy_details_last_played);
        View btnStart = findViewById(R.id.crispy_details_start);
        View btnFav = findViewById(R.id.crispy_details_favorite);
        favIcon = findViewById(R.id.crispy_details_favorite_icon);
        favLabel = findViewById(R.id.crispy_details_favorite_label);

        platformView.setText(game.platform.displayName);
        artView.setImageResource(game.platform.iconRes);
        titleView.setText(game.title);
        metaView.setText(game.platform.displayName + " \u00B7 " + game.fileName);

        String artUrl = GameArtFetcher.snapshotUrlFor(game);
        if (artUrl != null) {
            ImageArtCache.load(this, artUrl, (uri, bmp) -> {
                if (bmp == null || bmp.isRecycled()) return;
                artPhoto.setImageBitmap(bmp);
                artPhoto.setVisibility(View.VISIBLE);
                artView.setVisibility(View.GONE);
                if (settingsStore.isBackdropEnabled()) {
                    int radius = settingsStore.getBackdropBlur().radius;
                    float targetAlpha = Math.max(0.05f, Math.min(1f, settingsStore.getBackdropBrightness() / 100f));
                    BackdropBlurRenderer.render(artUrl, bmp, radius, (k, blurred) -> {
                        if (blurred == null || blurred.isRecycled()) return;
                        backdropImage.setImageBitmap(blurred);
                        backdropImage.animate().alpha(targetAlpha).setDuration(260L).start();
                    });
                }
            });
        }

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

    @Override
    protected void onResume() {
        super.onResume();
        if (game != null) {
            GameEntry updated = findGame(game.id);
            if (updated != null) game = updated;
            refreshState();
        }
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
