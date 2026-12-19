package com.crispy.launcher.home;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.crispy.launcher.media.BackdropLook;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Live Backdrop & Frosted Glass customization overlay over the real Home screen (Screen 16).
 * Includes Look, Blur, Brightness (25-150% of look), Bloom, Color, and Edge fade (edge alpha only).
 * For adjustable controls: click OK to enter adjust mode ("◄ value ►"), Left/Right changes live
 * in-place without losing focus, and OK or Back exits adjust mode.
 * Back while browsing closes the overlay and restores carousel focus.
 */
public final class BackdropCustomizeOverlay {

    public interface Callback {
        void onAppearanceChanged();
        void onDismissed();
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup backgroundContent;
    private final SettingsPrefsStore settings;
    private final Callback callback;
    private GlassLightSource glassLightSource;

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }
    private final float dp;
    private final Typeface interRegular;
    private final Typeface interBold;
    private final int colorPrimary;
    private final int colorSecondary;
    private final int colorMuted;

    private boolean showing = false;
    private int focusedRowIndex = 0;
    private OverlayAdjustRow activeAdjustRow = null;
    private final List<OverlayAdjustRow> adjustRows = new ArrayList<>();

    public BackdropCustomizeOverlay(
            Activity activity,
            FrameLayout overlayHost,
            ViewGroup backgroundContent,
            SettingsPrefsStore settings,
            Callback callback
    ) {
        this.activity = activity;
        this.overlayHost = overlayHost;
        this.backgroundContent = backgroundContent;
        this.settings = settings;
        this.callback = callback;
        this.dp = activity.getResources().getDisplayMetrics().density;
        this.interRegular = activity.getResources().getFont(R.font.inter_regular);
        this.interBold = activity.getResources().getFont(R.font.inter_bold);
        this.colorPrimary = activity.getResources().getColor(R.color.crispy_color_text_primary, null);
        this.colorSecondary = activity.getResources().getColor(R.color.crispy_color_text_secondary, null);
        this.colorMuted = activity.getResources().getColor(R.color.crispy_color_text_muted, null);
    }

    public boolean isShowing() {
        return showing;
    }

    public void show() {
        showing = true;
        focusedRowIndex = 0;
        activeAdjustRow = null;
        renderOverlay();
    }

    public void dismiss() {
        if (!showing) return;
        if (activeAdjustRow != null) {
            activeAdjustRow.exitAdjustMode();
            return;
        }
        showing = false;
        adjustRows.clear();
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (callback != null) callback.onDismissed();
    }

    private void renderOverlay() {
        activeAdjustRow = null;
        adjustRows.clear();

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x6E000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> {
            activeAdjustRow = null;
            dismiss();
        });

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(panel, activity, settings, glassLightSource);
        int padH = Math.round(18f * dp);
        panel.setPadding(padH, Math.round(12f * dp), padH, Math.round(10f * dp));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                Math.round(500f * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        plp.topMargin = Math.round(16f * dp);
        plp.bottomMargin = Math.round(16f * dp);
        scrim.addView(panel, plp);

        TextView heading = new TextView(activity);
        heading.setText("Backdrop & Glass");
        heading.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = Math.round(6f * dp);
        panel.addView(heading, hlp);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout rowsContainer = new LinearLayout(activity);
        rowsContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rowsContainer);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        boolean glassOn = settings.isFrostedGlassEnabled();
        boolean backdropOn = settings.isBackdropEnabled();

