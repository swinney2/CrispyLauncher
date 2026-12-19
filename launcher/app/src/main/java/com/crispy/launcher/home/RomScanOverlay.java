package com.crispy.launcher.home;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.crispy.launcher.games.ConsolePlatform;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameLibraryStore;
import com.crispy.launcher.games.RomScanner;
import com.crispy.launcher.games.RomStorageDiscovery;
import com.crispy.launcher.media.ArtPreloader;
import com.gathin.tvhome.R;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;

/**
 * In-place Home ROM scan overlay triggered from the "Scan for games" tile at the end of the
 * Games carousel. Scans internal storage ROMs AND any mounted removable USB drives automatically.
 */
public final class RomScanOverlay {

    public interface Callback {
        void onScanFinished();
        void onDismissed();
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup mainContent;
    private final GameLibraryStore gameStore;
    private final Callback callback;
    private final float dp;

    private boolean showing = false;
    private RomScanner activeScanner;

    public RomScanOverlay(
            Activity activity,
            FrameLayout overlayHost,
            ViewGroup mainContent,
            GameLibraryStore gameStore,
            Callback callback
    ) {
        this.activity = activity;
        this.overlayHost = overlayHost;
        this.mainContent = mainContent;
        this.gameStore = gameStore;
        this.callback = callback;
        this.dp = activity.getResources().getDisplayMetrics().density;
    }

    public boolean isShowing() {
        return showing;
    }

