package com.crispy.launcher.home;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Centered App Context Menu modal (Screen 12).
 * Traps D-pad focus strictly inside the menu while open and restores focus on dismissal.
 */
public final class AppContextMenuOverlay {

    public interface Callback {
        void onOpenApp(HomeItem item);
        void onToggleFavourite(HomeItem item);
        void onStartMove(HomeItem item);
        void onHideApp(HomeItem item);
        void onOpenAppInfo(HomeItem item);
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

    private View rootView;
    private HomeItem currentItem;
    private boolean showing = false;

    public AppContextMenuOverlay(
            Activity activity,
            FrameLayout overlayHost,
            ViewGroup backgroundContent,
            Callback callback
    ) {
        this.activity = activity;
        this.overlayHost = overlayHost;
        this.backgroundContent = backgroundContent;
        this.callback = callback;
    }

    public boolean isShowing() {
        return showing;
    }

    public void show(HomeItem item, boolean isFavourite, boolean canOpenAppInfo) {
        if (item == null) return;
        dismissInternal(false);

        currentItem = item;
        rootView = LayoutInflater.from(activity).inflate(R.layout.overlay_app_context_menu, overlayHost, false);
        View panel = rootView.findViewById(R.id.crispy_app_menu_panel);
        OneLightGlowLayerView menuGlow = rootView.findViewById(R.id.crispy_app_menu_glow);
        com.crispy.launcher.settings.SettingsPrefsStore glassSettings =
                new com.crispy.launcher.settings.SettingsPrefsStore(activity);
        CrispyGlassSurface.applyPanel(panel, activity, glassSettings, glassLightSource);
        final float panelRadiusPx = activity.getResources().getDimension(R.dimen.crispy_radius_panel);
        panel.setClipToOutline(true);
        panel.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), panelRadiusPx);
            }
        });
        overlayHost.removeAllViews();
        overlayHost.addView(rootView);
        overlayHost.setVisibility(View.VISIBLE);

        // Strictly trap focus inside the modal overlay.
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        showing = true;

        ImageView iconView = rootView.findViewById(R.id.crispy_app_menu_icon);
        TextView titleView = rootView.findViewById(R.id.crispy_app_menu_title);
        if (item.icon != null && item.icon.getConstantState() != null) {
            iconView.setImageDrawable(item.icon.getConstantState().newDrawable(activity.getResources()).mutate());
        } else {
            iconView.setImageDrawable(item.icon);
        }
        titleView.setText(item.title);

        View btnOpen = rootView.findViewById(R.id.crispy_menu_open);
        View btnFav = rootView.findViewById(R.id.crispy_menu_favourite);
        ImageView favIcon = rootView.findViewById(R.id.crispy_menu_favourite_icon);
        TextView favLabel = rootView.findViewById(R.id.crispy_menu_favourite_label);
        View btnMove = rootView.findViewById(R.id.crispy_menu_move);
        View btnHide = rootView.findViewById(R.id.crispy_menu_hide);
        View btnInfo = rootView.findViewById(R.id.crispy_menu_app_info);
        final int menuColor = item.backdropTintColor != 0 ? item.backdropTintColor : 0xFFE8EEF7;
        for (View row : new View[]{btnOpen, btnFav, btnMove, btnHide, btnInfo}) {
            if (row != null) {
                row.setBackground(null);
                row.setAlpha(OneLightTokens.QUIET_ALPHA);
                TextView label = (TextView) ((android.view.ViewGroup) row).getChildAt(1);
                OneLightPanelLayout.styleAction(label, false);
                row.setOnFocusChangeListener((v, hasFocus) -> {
                    v.setAlpha(hasFocus ? 1f : OneLightTokens.QUIET_ALPHA);
                    OneLightPanelLayout.styleAction(label, hasFocus);
                    if (hasFocus && menuGlow != null) {
                        menuGlow.focusOn(v, OneLightGlowDrawable.Preset.MENU, menuColor);
                    }
                });
            }
        }

        favIcon.setImageResource(isFavourite ? R.drawable.ic_crispy_star_filled : R.drawable.ic_crispy_star_outline);
        favLabel.setText(isFavourite ? R.string.crispy_menu_remove_favourite : R.string.crispy_menu_add_favourite);
        btnInfo.setVisibility(canOpenAppInfo ? View.VISIBLE : View.GONE);

        List<View> rows = new ArrayList<>();
        rows.add(btnOpen);
        rows.add(btnFav);
        rows.add(btnMove);
        rows.add(btnHide);
        if (canOpenAppInfo) rows.add(btnInfo);

        wireFocusTrap(rows);

        btnOpen.setOnClickListener(v -> {
            HomeItem target = currentItem;
            dismiss();
            if (callback != null && target != null) callback.onOpenApp(target);
        });
        btnFav.setOnClickListener(v -> {
            HomeItem target = currentItem;
            dismiss();
            if (callback != null && target != null) callback.onToggleFavourite(target);
        });
        btnMove.setOnClickListener(v -> {
            HomeItem target = currentItem;
            dismiss();
            if (callback != null && target != null) callback.onStartMove(target);
        });
        btnHide.setOnClickListener(v -> {
            HomeItem target = currentItem;
            dismiss();
            if (callback != null && target != null) callback.onHideApp(target);
        });
        btnInfo.setOnClickListener(v -> {
            HomeItem target = currentItem;
            dismiss();
            if (callback != null && target != null) callback.onOpenAppInfo(target);
        });

        rootView.findViewById(R.id.crispy_app_menu_scrim).setOnClickListener(v -> dismiss());

        btnOpen.post(btnOpen::requestFocus);
    }

    public void dismiss() {
        dismissInternal(true);
    }

    private void dismissInternal(boolean notifyCallback) {
        if (!showing) return;
        showing = false;
        currentItem = null;
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        rootView = null;
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (notifyCallback && callback != null) {
            callback.onDismissed();
        }
    }

    private void wireFocusTrap(List<View> rows) {
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            View up = rows.get(Math.max(0, i - 1));
            View down = rows.get(Math.min(rows.size() - 1, i + 1));
            row.setNextFocusUpId(up.getId());
            row.setNextFocusDownId(down.getId());
            row.setNextFocusLeftId(row.getId());
            row.setNextFocusRightId(row.getId());
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return true; // Consume horizontal D-pad inside modal
                    }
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