        List<View> rows = new ArrayList<>();
        rows.add(addToggleRow(rowsContainer, 0, "Frosted glass", glassOn ? "On" : "Off", true, () -> {
            settings.setFrostedGlassEnabled(!settings.isFrostedGlassEnabled());
            focusedRowIndex = 0;
            if (callback != null) callback.onAppearanceChanged();
            renderOverlay();
        }));
        rows.add(addAdjustRow(rowsContainer, 1, "Surface opacity", glassOn,
                () -> settings.isFrostedGlassEnabled()
                        ? settings.getSurfaceOpacity() + "%"
                        : settings.getSurfaceOpacity() + "% (Off)",
                delta -> settings.setSurfaceOpacity(settings.getSurfaceOpacity() + delta * 5)));
        rows.add(addToggleRow(rowsContainer, 2, "Show backdrop", backdropOn ? "On" : "Off", true, () -> {
            settings.setBackdropEnabled(!settings.isBackdropEnabled());
            focusedRowIndex = 2;
            if (callback != null) callback.onAppearanceChanged();
            renderOverlay();
        }));
        rows.add(addAdjustRow(rowsContainer, 3, "Look", backdropOn,
                () -> settings.getBackdropLook().label,
                delta -> {
                    BackdropLook next = delta >= 0
                            ? settings.getBackdropLook().next()
                            : settings.getBackdropLook().prev();
                    settings.setBackdropLook(next);
                    // Refresh Bloom, Color, and Edge fade labels in-place without dropping focus
                    refreshAllAdjustRows();
                }));
        rows.add(addAdjustRow(rowsContainer, 4, "Backdrop blur", backdropOn,
                () -> settings.getBackdropBlur().label,
                delta -> {
                    SettingsPrefsStore.BlurLevel next = delta >= 0
                            ? settings.getBackdropBlur().next()
                            : settings.getBackdropBlur().prev();
                    settings.setBackdropBlur(next);
                }));
        rows.add(addAdjustRow(rowsContainer, 5, "Backdrop brightness", backdropOn,
                () -> settings.getBackdropBrightness() + "%",
                delta -> settings.setBackdropBrightness(settings.getBackdropBrightness() + delta * 5)));
        rows.add(addAdjustRow(rowsContainer, 6, "Bloom", backdropOn,
                () -> settings.getBackdropBloom() + "%",
                delta -> settings.setBackdropBloom(settings.getBackdropBloom() + delta * 10)));
        rows.add(addAdjustRow(rowsContainer, 7, "Color", backdropOn,
                () -> settings.getBackdropColor() + "%",
                delta -> settings.setBackdropColor(settings.getBackdropColor() + delta * 10)));
        rows.add(addAdjustRow(rowsContainer, 8, "Edge fade", backdropOn,
                () -> settings.getBackdropEdgeFade() + "%",
                delta -> settings.setBackdropEdgeFade(settings.getBackdropEdgeFade() + delta * 5)));

        TextView footer = new TextView(activity);
        footer.setText("Press OK to adjust \u00B7 \u2190 / \u2192 to change \u00B7 OK or Back when done");
        footer.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Math.round(8f * dp);
        panel.addView(footer, flp);