    public void startScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(intent);
                Toast.makeText(activity, "Allow file access for CrispyLauncher, then press Back and scan again", Toast.LENGTH_LONG).show();
            } catch (RuntimeException e) {
                Toast.makeText(activity, "Storage access is required to scan for games", Toast.LENGTH_LONG).show();
            }
            return;
        }

        List<File> roots = RomStorageDiscovery.discoverScanRoots(activity);
        if (roots.isEmpty()) {
            File ext = Environment.getExternalStorageDirectory();
            if (ext != null && ext.exists()) roots.add(ext);
        }
        String label = RomStorageDiscovery.describeScanRoots(roots);

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(22f * dp);
        panel.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        panel.setLayoutParams(lp);

        TextView title = new TextView(activity);
        title.setText(R.string.crispy_scanning_games);
        title.setTextAppearance(R.style.TextAppearance_Crispy_HeroTitle);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Math.round(10f * dp);
        panel.addView(title, tlp);

        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(ColorStateList.valueOf(0xFFA8C8FF));
        GradientDrawable track = new GradientDrawable();
        track.setColor(0xFF1C2030);
        track.setCornerRadius(6f * dp);
        GradientDrawable ribbon = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xFFD97671, 0xFFE2B88A, 0xFF9D83E0, 0xFF78B9EB, 0xFF8AD3BA});
        ribbon.setCornerRadius(6f * dp);
        LayerDrawable progress = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                track, new ClipDrawable(ribbon, Gravity.START, ClipDrawable.HORIZONTAL)});
        progress.setId(0, android.R.id.background);
        progress.setId(1, android.R.id.progress);
        bar.setProgressDrawable(progress);

        TextView progressText = new TextView(activity);
        progressText.setText(activity.getString(R.string.crispy_preparing_scan) + " · " + label);
        progressText.setGravity(Gravity.CENTER);
        progressText.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Math.round(8f * dp);
        panel.addView(progressText, plp);

        TextView countsText = new TextView(activity);
        countsText.setText("0 matched  \u00B7  0 need review  \u00B7  0 skipped");
        countsText.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        countsText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.topMargin = Math.round(16f * dp);
        panel.addView(countsText, ctlp);

        TextView actionBtn = new TextView(activity);
        actionBtn.setId(View.generateViewId());
        actionBtn.setText(R.string.crispy_cancel_scan);
        actionBtn.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        OneLightPanelLayout.styleAction(actionBtn, true);
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setPadding(Math.round(24f * dp), Math.round(10f * dp), Math.round(24f * dp), Math.round(10f * dp));
        actionBtn.setFocusable(true);
        actionBtn.setNextFocusLeftId(actionBtn.getId());
        actionBtn.setNextFocusRightId(actionBtn.getId());
        actionBtn.setNextFocusUpId(actionBtn.getId());
        actionBtn.setNextFocusDownId(actionBtn.getId());
        actionBtn.setOnClickListener(v -> {
            if (activeScanner != null) {
                activeScanner.cancel();
            } else {
                dismiss();
                if (callback != null) callback.onScanFinished();
            }
        });
        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0xFF101116);
        scrim.setClickable(true);
        OneLightGlowLayerView glow = new OneLightGlowLayerView(activity);
        scrim.addView(glow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scrim.addView(panel);
        LinearLayout bottom = new LinearLayout(activity);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bottomParams.bottomMargin = Math.round(14f * dp);
        LinearLayout consoles = new LinearLayout(activity);
        consoles.setGravity(Gravity.CENTER);
        consoles.setVisibility(View.GONE);
        bottom.addView(consoles, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44f * dp)));
        int barMargin = Math.round(48f * dp);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(12f * dp));
        barParams.setMarginStart(barMargin);
        barParams.setMarginEnd(barMargin);
        barParams.bottomMargin = Math.round(18f * dp);
        bottom.addView(bar, barParams);
        bottom.addView(actionBtn);
        scrim.addView(bottom, bottomParams);
        scrim.addOnLayoutChangeListener((view, left, top, right, end,
                oldLeft, oldTop, oldRight, oldEnd) -> {
            if (end - top != oldEnd - oldTop) panel.setTranslationY((end - top) * 0.19f);
        });
        actionBtn.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus) glow.focusOn(view, OneLightGlowDrawable.Preset.SMALL, 0xFFA8C8FF);
        });

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        mainContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        showing = true;
        actionBtn.post(actionBtn::requestFocus);

        RomScanner scanner = new RomScanner();
        activeScanner = scanner;
        scanner.scanFolders(activity, roots, gameStore, new RomScanner.Listener() {
            @Override
            public void onProgress(RomScanner.Progress p) {
                if (!showing || activeScanner != scanner) return;
                if (p.totalFiles > 0) {
                    bar.setIndeterminate(false);
                    bar.setMax(p.totalFiles);
                    bar.setProgress(p.scannedFiles);
                    progressText.setText(String.format(Locale.US, "%,d of %,d files · %s",
                            p.scannedFiles, p.totalFiles, label));
                }
                countsText.setText(String.format(Locale.US, "%d matched  \u00B7  %d need review  \u00B7  %d skipped",
                        p.matchedCount, p.reviewCount, p.skippedCount));
            }

            @Override
            public void onFinished(RomScanner.Progress finalP, List<GameEntry> matched, boolean cancelled) {
                if (!showing || activeScanner != scanner) return;
                onProgress(finalP);
                activeScanner = null;
                if (matched != null && !matched.isEmpty()) {
                    ArtPreloader.warmLibraryInBackground(activity, matched);
                    Set<ConsolePlatform> found = new LinkedHashSet<>();
                    for (GameEntry game : matched) found.add(game.platform);
                    for (ConsolePlatform platform : found) {
                        ImageView icon = new ImageView(activity);
                        icon.setImageResource(platform.iconRes);
                        icon.setContentDescription(platform.displayName);
                        icon.setColorFilter(platform.glowColor != 0 ? platform.glowColor : 0xFFA8C8FF);
                        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                                0, Math.round(32f * dp), 1f);
                        consoles.addView(icon, iconParams);
                    }
                    consoles.setVisibility(View.VISIBLE);
                }
                title.setText(cancelled ? R.string.crispy_scan_cancelled : R.string.crispy_scan_complete);
                if (finalP.totalFiles == 0 && !cancelled) {
                    bar.setIndeterminate(false);
                    bar.setMax(1);
                    bar.setProgress(1);
                    progressText.setText("No ROM files found in " + label);
                }
                actionBtn.setText(R.string.crispy_done);
                actionBtn.requestFocus();
            }
        });
    }

    public void dismiss() {
        if (!showing) return;
        if (activeScanner != null) {
            activeScanner.cancel();
            activeScanner = null;
        }
        showing = false;
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        mainContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (callback != null) callback.onDismissed();
    }
}
