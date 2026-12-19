package com.crispy.launcher.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.home.CrispyGlassSurface;
import com.crispy.launcher.home.HomeRow;
import com.crispy.launcher.media.BackdropLook;
import com.crispy.launcher.media.SteamGridDbKeyStore;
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
 * - Right pane: live-persisting controls with single crisp focus ring, click-to-adjust mode
 *   for value controls (OK to enter, Left/Right to adjust in-place, OK or Back to exit),
 *   and predictable Back behavior.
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
    private final com.crispy.launcher.home.GlassLightSource glassLightSource =
            new com.crispy.launcher.home.GlassLightSource();

    private LinearLayout leftNav;
    private LinearLayout rightContent;
    private TextView rightHeading;
    private final List<View> navItems = new ArrayList<>();
    private Section activeSection = Section.APPEARANCE;

    /** Currently active click-to-adjust row (null when browsing normally). */
    private AdjustableRow activeAdjustRow = null;
    private final List<AdjustableRow> appearanceAdjustRows = new ArrayList<>();

    private Typeface interRegular;
    private Typeface interBold;
    private int colorPrimary;
    private int colorSecondary;
    private int colorMuted;
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SteamGridDbKeyStore.importPendingKeyIfPresent(this);
        dp = getResources().getDisplayMetrics().density;
        interRegular = getResources().getFont(R.font.inter_regular);
        interBold = getResources().getFont(R.font.inter_bold);
        colorPrimary = getResources().getColor(R.color.crispy_color_text_primary, null);
        colorSecondary = getResources().getColor(R.color.crispy_color_text_secondary, null);
        colorMuted = getResources().getColor(R.color.crispy_color_text_muted, null);

        settingsStore = new SettingsPrefsStore(this);
        appPrefs = new AppPrefsStore(this);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        glassLightSource.setScreenSize(dm.widthPixels, dm.heightPixels);
        glassLightSource.updateSettings(settingsStore);

        buildRootUi();
        selectSection(Section.APPEARANCE, -1);
        if (!navItems.isEmpty()) {
            navItems.get(0).post(navItems.get(0)::requestFocus);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (activeAdjustRow != null) {
                activeAdjustRow.exitAdjustMode();
                return true;
            }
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

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageButton btnBack = new ImageButton(this);
        btnBack.setId(View.generateViewId());
        btnBack.setImageResource(R.drawable.ic_crispy_back);
        CrispyGlassSurface.applyHeaderButton(btnBack, this, settingsStore, glassLightSource);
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

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        blp.topMargin = Math.round(20f * dp);

        leftNav = new LinearLayout(this);
        leftNav.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(leftNav, this, settingsStore, glassLightSource);
        int navPad = Math.round(14f * dp);
        leftNav.setPadding(navPad, navPad, navPad, navPad);
        body.addView(leftNav, new LinearLayout.LayoutParams(Math.round(250f * dp), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout rightPane = new LinearLayout(this);
        rightPane.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(rightPane, this, settingsStore, glassLightSource);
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
            CrispyGlassSurface.applyFilterPill(row, this, settingsStore, glassLightSource);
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
                    selectSection(section, -1);
                }
            });
            row.setOnClickListener(v -> {
                if (activeSection != section) selectSection(section, 0);
                else focusRightControlAt(0);
            });
            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    focusRightControlAt(0);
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

    private void selectSection(Section section, int focusRightIndex) {
        if (activeAdjustRow != null) {
            activeAdjustRow.exitAdjustMode();
        }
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
        appearanceAdjustRows.clear();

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

        if (focusRightIndex >= 0) {
            focusRightControlAt(focusRightIndex);
        }
    }

    // ---- Section 1: Appearance (Click OK to adjust value, Left/Right to change, OK/Back to finish)

    private void renderAppearanceSection() {
        boolean glassOn = settingsStore.isFrostedGlassEnabled();
        addToggleOrActionRow("Frosted glass", glassOn ? "On" : "Off", true, () -> {
            settingsStore.setFrostedGlassEnabled(!settingsStore.isFrostedGlassEnabled());
            glassLightSource.updateSettings(settingsStore);
            selectSection(Section.APPEARANCE, 0);
        });

        addAdjustableRow(
                "Surface opacity",
                glassOn,
                () -> settingsStore.isFrostedGlassEnabled()
                        ? settingsStore.getSurfaceOpacity() + "%"
                        : settingsStore.getSurfaceOpacity() + "% (Glass off)",
                delta -> {
                    settingsStore.setSurfaceOpacity(settingsStore.getSurfaceOpacity() + delta * 5);
                    glassLightSource.updateSettings(settingsStore);
                }
        );

        addAdjustableRow(
                "Look",
                true,
                () -> settingsStore.getBackdropLook().label,
                delta -> {
                    BackdropLook next = delta > 0
                            ? settingsStore.getBackdropLook().next()
                            : settingsStore.getBackdropLook().prev();
                    settingsStore.setBackdropLook(next);
                    for (AdjustableRow adj : appearanceAdjustRows) {
                        adj.refreshText();
                    }
                }
        );

        addAdjustableRow(
                "Backdrop blur",
                true,
                () -> settingsStore.getBackdropBlur().label,
                delta -> {
                    SettingsPrefsStore.BlurLevel next = delta > 0
                            ? settingsStore.getBackdropBlur().next()
                            : settingsStore.getBackdropBlur().prev();
                    settingsStore.setBackdropBlur(next);
                }
        );

        addAdjustableRow(
                "Backdrop brightness",
                true,
                () -> settingsStore.getBackdropBrightness() + "%",
                delta -> settingsStore.setBackdropBrightness(settingsStore.getBackdropBrightness() + delta * 5)
        );

        addAdjustableRow(
                "Bloom",
                true,
                () -> settingsStore.getBackdropBloom() + "%",
                delta -> settingsStore.setBackdropBloom(settingsStore.getBackdropBloom() + delta * 10)
        );

        addAdjustableRow(
                "Color",
                true,
                () -> settingsStore.getBackdropColor() + "%",
                delta -> settingsStore.setBackdropColor(settingsStore.getBackdropColor() + delta * 10)
        );

        addAdjustableRow(
                "Edge fade",
                true,
                () -> settingsStore.getBackdropEdgeFade() + "%",
                delta -> settingsStore.setBackdropEdgeFade(settingsStore.getBackdropEdgeFade() + delta * 5)
        );

        boolean statusBar = settingsStore.isStatusBarShown();
        int statusIdx = glassOn ? 8 : 7;
        addToggleOrActionRow("Show status bar", statusBar ? "On" : "Off", true, () -> {
            settingsStore.setStatusBarShown(!settingsStore.isStatusBarShown());
            selectSection(Section.APPEARANCE, statusIdx);
        });

        addToggleOrActionRow("Live backdrop preview", "\u203A", true, () -> {
            Intent preview = new Intent(this, com.gathin.tvhome.MainActivity.class);
            preview.putExtra(com.gathin.tvhome.MainActivity.EXTRA_OPEN_BACKDROP_PREVIEW, true);
            preview.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(preview);
            finish();
        });

        String sgdbDisplay = SteamGridDbKeyStore.hasKey(this)
                ? SteamGridDbKeyStore.maskedKey(this)
                : "Not set";
        int sgdbIdx = statusIdx + 2;
        addToggleOrActionRow("SteamGridDB API key", sgdbDisplay, true,
                () -> showSteamGridDbKeyDialog(sgdbIdx));
    }

    private void showSteamGridDbKeyDialog(int restoreFocusIndex) {
        boolean hasExisting = SteamGridDbKeyStore.hasKey(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20f * dp);
        container.setPadding(pad, Math.round(12f * dp), pad, Math.round(4f * dp));

        TextView msg = new TextView(this);
        msg.setText(hasExisting
                ? "Current key: " + SteamGridDbKeyStore.maskedKey(this)
                        + "\nEnter a new SteamGridDB API key to replace it, or choose Remove."
                : "Enter a SteamGridDB API key to enable extra artwork choices in the Artwork Picker.");
        msg.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        msg.setTextColor(colorSecondary);
        container.addView(msg);

        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("Enter new API key");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(colorMuted);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Math.round(12f * dp);
        container.addView(input, ilp);

        AlertDialog.Builder builder = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("SteamGridDB API key")
                .setView(container)
                .setPositiveButton("Save", (d, w) -> {
                    String entered = input.getText() == null ? "" : input.getText().toString().trim();
                    if (!entered.isEmpty()) {
                        SteamGridDbKeyStore.setKey(this, entered);
                        Toast.makeText(this, "SteamGridDB API key saved", Toast.LENGTH_SHORT).show();
                    }
                    selectSection(Section.APPEARANCE, restoreFocusIndex);
                })
                .setNegativeButton("Cancel", (d, w) -> selectSection(Section.APPEARANCE, restoreFocusIndex))
                .setOnCancelListener(d -> selectSection(Section.APPEARANCE, restoreFocusIndex));

        if (hasExisting) {
            builder.setNeutralButton("Remove", (d, w) -> {
                SteamGridDbKeyStore.clearKey(this);
                Toast.makeText(this, "SteamGridDB API key removed", Toast.LENGTH_SHORT).show();
                selectSection(Section.APPEARANCE, restoreFocusIndex);
            });
        }
        builder.show();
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

            TextView btnUp = makeSmallActionButton("\u2191", index > 0);
            btnUp.setOnClickListener(v -> {
                List<HomeRow> next = SettingsPrefsStore.moveRow(settingsStore.getRowOrder(), index, -1);
                settingsStore.saveRowOrder(next);
                selectSection(Section.HOME_SCREEN, 0);
            });
            line.addView(btnUp);

            TextView btnDown = makeSmallActionButton("\u2193", index < order.size() - 1);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Math.round(8f * dp);
            btnDown.setOnClickListener(v -> {
                List<HomeRow> next = SettingsPrefsStore.moveRow(settingsStore.getRowOrder(), index, 1);
                settingsStore.saveRowOrder(next);
                selectSection(Section.HOME_SCREEN, 0);
            });
            line.addView(btnDown, dlp);

            TextView btnVis = makeSmallActionButton(visible ? "Visible" : "Hidden", true);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    Math.round(84f * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.leftMargin = Math.round(12f * dp);
            btnVis.setOnClickListener(v -> {
                boolean ok = settingsStore.setRowVisible(row, !visible);
                if (!ok) {
                    Toast.makeText(this, "At least one Home row must stay visible", Toast.LENGTH_SHORT).show();
                } else {
                    selectSection(Section.HOME_SCREEN, 0);
                }
            });
            line.addView(btnVis, vlp);

            rightContent.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addHairline(rightContent);
        }

        addToggleOrActionRow("Reset to default", "", true, () -> {
            settingsStore.resetRowsToDefault();
            Toast.makeText(this, "Home rows reset to default", Toast.LENGTH_SHORT).show();
            selectSection(Section.HOME_SCREEN, 0);
        });
    }

    // ---- Section 3: Hidden apps ------------------------------------------------------------------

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
            addToggleOrActionRow(label, "Unhide", true, () -> {
                appPrefs.unhideApp(pkg);
                Toast.makeText(this, "Restored to Apps", Toast.LENGTH_SHORT).show();
                selectSection(Section.HIDDEN_APPS, 0);
            });
        }
    }

    // ---- Section 4: About ------------------------------------------------------------------------

    private void renderAboutSection() {
        addToggleOrActionRow("Launcher", "CrispyLauncher", false, null);
        addToggleOrActionRow("Package ID", getPackageName(), false, null);
        addToggleOrActionRow("Credits", "Forked from CleanYourTV & macdock (MIT License)", false, null);

        addToggleOrActionRow("Android TV System Settings", "\u203A", true, () -> {
            Intent intent = new Intent(Settings.ACTION_SETTINGS);
            if (getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                startActivity(intent);
            } else {
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ---- Row builders ----------------------------------------------------------------------------

    private interface ValueSupplier {
        String get();
    }

    private interface StepHandler {
        void onStep(int delta);
    }

    /**
     * Click-to-adjust setting row:
     * - Browsing mode: Up/Down moves between rows, Left returns to left nav, OK enters adjust mode.
     * - Adjust mode: shows "◄ value ►", Left/Right changes value in-place without losing focus,
     *   Up/Down are locked, OK or Back exits adjust mode back to browsing on the same row.
     */
    private final class AdjustableRow {
        final LinearLayout row;
        final TextView valueTv;
        final ValueSupplier valueSupplier;
        final StepHandler stepHandler;
        boolean adjusting = false;

        AdjustableRow(String label, boolean enabled, ValueSupplier valueSupplier, StepHandler stepHandler) {
            this.valueSupplier = valueSupplier;
            this.stepHandler = stepHandler;

            row = new LinearLayout(CrispySettingsActivity.this);
            row.setId(View.generateViewId());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            CrispyGlassSurface.applyMenuRow(row, CrispySettingsActivity.this, settingsStore, glassLightSource);
            row.setFocusable(enabled);
            row.setClickable(enabled);
            row.setPadding(Math.round(14f * dp), Math.round(12f * dp), Math.round(14f * dp), Math.round(12f * dp));

            TextView labelTv = new TextView(CrispySettingsActivity.this);
            labelTv.setText(label);
            labelTv.setTextAppearance(R.style.TextAppearance_Crispy_Body);
            labelTv.setTextColor(enabled ? colorPrimary : colorMuted);
            row.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            valueTv = new TextView(CrispySettingsActivity.this);
            valueTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
            valueTv.setTextColor(enabled ? colorSecondary : colorMuted);
            row.addView(valueTv);
            appearanceAdjustRows.add(this);
            refreshText();

            if (enabled) {
                row.setOnClickListener(v -> {
                    if (adjusting) exitAdjustMode();
                    else enterAdjustMode();
                });
                row.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                    if (adjusting) {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            stepHandler.onStep(-1);
                            refreshText();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            stepHandler.onStep(1);
                            refreshText();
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
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            focusActiveNavItem();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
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
            String val = valueSupplier.get();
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

    private void addAdjustableRow(String label, boolean enabled, ValueSupplier supplier, StepHandler stepHandler) {
        AdjustableRow adj = new AdjustableRow(label, enabled, supplier, stepHandler);
        rightContent.addView(adj.row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addHairline(rightContent);
    }

    private void addToggleOrActionRow(String label, String value, boolean enabled, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        CrispyGlassSurface.applyMenuRow(row, this, settingsStore, glassLightSource);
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
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                        focusActiveNavItem();
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return true;
                    }
                }
                return false;
            });
        }

        rightContent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addHairline(rightContent);
    }

    private TextView makeSmallActionButton(String text, boolean enabled) {
        TextView btn = new TextView(this);
        btn.setId(View.generateViewId());
        btn.setText(text);
        btn.setTextAppearance(R.style.TextAppearance_Crispy_CardLabel);
        btn.setGravity(Gravity.CENTER);
        CrispyGlassSurface.applyButton(btn, this, settingsStore, glassLightSource);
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

    private void focusRightControlAt(int targetIndex) {
        List<View> focusables = new ArrayList<>();
        collectFocusables(rightContent, focusables);
        if (focusables.isEmpty()) return;
        int idx = Math.max(0, Math.min(targetIndex, focusables.size() - 1));
        View target = focusables.get(idx);
        target.post(target::requestFocus);
    }

    private static void collectFocusables(View root, List<View> out) {
        if (root.isFocusable() && root.getVisibility() == View.VISIBLE) {
            out.add(root);
            return;
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectFocusables(vg.getChildAt(i), out);
            }
        }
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