        List<View> focusableRows = new ArrayList<>();
        for (View r : rows) {
            if (r.isFocusable()) focusableRows.add(r);
        }
        for (int i = 0; i < focusableRows.size(); i++) {
            View r = focusableRows.get(i);
            r.setNextFocusUpId(focusableRows.get(Math.max(0, i - 1)).getId());
            r.setNextFocusDownId(focusableRows.get(Math.min(focusableRows.size() - 1, i + 1)).getId());
            r.setNextFocusLeftId(r.getId());
            r.setNextFocusRightId(r.getId());
        }

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        View target = (focusedRowIndex >= 0 && focusedRowIndex < rows.size() && rows.get(focusedRowIndex).isFocusable())
                ? rows.get(focusedRowIndex)
                : (!focusableRows.isEmpty() ? focusableRows.get(0) : null);
        if (target != null) target.post(target::requestFocus);
    }

    private void refreshAllAdjustRows() {
        for (OverlayAdjustRow adj : adjustRows) {
            adj.refreshText();
        }
    }

    private interface ValueSupplier {
        String get();
    }

    private interface Stepper {
        void step(int delta);
    }

    private View addToggleRow(LinearLayout parent, int index, String label, String value, boolean enabled, Runnable onToggle) {
        LinearLayout row = new LinearLayout(activity);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        CrispyGlassSurface.applyMenuRow(row, activity, settings, glassLightSource);
        row.setFocusable(enabled);
        row.setClickable(enabled);
        row.setPadding(Math.round(14f * dp), Math.round(4f * dp), Math.round(14f * dp), Math.round(4f * dp));

        TextView lTv = new TextView(activity);
        lTv.setText(label);
        lTv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        lTv.setTextColor(enabled ? colorPrimary : colorMuted);
        row.addView(lTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView vTv = new TextView(activity);
        vTv.setText(value);
        vTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        vTv.setTextColor(enabled ? colorSecondary : colorMuted);
        row.addView(vTv);

        if (enabled) {
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) focusedRowIndex = index;
            });
            row.setOnClickListener(v -> onToggle.run());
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

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(1f * dp);
        parent.addView(row, lp);
        return row;
    }

    private View addAdjustRow(LinearLayout parent, int index, String label, boolean enabled,
                              ValueSupplier supplier, Stepper stepper) {
        OverlayAdjustRow adj = new OverlayAdjustRow(index, label, enabled, supplier, stepper);
        adjustRows.add(adj);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(1f * dp);
        parent.addView(adj.row, lp);
        return adj.row;
    }

    private final class OverlayAdjustRow {
        final LinearLayout row;
        final TextView valueTv;
        final ValueSupplier supplier;
        final Stepper stepper;
        boolean adjusting = false;

        OverlayAdjustRow(int index, String label, boolean enabled, ValueSupplier supplier, Stepper stepper) {
            this.supplier = supplier;
            this.stepper = stepper;

            row = new LinearLayout(activity);
            row.setId(View.generateViewId());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            CrispyGlassSurface.applyMenuRow(row, activity, settings, glassLightSource);
            row.setFocusable(enabled);
            row.setClickable(enabled);
            row.setPadding(Math.round(14f * dp), Math.round(4f * dp), Math.round(14f * dp), Math.round(4f * dp));

            TextView lTv = new TextView(activity);
            lTv.setText(label);
            lTv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
            lTv.setTextColor(enabled ? colorPrimary : colorMuted);
            row.addView(lTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            valueTv = new TextView(activity);
            valueTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
            row.addView(valueTv);
            refreshText();

            if (enabled) {
                row.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus) focusedRowIndex = index;
                });
                row.setOnClickListener(v -> {
                    if (adjusting) exitAdjustMode();
                    else enterAdjustMode();
                });
                row.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    if (adjusting) {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            stepper.step(-1);
                            refreshText();
                            if (callback != null) callback.onAppearanceChanged();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            stepper.step(1);
                            refreshText();
                            if (callback != null) callback.onAppearanceChanged();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            exitAdjustMode();
                            return false;
                        }
                        if (keyCode == KeyEvent.KEYCODE_BACK) {
                            exitAdjustMode();
                            return true;
                        }
                        return false;
                    } else {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
                        if (keyCode == KeyEvent.KEYCODE_BACK) {
                            dismiss();
                            return true;
                        }
                        return false;
                    }
                });
            }
        }

        void enterAdjustMode() {
            if (activeAdjustRow != null && activeAdjustRow != this) {
                activeAdjustRow.exitAdjustMode();
            }
            adjusting = true;
            activeAdjustRow = this;
            refreshText();
        }

        void exitAdjustMode() {
            adjusting = false;
            if (activeAdjustRow == this) activeAdjustRow = null;
            refreshText();
            row.requestFocus();
        }

        void refreshText() {
            String val = supplier.get();
            if (adjusting) {
                valueTv.setText("\u25C2  " + val + "  \u25B8");
                valueTv.setTypeface(interBold);
                valueTv.setTextColor(colorPrimary);
            } else {
                valueTv.setText(val);
                valueTv.setTypeface(interRegular);
                valueTv.setTextColor(row.isFocusable() ? colorSecondary : colorMuted);
            }
        }
    }
}
