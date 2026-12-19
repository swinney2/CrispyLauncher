package com.crispy.launcher.home;

import android.app.Activity;
import android.content.Intent;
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

import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameLibraryStore;
import com.crispy.launcher.games.RomScanner;
import com.crispy.launcher.games.RomStorageDiscovery;
import com.crispy.launcher.media.ArtPreloader;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.io.File;
import java.util.List;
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
    private GlassLightSource glassLightSource;

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }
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
        CrispyGlassSurface.applyPanel(panel, activity, new SettingsPrefsStore(activity), glassLightSource);
        int pad = Math.round(22f * dp);
        panel.setPadding(pad, pad, pad, pad);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.round(480f * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        panel.setLayoutParams(lp);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_console_games);
        panel.addView(icon, new LinearLayout.LayoutParams(Math.round(44f * dp), Math.round(44f * dp)));

        TextView title = new TextView(activity);
        title.setText(R.string.crispy_scanning_games);
        title.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Math.round(10f * dp);
        panel.addView(title, tlp);

        TextView source = new TextView(activity);
        source.setText(label);
        source.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        panel.addView(source);

        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(8f * dp));
        blp.topMargin = Math.round(18f * dp);
        panel.addView(bar, blp);

        TextView progressText = new TextView(activity);
        progressText.setText(R.string.crispy_preparing_scan);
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
        CrispyGlassSurface.applyButton(actionBtn, activity, new SettingsPrefsStore(activity), glassLightSource);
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
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.topMargin = Math.round(20f * dp);
        panel.addView(actionBtn, ablp);

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0xB3000000);
        scrim.setClickable(true);
        scrim.addView(panel);

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        mainContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        showing = true;
        actionBtn.post(actionBtn::requestFocus);

        activeScanner = new RomScanner();
        activeScanner.scanFolders(activity, roots, gameStore, new RomScanner.Listener() {
            @Override
            public void onProgress(RomScanner.Progress p) {
                if (!showing) return;
                if (p.totalFiles > 0) {
                    bar.setIndeterminate(false);
                    bar.setMax(p.totalFiles);
                    bar.setProgress(p.scannedFiles);
                    int pct = Math.round(100f * p.scannedFiles / p.totalFiles);
                    progressText.setText(String.format(Locale.US, "%d of %d files scanned (%d%%)",
                            p.scannedFiles, p.totalFiles, pct));
                }
                countsText.setText(String.format(Locale.US, "%d matched  \u00B7  %d need review  \u00B7  %d skipped",
                        p.matchedCount, p.reviewCount, p.skippedCount));
            }

            @Override
            public void onFinished(RomScanner.Progress finalP, List<GameEntry> matched, boolean cancelled) {
                activeScanner = null;
                if (matched != null && !matched.isEmpty()) {
                    ArtPreloader.warmLibraryInBackground(activity, matched);
                }
                if (!showing) return;
                onProgress(finalP);
                title.setText(cancelled ? R.string.crispy_scan_cancelled : R.string.crispy_scan_complete);
                if (finalP.totalFiles == 0) {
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
