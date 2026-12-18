package com.crispy.launcher.home;

import android.app.Activity;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Live Backdrop & Frosted Glass customization overlay over the real Home screen (Screen 16).
 * Left/Right adjusts sliders in 5% steps, Up/Down moves between controls, Back exits and restores carousel focus.
 * Persists live without a Save button.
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
    private final float dp;

    private boolean showing = false;
    private int focusedRowIndex = 0;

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
    }

    public boolean isShowing() {
        return showing;
    }

    public void show() {
        showing = true;
        focusedRowIndex = 0;
        renderOverlay();
    }

    public void dismiss() {
        if (!showing) return;
        showing = false;
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (callback != null) callback.onDismissed();
    }

    private void renderOverlay() {
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x33000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.crispy_modal_panel_bg);
        int pad = Math.round(18f * dp);
        panel.setPadding(pad, Math.round(16f * dp), pad, Math.round(14f * dp));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                Math.round(440f * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        plp.topMargin = Math.round(32f * dp);
        scrim.addView(panel, plp);

        TextView heading = new TextView(activity);
        heading.setText("Backdrop & Glass");
        heading.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = Math.round(10f * dp);
        panel.addView(heading, hlp);

        boolean glassOn = settings.isFrostedGlassEnabled();
        int opacity = settings.getSurfaceOpacity();
        boolean backdropOn = settings.isBackdropEnabled();
        SettingsPrefsStore.BlurLevel blur = settings.getBackdropBlur();
        int brightness = settings.getBackdropBrightness();

        List<View> rows = new ArrayList<>();
        rows.add(addControlRow(panel, 0, "Frosted glass", glassOn ? "On" : "Off", true, delta -> {
            settings.setFrostedGlassEnabled(!settings.isFrostedGlassEnabled());
            notifyAndRefresh(0);
        }));
        rows.add(addControlRow(panel, 1, "Surface opacity",
                glassOn ? opacity + "%" : opacity + "% (Off)", glassOn, delta -> {
                    if (!settings.isFrostedGlassEnabled()) return;
                    settings.setSurfaceOpacity(settings.getSurfaceOpacity() + delta * 5);
                    notifyAndRefresh(1);
                }));
        rows.add(addControlRow(panel, 2, "Show backdrop", backdropOn ? "On" : "Off", true, delta -> {
            settings.setBackdropEnabled(!settings.isBackdropEnabled());
            notifyAndRefresh(2);
        }));
        rows.add(addControlRow(panel, 3, "Backdrop blur", blur.label, backdropOn, delta -> {
            SettingsPrefsStore.BlurLevel next = delta >= 0 ? settings.getBackdropBlur().next() : settings.getBackdropBlur().prev();
            settings.setBackdropBlur(next);
            notifyAndRefresh(3);
        }));
        rows.add(addControlRow(panel, 4, "Backdrop brightness", brightness + "%", backdropOn, delta -> {
            settings.setBackdropBrightness(settings.getBackdropBrightness() + delta * 5);
            notifyAndRefresh(4);
        }));

        TextView footer = new TextView(activity);
        footer.setText("Use \u2190 and \u2192 to adjust \u00B7 Back to finish");
        footer.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Math.round(10f * dp);
        panel.addView(footer, flp);

        List<View> focusableRows = new ArrayList<>();
        for (View r : rows) {
            if (r.isFocusable()) focusableRows.add(r);
        }
        for (int i = 0; i < focusableRows.size(); i++) {
            View r = focusableRows.get(i);
            r.setNextFocusUpId(focusableRows.get(Math.max(0, i - 1)).getId());
            r.setNextFocusDownId(focusableRows.get(Math.min(focusableRows.size() - 1, i + 1)).getId());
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

    private void notifyAndRefresh(int rowIndex) {
        focusedRowIndex = rowIndex;
        if (callback != null) callback.onAppearanceChanged();
        renderOverlay();
    }

    private interface Stepper {
        void step(int delta);
    }

    private View addControlRow(LinearLayout parent, int index, String label, String value, boolean enabled, Stepper stepper) {
        LinearLayout row = new LinearLayout(activity);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.crispy_menu_item_bg);
        row.setFocusable(enabled);
        row.setClickable(enabled);
        row.setPadding(Math.round(14f * dp), Math.round(9f * dp), Math.round(14f * dp), Math.round(9f * dp));

        int primary = activity.getResources().getColor(R.color.crispy_color_text_primary, null);
        int secondary = activity.getResources().getColor(R.color.crispy_color_text_secondary, null);
        int muted = activity.getResources().getColor(R.color.crispy_color_text_muted, null);

        TextView lTv = new TextView(activity);
        lTv.setText(label);
        lTv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        lTv.setTextColor(enabled ? primary : muted);
        row.addView(lTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView vTv = new TextView(activity);
        vTv.setText(value);
        vTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        vTv.setTextColor(enabled ? secondary : muted);
        row.addView(vTv);

        if (enabled) {
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) focusedRowIndex = index;
            });
            row.setOnClickListener(v -> stepper.step(1));
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    stepper.step(1);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    stepper.step(-1);
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    dismiss();
                    return true;
                }
                return false;
            });
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(2f * dp);
        parent.addView(row, lp);
        return row;
    }
}
