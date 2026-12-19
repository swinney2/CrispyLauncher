package com.crispy.launcher.home;

import android.app.Activity;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.crispy.launcher.games.GameEntry;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Centered Game Context Menu modal (Screen 10).
 * Traps D-pad focus strictly inside the menu and restores focus on Back.
 * Resume is intentionally omitted unless a verified save state exists (never faked).
 */
public final class GameContextMenuOverlay {

    public interface Callback {
        void onStartGame(GameEntry game);
        void onViewDetails(GameEntry game);
        void onChangeArtwork(GameEntry game);
        void onToggleFavorite(GameEntry game);
        void onDismissed();
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup backgroundContent;
    private final Callback callback;
    private GlassLightSource glassLightSource;

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }
    private final float dp;

    private boolean showing = false;
    private GameEntry currentGame;

    public GameContextMenuOverlay(
            Activity activity,
            FrameLayout overlayHost,
            ViewGroup backgroundContent,
            Callback callback
    ) {
        this.activity = activity;
        this.overlayHost = overlayHost;
        this.backgroundContent = backgroundContent;
        this.callback = callback;
        this.dp = activity.getResources().getDisplayMetrics().density;
    }

    public boolean isShowing() {
        return showing;
    }

    public void show(GameEntry game, boolean isFavorite) {
        show(game, isFavorite, false);
    }

    public void show(GameEntry game, boolean isFavorite, boolean focusArtworkRow) {
        if (game == null) return;
        dismissInternal(false);
        currentGame = game;
        showing = true;

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x80000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());

        FrameLayout panelHost = new FrameLayout(activity);
        CrispyGlassSurface.applyPanel(panelHost, activity, new com.crispy.launcher.settings.SettingsPrefsStore(activity), glassLightSource);
        final float panelRadiusPx = activity.getResources().getDimension(R.dimen.crispy_radius_panel);
        panelHost.setClipToOutline(true);
        panelHost.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), panelRadiusPx);
            }
        });
        OneLightGlowLayerView menuGlow = new OneLightGlowLayerView(activity);
        panelHost.addView(menuGlow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16f * dp);
        panel.setPadding(pad, pad, pad, Math.round(12f * dp));
        panelHost.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                Math.round(350f * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        plp.topMargin = Math.round(36f * dp);
        scrim.addView(panelHost, plp);

        // Header: console icon + game title + platform subtitle
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Math.round(6f * dp), 0, Math.round(6f * dp), Math.round(12f * dp));

        ImageView icon = new ImageView(activity);
        icon.setImageResource(game.platform.iconRes);
        header.addView(icon, new LinearLayout.LayoutParams(Math.round(28f * dp), Math.round(28f * dp)));

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Math.round(14f * dp);

        TextView titleTv = new TextView(activity);
        titleTv.setText(game.title);
        titleTv.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        titleTv.setMaxLines(1);
        titleCol.addView(titleTv);

        TextView platTv = new TextView(activity);
        platTv.setText(game.platform.displayName);
        platTv.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        titleCol.addView(platTv);

        header.addView(titleCol, tlp);
        panel.addView(header);

        View divider = new View(activity);
        divider.setBackgroundResource(R.color.crispy_color_divider);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(1f * dp));
        dlp.bottomMargin = Math.round(10f * dp);
        panel.addView(divider, dlp);

        List<View> rows = new ArrayList<>();
        View startRow = addActionRow(panel, R.drawable.ic_crispy_play, activity.getString(R.string.crispy_start_game), () -> {
            GameEntry g = currentGame;
            dismiss();
            if (callback != null && g != null) callback.onStartGame(g);
        });
        View detailsRow = addActionRow(panel, R.drawable.ic_crispy_info, activity.getString(R.string.crispy_view_details), () -> {
            GameEntry g = currentGame;
            dismiss();
            if (callback != null && g != null) callback.onViewDetails(g);
        });
        View artworkRow = addActionRow(panel, R.drawable.ic_crispy_artwork, activity.getString(R.string.crispy_change_artwork), () -> {
            GameEntry g = currentGame;
            dismissInternal(false);
            if (callback != null && g != null) callback.onChangeArtwork(g);
        });
        View favRow = addActionRow(
                panel,
                isFavorite ? R.drawable.ic_crispy_star_filled : R.drawable.ic_crispy_star_outline,
                activity.getString(isFavorite ? R.string.crispy_menu_remove_favourite : R.string.crispy_menu_add_favourite),
                () -> {
                    GameEntry g = currentGame;
                    dismiss();
                    if (callback != null && g != null) callback.onToggleFavorite(g);
                }
        );

        rows.add(startRow);
        rows.add(detailsRow);
        rows.add(artworkRow);
        rows.add(favRow);
        final int menuColor = (game.platform != null && game.platform.glowColor != 0)
                ? game.platform.glowColor : 0xFFE8EEF7;
        for (View row : rows) {
            row.setBackground(null);
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    menuGlow.focusOn(v, OneLightGlowDrawable.Preset.MENU, menuColor);
                }
            });
        }
        wireFocusTrap(rows);

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        View initial = focusArtworkRow ? artworkRow : startRow;
        initial.post(initial::requestFocus);
    }

    public void dismiss() {
        dismissInternal(true);
    }

    private void dismissInternal(boolean notify) {
        if (!showing) return;
        showing = false;
        currentGame = null;
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (notify && callback != null) callback.onDismissed();
    }

    private View addActionRow(LinearLayout parent, int iconRes, String label, Runnable onClick) {
        LinearLayout row = new LinearLayout(activity);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(null);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Math.round(12f * dp), 0, Math.round(12f * dp), 0);

        ImageView iv = new ImageView(activity);
        iv.setImageResource(iconRes);
        row.addView(iv, new LinearLayout.LayoutParams(Math.round(20f * dp), Math.round(20f * dp)));

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLp.leftMargin = Math.round(14f * dp);
        row.addView(tv, tvLp);

        row.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(40f * dp));
        rowLp.topMargin = Math.round(2f * dp);
        parent.addView(row, rowLp);
        return row;
    }

    private void wireFocusTrap(List<View> rows) {
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            row.setNextFocusUpId(rows.get(Math.max(0, i - 1)).getId());
            row.setNextFocusDownId(rows.get(Math.min(rows.size() - 1, i + 1)).getId());
            row.setNextFocusLeftId(row.getId());
            row.setNextFocusRightId(row.getId());
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
                    if (keyCode == KeyEvent.KEYCODE_BACK) {
                        dismiss();
                        return true;
                    }
                }
                return false;
            });
        }
    }
}
