package com.crispy.launcher.settings;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.home.HomeRow;
import com.gathin.tvhome.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Two-pane TV Settings screen (Screens 07 & 11):
 * - Left pane: Appearance, Home screen (row order & visibility), Hidden apps, About
 * - Right pane: live-persisting controls with single crisp focus ring and predictable Back behavior
 */
public final class CrispySettingsActivity extends Activity {

    private enum Section {
        APPEARANCE("Appearance", R.drawable.ic_crispy_settings),
        HOME_SCREEN("Home screen", R.drawable.ic_crispy_reorder),
        HIDDEN_APPS("Hidden apps", R.drawable.ic_crispy_hide),
        ABOUT("About", R.drawable.ic_crispy_info);

        final String label;
        final int iconRes;

        Section(String label, int iconRes) {
            this.label = label;
            this.iconRes = iconRes;
        }
    }

    private SettingsPrefsStore settingsStore;
    private AppPrefsStore appPrefs;

    private LinearLayout leftNav;
    private LinearLayout rightContent;
    private TextView rightHeading;
    private final List<View> navItems = new ArrayList<>();
    private Section activeSection = Section.APPEARANCE;

    private Typeface interRegular;
    private Typeface interBold;
    private int colorPrimary;
    private int colorSecondary;
    private int colorMuted;
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        interRegular = getResources().getFont(R.font.inter_regular);
        interBold = getResources().getFont(R.font.inter_bold);
        colorPrimary = getResources().getColor(R.color.crispy_color_text_primary, null);
        colorSecondary = getResources().getColor(R.color.crispy_color_text_secondary, null);
        colorMuted = getResources().getColor(R.color.crispy_color_text_muted, null);

        settingsStore = new SettingsPrefsStore(this);
        appPrefs = new AppPrefsStore(this);

        buildRootUi();
        selectSection(Section.APPEARANCE);
        if (!navItems.isEmpty()) {
            navItems.get(0).post(navItems.get(0)::requestFocus);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // If focus is inside the right pane, Back moves to the active left-pane section first.
            View focused = getCurrentFocus();
            if (focused != null && isDescendantOf(focused, rightContent)) {
                focusActiveNavItem();
                return true;
            }
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void buildRootUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.color.crispy_color_bg);
        int padH = Math.round(48f * dp);
        int padV = Math.round(28f * dp);
        root.setPadding(padH, padV, padH, padV);

        // Top header bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageButton btnBack = new ImageButton(this);
        btnBack.setId(View.generateViewId());
        btnBack.setImageResource(R.drawable.ic_crispy_back);
        btnBack.setBackgroundResource(R.drawable.crispy_header_button_bg);
        btnBack.setContentDescription(getString(R.string.crispy_back));
        btnBack.setPadding(Math.round(9f * dp), Math.round(9f * dp), Math.round(9f * dp), Math.round(9f * dp));
        btnBack.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnBack.setFocusable(true);
        btnBack.setOnClickListener(v -> finish());
        header.addView(btnBack, new LinearLayout.LayoutParams(Math.round(38f * dp), Math.round(38f * dp)));

        TextView title = new TextView(this);
        title.setText(R.string.settings);
        title.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Math.round(14f * dp);
        header.addView(title, tlp);

        TextView clock = new TextView(this);
        clock.setText(new SimpleDateFormat("EEE d MMM h:mm a", Locale.getDefault()).format(new Date()));
        clock.setTextAppearance(R.style.TextAppearance_Crispy_Header);
        header.addView(clock);
        root.addView(header);

        // Two-pane body
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        blp.topMargin = Math.round(20f * dp);

        // Left navigation pane
        leftNav = new LinearLayout(this);
        leftNav.setOrientation(LinearLayout.VERTICAL);
        leftNav.setBackgroundResource(R.drawable.crispy_modal_panel_bg);
        int navPad = Math.round(14f * dp);
        leftNav.setPadding(navPad, navPad, navPad, navPad);
        body.addView(leftNav, new LinearLayout.LayoutParams(Math.round(250f * dp), ViewGroup.LayoutParams.MATCH_PARENT));

