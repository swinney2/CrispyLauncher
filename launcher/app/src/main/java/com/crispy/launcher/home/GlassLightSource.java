package com.crispy.launcher.home;

import com.crispy.launcher.settings.SettingsPrefsStore;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Live glass preferences (Frosted glass toggle and Surface opacity) shared by every
 * CrispyGlassDrawable and the carousel on a screen, which redraw when they change.
 */
public final class GlassLightSource {

    public interface Listener {
        void onGlassLightChanged();
    }

    private boolean frostedEnabled = true;
    private int surfaceOpacityPct = 65;

    private final List<WeakReference<Listener>> listeners = new ArrayList<>();

    public void addListener(Listener listener) {
        if (listener == null) return;
        for (Iterator<WeakReference<Listener>> it = listeners.iterator(); it.hasNext();) {
            Listener existing = it.next().get();
            if (existing == null) it.remove();
            else if (existing == listener) return;
        }
        listeners.add(new WeakReference<>(listener));
    }

    public void removeListener(Listener listener) {
        if (listener == null) return;
        for (Iterator<WeakReference<Listener>> it = listeners.iterator(); it.hasNext();) {
            Listener existing = it.next().get();
            if (existing == null || existing == listener) it.remove();
        }
    }

    public void updateSettings(SettingsPrefsStore settings) {
        if (settings == null) return;
        boolean frosted = settings.isFrostedGlassEnabled();
        int opacity = settings.getSurfaceOpacity();
        if (this.frostedEnabled == frosted && this.surfaceOpacityPct == opacity) return;
        this.frostedEnabled = frosted;
        this.surfaceOpacityPct = opacity;
        notifyListeners();
    }

    public boolean isFrostedEnabled() {
        return frostedEnabled;
    }

    public int getSurfaceOpacityPct() {
        return surfaceOpacityPct;
    }

    private void notifyListeners() {
        for (Iterator<WeakReference<Listener>> it = listeners.iterator(); it.hasNext();) {
            Listener l = it.next().get();
            if (l == null) it.remove();
            else l.onGlassLightChanged();
        }
    }
}
