package com.crispy.launcher.home;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.gathin.tvhome.R;

/**
 * Anchored Wi-Fi quick status popover (Screen 13).
 * Displays only truthful connection/availability state (never fake SSIDs or lists)
 * and hands off network configuration to Android TV system settings.
 * Back closes the popover and returns focus strictly to the Wi-Fi header button.
 */
public final class WifiQuickPanelOverlay {

    public interface Callback {
        void onDismissed();
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup backgroundContent;
    private final Callback callback;
    private final float dp;
    private GlassLightSource glassLightSource;

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }

    private boolean showing = false;

    public WifiQuickPanelOverlay(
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

    public void show() {
        dismissInternal(false);
        showing = true;

        NetworkStatus status = readNetworkStatus(activity);

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x66000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        CrispyGlassSurface.applyPanel(panel, activity, new com.crispy.launcher.settings.SettingsPrefsStore(activity), glassLightSource);
        int pad = Math.round(18f * dp);
        panel.setPadding(pad, pad, pad, Math.round(16f * dp));

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                Math.round(310f * dp), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP);
        plp.topMargin = Math.round(78f * dp);
        plp.rightMargin = Math.round(48f * dp);
        scrim.addView(panel, plp);

        // Header: Wi-Fi icon + "Network" / "Wi-Fi"
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, Math.round(12f * dp));

        ImageView headerIcon = new ImageView(activity);
        headerIcon.setImageResource(R.drawable.ic_crispy_wifi);
        header.addView(headerIcon, new LinearLayout.LayoutParams(Math.round(22f * dp), Math.round(22f * dp)));

        TextView headerTitle = new TextView(activity);
        headerTitle.setText(status.headerTitle);
        headerTitle.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = Math.round(12f * dp);
        header.addView(headerTitle, hlp);
        panel.addView(header);

        addDivider(panel);

        // Primary connection info
        TextView primaryLine = new TextView(activity);
        primaryLine.setText(status.primaryLine);
        primaryLine.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        panel.addView(primaryLine);

        TextView secondaryLine = new TextView(activity);
        secondaryLine.setText(status.secondaryLine);
        secondaryLine.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(4f * dp);
        slp.bottomMargin = Math.round(12f * dp);
        panel.addView(secondaryLine, slp);

        addDivider(panel);

        // Action row: Network settings >
        LinearLayout settingsBtn = new LinearLayout(activity);
        settingsBtn.setId(View.generateViewId());
        settingsBtn.setOrientation(LinearLayout.HORIZONTAL);
        settingsBtn.setGravity(Gravity.CENTER_VERTICAL);
        CrispyGlassSurface.applyMenuRow(settingsBtn, activity, new com.crispy.launcher.settings.SettingsPrefsStore(activity), glassLightSource);
        settingsBtn.setFocusable(true);
        settingsBtn.setClickable(true);
        settingsBtn.setPadding(Math.round(12f * dp), 0, Math.round(12f * dp), 0);

        ImageView gear = new ImageView(activity);
        gear.setImageResource(R.drawable.ic_crispy_settings);
        settingsBtn.addView(gear, new LinearLayout.LayoutParams(Math.round(20f * dp), Math.round(20f * dp)));

        TextView btnLabel = new TextView(activity);
        btnLabel.setText(R.string.crispy_network_settings);
        btnLabel.setTextAppearance(R.style.TextAppearance_Crispy_Body);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = Math.round(12f * dp);
        settingsBtn.addView(btnLabel, blp);

        TextView chevron = new TextView(activity);
        chevron.setText("\u203A");
        chevron.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        settingsBtn.addView(chevron);

        settingsBtn.setNextFocusLeftId(settingsBtn.getId());
        settingsBtn.setNextFocusRightId(settingsBtn.getId());
        settingsBtn.setNextFocusUpId(settingsBtn.getId());
        settingsBtn.setNextFocusDownId(settingsBtn.getId());
        settingsBtn.setOnClickListener(v -> {
            dismiss();
            openWifiSettings();
        });
        settingsBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            return false;
        });

        panel.addView(settingsBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44f * dp)));

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        settingsBtn.post(settingsBtn::requestFocus);
    }

    public void dismiss() {
        dismissInternal(true);
    }

    private void dismissInternal(boolean notify) {
        if (!showing) return;
        showing = false;
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (notify && callback != null) callback.onDismissed();
    }

    private void addDivider(LinearLayout parent) {
        View d = new View(activity);
        d.setBackgroundResource(R.color.crispy_color_divider);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(1f * dp));
        dlp.bottomMargin = Math.round(12f * dp);
        parent.addView(d, dlp);
    }

    private void openWifiSettings() {
        Intent intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
        if (activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
            activity.startActivity(intent);
        } else {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private static final class NetworkStatus {
        final String headerTitle;
        final String primaryLine;
        final String secondaryLine;

        NetworkStatus(String headerTitle, String primaryLine, String secondaryLine) {
            this.headerTitle = headerTitle;
            this.primaryLine = primaryLine;
            this.secondaryLine = secondaryLine;
        }
    }

    @SuppressWarnings("deprecation")
    private static NetworkStatus readNetworkStatus(Context context) {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return new NetworkStatus("Network", "Status unavailable", "Open system settings to configure");
        }
        Network active = cm.getActiveNetwork();
        NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
        if (caps == null) {
            return new NetworkStatus("Wi-Fi", "Offline", "No active network connection");
        }

        boolean validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        String internetText = validated ? "Internet connected" : "Connected (no internet check)";

        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
            return new NetworkStatus("Ethernet", "Wired connection", internetText);
        }
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            String ssidLabel = "Wi-Fi connected";
            String signalLabel = "";
            try {
                WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    WifiInfo info = wm.getConnectionInfo();
                    if (info != null) {
                        String rawSsid = info.getSSID();
                        if (rawSsid != null && !rawSsid.isEmpty()
                                && !"<unknown ssid>".equalsIgnoreCase(rawSsid)
                                && !"\"<unknown ssid>\"".equalsIgnoreCase(rawSsid)) {
                            ssidLabel = rawSsid.replace("\"", "");
                        }
                        int level = WifiManager.calculateSignalLevel(info.getRssi(), 4);
                        if (level >= 3) signalLabel = "Strong signal";
                        else if (level == 2) signalLabel = "Good signal";
                        else if (level == 1) signalLabel = "Fair signal";
                        else signalLabel = "Weak signal";
                    }
                }
            } catch (SecurityException ignored) {
            }
            String sub = signalLabel.isEmpty() ? internetText : signalLabel + " \u00B7 " + internetText;
            return new NetworkStatus("Wi-Fi", ssidLabel, sub);
        }
        return new NetworkStatus("Network", "Connected", internetText);
    }
}
