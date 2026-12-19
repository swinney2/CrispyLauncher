package com.crispy.launcher.search;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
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

import com.crispy.launcher.apps.AppCatalog;
import com.crispy.launcher.apps.AppPrefsStore;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameLibraryStore;
import com.crispy.launcher.games.LemuroidLauncher;
import com.crispy.launcher.home.CrispyGlassSurface;
import com.crispy.launcher.home.HomeItem;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Universal Search across installed Apps and scanned Games (Screen 08).
 * Uses Android TV's native IME/keyboard; never fakes voice search or unavailable provider indexing.
 */
public final class CrispySearchActivity extends Activity {

    private AppPrefsStore appPrefs;
    private GameLibraryStore gameStore;

    private List<HomeItem> allApps = new ArrayList<>();
    private List<GameEntry> allGames = new ArrayList<>();

    private EditText searchInput;
    private LinearLayout resultsList;
    private TextView resultsHeading;
    private float dp;
    private com.crispy.launcher.settings.SettingsPrefsStore glassSettings;
    private final com.crispy.launcher.home.GlassLightSource glassLight =
            new com.crispy.launcher.home.GlassLightSource();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        appPrefs = new AppPrefsStore(this);
        gameStore = new GameLibraryStore(this);

        allApps = AppCatalog.loadVisibleApps(this, appPrefs);
        allGames = gameStore.getAllGames();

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
        root.setBackgroundResource(R.color.crispy_color_bg);
        int padH = Math.round(48f * dp);
        int padV = Math.round(28f * dp);
        root.setPadding(padH, padV, padH, padV);

        // Header: Back + Search title
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        glassSettings = new com.crispy.launcher.settings.SettingsPrefsStore(this);
        glassLight.updateSettings(glassSettings);

        ImageButton btnBack = new ImageButton(this);
        btnBack.setId(View.generateViewId());
        btnBack.setImageResource(R.drawable.ic_crispy_back);
        CrispyGlassSurface.applyHeaderButton(btnBack, this, glassSettings, glassLight);
        btnBack.setContentDescription(getString(R.string.crispy_back));
        btnBack.setPadding(Math.round(9f * dp), Math.round(9f * dp), Math.round(9f * dp), Math.round(9f * dp));
        btnBack.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnBack.setFocusable(true);
        btnBack.setOnClickListener(v -> finish());
        header.addView(btnBack, new LinearLayout.LayoutParams(Math.round(38f * dp), Math.round(38f * dp)));

        TextView title = new TextView(this);
        title.setText(R.string.crispy_search);
        title.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Math.round(14f * dp);
        header.addView(title, tlp);
        root.addView(header);

        // Search input bar (uses system TV keyboard, no fake voice button)
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        CrispyGlassSurface.applyCardFrame(bar, this, glassSettings, glassLight);
        bar.setPadding(Math.round(16f * dp), Math.round(6f * dp), Math.round(16f * dp), Math.round(6f * dp));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(52f * dp));
        blp.topMargin = Math.round(18f * dp);

        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_crispy_search);
        bar.addView(searchIcon, new LinearLayout.LayoutParams(Math.round(20f * dp), Math.round(20f * dp)));

        searchInput = new EditText(this);
        searchInput.setId(View.generateViewId());
        searchInput.setHint(R.string.crispy_search_hint);
        searchInput.setHintTextColor(getResources().getColor(R.color.crispy_color_text_muted, null));
        searchInput.setTextColor(getResources().getColor(R.color.crispy_color_text_primary, null));
        searchInput.setTypeface(getResources().getFont(R.font.inter_regular));
        searchInput.setTextSize(16f);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setFocusable(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        ilp.leftMargin = Math.round(12f * dp);
        bar.addView(searchInput, ilp);
        root.addView(bar, blp);

        btnBack.setNextFocusDownId(searchInput.getId());
        searchInput.setNextFocusUpId(btnBack.getId());

        // Results panel
        LinearLayout resultsPanel = new LinearLayout(this);
        resultsPanel.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(resultsPanel, this, glassSettings, glassLight);
        int rPad = Math.round(18f * dp);
        resultsPanel.setPadding(rPad, rPad, rPad, rPad);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rlp.topMargin = Math.round(16f * dp);

        resultsHeading = new TextView(this);
        resultsHeading.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        resultsPanel.addView(resultsHeading);

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        sclp.topMargin = Math.round(12f * dp);

        resultsList = new LinearLayout(this);
        resultsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(resultsList);
        resultsPanel.addView(scroll, sclp);
        root.addView(resultsPanel, rlp);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateResults(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        setContentView(root);
    }

    private void updateResults(String query) {
        resultsList.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ROOT);

        List<View> rows = new ArrayList<>();
        // Matching games first
        for (GameEntry g : allGames) {
            if (q.isEmpty() || g.title.toLowerCase(Locale.ROOT).contains(q)
                    || g.platform.displayName.toLowerCase(Locale.ROOT).contains(q)) {
                rows.add(addResultRow(
                        g.title,
                        "Game \u00B7 " + g.platform.displayName,
                        getDrawable(g.platform.iconRes),
                        () -> LemuroidLauncher.launchGame(this, g, gameStore)
                ));
            }
        }
        // Matching apps
        for (HomeItem app : allApps) {
            if (q.isEmpty() || app.title.toLowerCase(Locale.ROOT).contains(q)) {
                Drawable copy = (app.icon != null && app.icon.getConstantState() != null)
                        ? app.icon.getConstantState().newDrawable(getResources()).mutate()
                        : app.icon;
                rows.add(addResultRow(
                        app.title,
                        "App",
                        copy,
                        () -> launchApp(app)
                ));
            }
        }

        if (rows.isEmpty()) {
            resultsHeading.setText("No matches");
            TextView empty = new TextView(this);
            empty.setText("No installed apps or scanned games match \"" + query.trim() + "\"");
            empty.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
            resultsList.addView(empty);
            return;
        }

        resultsHeading.setText(q.isEmpty()
                ? "Apps & Games (" + rows.size() + ")"
                : "Results (" + rows.size() + ")");

        searchInput.setNextFocusDownId(rows.get(0).getId());
        rows.get(0).setNextFocusUpId(searchInput.getId());
    }

    private View addResultRow(String title, String subtitle, Drawable icon, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setId(View.generateViewId());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        CrispyGlassSurface.applyMenuRow(row, this, glassSettings, glassLight);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(Math.round(14f * dp), Math.round(10f * dp), Math.round(14f * dp), Math.round(10f * dp));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(iv, new LinearLayout.LayoutParams(Math.round(28f * dp), Math.round(28f * dp)));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Math.round(14f * dp);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        t1.setMaxLines(1);
        textCol.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(subtitle);
        t2.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        t2.setMaxLines(1);
        textCol.addView(t2);

        row.addView(textCol, tlp);
        row.setOnClickListener(v -> onClick.run());

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = Math.round(4f * dp);
        resultsList.addView(row, rlp);
        return row;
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