        // Right settings pane
        LinearLayout rightPane = new LinearLayout(this);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        rightPane.setBackgroundResource(R.drawable.crispy_modal_panel_bg);
        int rightPad = Math.round(24f * dp);
        rightPane.setPadding(rightPad, Math.round(20f * dp), rightPad, Math.round(20f * dp));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rlp.leftMargin = Math.round(20f * dp);

        rightHeading = new TextView(this);
        rightHeading.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        rightPane.addView(rightHeading);

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        slp.topMargin = Math.round(14f * dp);

        rightContent = new LinearLayout(this);
        rightContent.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rightContent);
        rightPane.addView(scroll, slp);

        body.addView(rightPane, rlp);
        root.addView(body, blp);

        buildLeftNav(btnBack);
        setContentView(root);
    }

    private void buildLeftNav(View btnBack) {
        leftNav.removeAllViews();
        navItems.clear();

        Section[] sections = Section.values();
        for (int i = 0; i < sections.length; i++) {
            final Section section = sections[i];
            LinearLayout row = new LinearLayout(this);
            row.setId(View.generateViewId());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(R.drawable.crispy_filter_pill_bg);
            row.setFocusable(true);
            row.setClickable(true);
            row.setPadding(Math.round(14f * dp), Math.round(12f * dp), Math.round(14f * dp), Math.round(12f * dp));
            row.setTag(section);

            ImageView iv = new ImageView(this);
            iv.setImageResource(section.iconRes);
            row.addView(iv, new LinearLayout.LayoutParams(Math.round(20f * dp), Math.round(20f * dp)));

            TextView tv = new TextView(this);
            tv.setText(section.label);
            tv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tvLp.leftMargin = Math.round(12f * dp);
            row.addView(tv, tvLp);

            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus && activeSection != section) {
                    selectSection(section);
                }
            });
            row.setOnClickListener(v -> {
                selectSection(section);
                focusFirstRightControl();
            });
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    focusFirstRightControl();
                    return true;
                }
                return false;
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Math.round(6f * dp);
            leftNav.addView(row, rlp);
            navItems.add(row);
        }

        if (!navItems.isEmpty()) {
            btnBack.setNextFocusDownId(navItems.get(0).getId());
            navItems.get(0).setNextFocusUpId(btnBack.getId());
        }
    }

    private void selectSection(Section section) {
        activeSection = section;
        for (View nav : navItems) {
            boolean selected = nav.getTag() == section;
            nav.setSelected(selected);
            if (nav instanceof LinearLayout && ((LinearLayout) nav).getChildCount() > 1) {
                View label = ((LinearLayout) nav).getChildAt(1);
                if (label instanceof TextView) {
                    ((TextView) label).setTypeface(selected ? interBold : interRegular);
                    ((TextView) label).setTextColor(selected ? colorPrimary : colorSecondary);
                }
            }
        }
        rightHeading.setText(section.label);
        rightContent.removeAllViews();

        switch (section) {
            case APPEARANCE:
                renderAppearanceSection();
                break;
            case HOME_SCREEN:
                renderHomeScreenSection();
                break;
            case HIDDEN_APPS:
                renderHiddenAppsSection();
                break;
            case ABOUT:
                renderAboutSection();
                break;
        }
    }

    // ---- Section 1: Appearance (Screen 07 + Frosted Glass controls) ------------------------------

    private void renderAppearanceSection() {
        boolean glassOn = settingsStore.isFrostedGlassEnabled();
        addValueRow("Frosted glass", glassOn ? "On" : "Off", true,
                () -> {
                    settingsStore.setFrostedGlassEnabled(!settingsStore.isFrostedGlassEnabled());
                    selectSection(Section.APPEARANCE);
                }, null);

        int opacity = settingsStore.getSurfaceOpacity();
        addValueRow(
                "Surface opacity",
                glassOn ? opacity + "%" : opacity + "% (Glass off)",
                glassOn,
                null,
                delta -> {
                    if (!settingsStore.isFrostedGlassEnabled()) return;
                    settingsStore.setSurfaceOpacity(settingsStore.getSurfaceOpacity() + delta * 5);
                    selectSection(Section.APPEARANCE);
                }
        );

        SettingsPrefsStore.BlurLevel blur = settingsStore.getBackdropBlur();
        addValueRow(
                "Backdrop blur",
                blur.label,
                true,
                () -> {
                    settingsStore.setBackdropBlur(settingsStore.getBackdropBlur().next());
                    selectSection(Section.APPEARANCE);
                },
                delta -> {
                    SettingsPrefsStore.BlurLevel next = delta > 0
                            ? settingsStore.getBackdropBlur().next()
                            : settingsStore.getBackdropBlur().prev();
                    settingsStore.setBackdropBlur(next);
                    selectSection(Section.APPEARANCE);
                }
        );

        int brightness = settingsStore.getBackdropBrightness();
        addValueRow(
                "Backdrop brightness",
                brightness + "%",
                true,
                null,
                delta -> {
                    settingsStore.setBackdropBrightness(settingsStore.getBackdropBrightness() + delta * 5);
                    selectSection(Section.APPEARANCE);
                }
        );

        boolean statusBar = settingsStore.isStatusBarShown();
        addValueRow("Show status bar", statusBar ? "On" : "Off", true,
                () -> {
                    settingsStore.setStatusBarShown(!settingsStore.isStatusBarShown());
                    selectSection(Section.APPEARANCE);
                }, null);

        addValueRow("Live backdrop preview", "\u203A", true,
                () -> {
                    Intent preview = new Intent(this, com.gathin.tvhome.MainActivity.class);
                    preview.putExtra(com.gathin.tvhome.MainActivity.EXTRA_OPEN_BACKDROP_PREVIEW, true);
                    preview.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(preview);
                    finish();
                }, null);
    }

    // ---- Section 2: Home screen row order & visibility (Screen 11) -------------------------------

    private void renderHomeScreenSection() {
        TextView hint = new TextView(this);
        hint.setText("Reorder or show/hide Home rows. At least one row must stay visible.");
        hint.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = Math.round(12f * dp);
        rightContent.addView(hint, hlp);

        List<HomeRow> order = settingsStore.getRowOrder();
        for (int i = 0; i < order.size(); i++) {
            final int index = i;
            final HomeRow row = order.get(i);
            boolean visible = settingsStore.isRowVisible(row);

            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(Math.round(8f * dp), Math.round(6f * dp), Math.round(8f * dp), Math.round(6f * dp));

            TextView label = new TextView(this);
            label.setText(row.label);
            label.setTextAppearance(R.style.TextAppearance_Crispy_Body);
            label.setTextColor(visible ? colorPrimary : colorMuted);
            line.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // Move Up button (disabled at first position per spec)
            TextView btnUp = makeSmallActionButton("\u2191", index > 0);
            btnUp.setOnClickListener(v -> {
                List<HomeRow> next = SettingsPrefsStore.moveRow(settingsStore.getRowOrder(), index, -1);
                settingsStore.saveRowOrder(next);
                selectSection(Section.HOME_SCREEN);
                focusFirstRightControl();
            });
            line.addView(btnUp);

            // Move Down button (disabled at last position per spec)
            TextView btnDown = makeSmallActionButton("\u2193", index < order.size() - 1);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Math.round(8f * dp);
            btnDown.setOnClickListener(v -> {
                List<HomeRow> next = SettingsPrefsStore.moveRow(settingsStore.getRowOrder(), index, 1);
                settingsStore.saveRowOrder(next);
                selectSection(Section.HOME_SCREEN);
                focusFirstRightControl();
            });
            line.addView(btnDown, dlp);

            // Visibility toggle button
            TextView btnVis = makeSmallActionButton(visible ? "Visible" : "Hidden", true);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    Math.round(84f * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = Math.round(12f * dp);
            btnVis.setOnClickListener(v -> {
                boolean ok = settingsStore.setRowVisible(row, !visible);
                if (!ok) {
                    Toast.makeText(this, "At least one Home row must stay visible", Toast.LENGTH_SHORT).show();
                } else {
                    selectSection(Section.HOME_SCREEN);
                    focusFirstRightControl();
                }
            });
            line.addView(btnVis, vlp);

            rightContent.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addHairline(rightContent);
        }

        // Reset to default
        addValueRow("Reset to default", "", true, () -> {
            settingsStore.resetRowsToDefault();
            Toast.makeText(this, "Home rows reset to default", Toast.LENGTH_SHORT).show();
            selectSection(Section.HOME_SCREEN);
            focusFirstRightControl();
        }, null);
    }

    // ---- Section 3: Hidden apps (reversible Unhide) ----------------------------------------------

    private void renderHiddenAppsSection() {
        Set<String> hidden = appPrefs.getHiddenApps();
        if (hidden.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No hidden apps. Hold OK on any app on Home to hide it from the Apps row.");
            empty.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
            rightContent.addView(empty);
            return;
        }
        PackageManager pm = getPackageManager();
        for (String pkg : hidden) {
            String label = pkg;
            try {
                label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            addValueRow(label, "Unhide", true, () -> {
                appPrefs.unhideApp(pkg);
                Toast.makeText(this, "Restored to Apps", Toast.LENGTH_SHORT).show();
                selectSection(Section.HIDDEN_APPS);
            }, null);
        }
    }

    // ---- Section 4: About + Android TV System Settings handoff -----------------------------------

    private void renderAboutSection() {
        addStaticInfoRow("Launcher", "CrispyLauncher");
        addStaticInfoRow("Package ID", getPackageName());
        addStaticInfoRow("Credits", "Forked from CleanYourTV & macdock (MIT License)");

        addValueRow("Android TV System Settings", "\u203A", true, () -> {
            Intent intent = new Intent(Settings.ACTION_SETTINGS);
            if (getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                startActivity(intent);
            } else {
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
        }, null);
    }

    // ---- UI helpers ------------------------------------------------------------------------------

    private interface StepHandler {
        void onStep(int delta);
    }

    private void addValueRow(String label, String value, boolean enabled, Runnable onClick, StepHandler onStep) {
        LinearLayout row = new LinearLayout(this);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.crispy_menu_item_bg);
        row.setFocusable(enabled);
        row.setClickable(enabled);
        row.setPadding(Math.round(14f * dp), Math.round(12f * dp), Math.round(14f * dp), Math.round(12f * dp));

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        labelTv.setTextColor(enabled ? colorPrimary : colorMuted);
        row.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valTv = new TextView(this);
        valTv.setText(value);
        valTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        valTv.setTextColor(enabled ? colorSecondary : colorMuted);
        row.addView(valTv);

        if (enabled) {
            if (onClick != null) row.setOnClickListener(v -> onClick.run());
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (onStep != null && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    onStep.onStep(1);
                    return true;
                }
                if (onStep != null && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    onStep.onStep(-1);
                    return true;
                }
                if (onStep == null && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    focusActiveNavItem();
                    return true;
                }
                return false;
            });
        }

        rightContent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addHairline(rightContent);
    }

    private void addStaticInfoRow(String label, String value) {
        addValueRow(label, value, false, null, null);
    }

    private TextView makeSmallActionButton(String text, boolean enabled) {
        TextView btn = new TextView(this);
        btn.setId(View.generateViewId());
        btn.setText(text);
        btn.setTextAppearance(R.style.TextAppearance_Crispy_CardLabel);
        btn.setGravity(Gravity.CENTER);
        btn.setBackgroundResource(R.drawable.crispy_button_bg);
        btn.setPadding(Math.round(12f * dp), Math.round(6f * dp), Math.round(12f * dp), Math.round(6f * dp));
        btn.setFocusable(enabled);
        btn.setClickable(enabled);
        btn.setAlpha(enabled ? 1f : 0.35f);
        return btn;
    }

    private void addHairline(LinearLayout parent) {
        View d = new View(this);
        d.setBackgroundResource(R.color.crispy_color_divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(1f * dp));
        lp.topMargin = Math.round(2f * dp);
        lp.bottomMargin = Math.round(2f * dp);
        parent.addView(d, lp);
    }

    private void focusActiveNavItem() {
        for (View nav : navItems) {
            if (nav.getTag() == activeSection) {
                nav.requestFocus();
                return;
            }
        }
    }

    private void focusFirstRightControl() {
        View first = findFirstFocusable(rightContent);
        if (first != null) first.requestFocus();
    }

    private static View findFirstFocusable(View root) {
        if (root.isFocusable() && root.getVisibility() == View.VISIBLE) return root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findFirstFocusable(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isDescendantOf(View child, ViewGroup ancestor) {
        View current = child;
        while (current != null) {
            if (current == ancestor) return true;
            if (current.getParent() instanceof View) current = (View) current.getParent();
            else break;
        }
        return false;
    }
}
