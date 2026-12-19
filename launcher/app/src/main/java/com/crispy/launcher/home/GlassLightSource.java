package com.crispy.launcher.home;

import android.graphics.Bitmap;

import com.crispy.launcher.settings.SettingsPrefsStore;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Shared per-screen light source backing CrispyGlassSurface, CrispyGlassDrawable,
 * and TaperedCarouselView.
 * Holds the pre-overlay blurred backdrop light bitmaps (prev/curr + crossfade progress),
 * fallback tint color when no backdrop art exists, and live glass preferences.
 */
public final class GlassLightSource {

    public interface Listener {
        void onGlassLightChanged();
    }

    private Bitmap prevLight;
    private Bitmap currLight;
    private float crossfadeProgress = 1f;
    private int fallbackColor = 0xFF1F2735;
    private int screenWidth = 1920;
    private int screenHeight = 1080;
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

    public void setScreenSize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (this.screenWidth == width && this.screenHeight == height) return;
        this.screenWidth = width;
        this.screenHeight = height;
        notifyListeners();
    }

    public int getScreenWidth() {
        return screenWidth;
    }

    public int getScreenHeight() {
        return screenHeight;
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

    public void setBackdropLight(Bitmap prev, Bitmap curr, float progress) {
        this.prevLight = (prev != null && !prev.isRecycled()) ? prev : null;
        this.currLight = (curr != null && !curr.isRecycled()) ? curr : null;
        this.crossfadeProgress = Math.max(0f, Math.min(1f, progress));
        notifyListeners();
    }

    public void setCrossfadeProgress(float progress) {
        float clamped = Math.max(0f, Math.min(1f, progress));
        if (Math.abs(this.crossfadeProgress - clamped) < 0.005f) return;
        this.crossfadeProgress = clamped;
        if (clamped >= 0.999f) {
            this.prevLight = null;
        }
        notifyListeners();
    }

    public void clearBackdropLight() {
        if (prevLight == null && currLight == null) return;
        prevLight = null;
        currLight = null;
        crossfadeProgress = 1f;
        notifyListeners();
    }

    public void setFallbackColor(int argb) {
        int opaque = 0xFF000000 | (argb & 0x00FFFFFF);
        if (this.fallbackColor == opaque) return;
        this.fallbackColor = opaque;
        notifyListeners();
    }

    public Bitmap getPrevLight() {
        return (prevLight != null && !prevLight.isRecycled()) ? prevLight : null;
    }

    public Bitmap getCurrLight() {
        return (currLight != null && !currLight.isRecycled()) ? currLight : null;
    }

    public float getCrossfadeProgress() {
        return crossfadeProgress;
    }

    public int getFallbackColor() {
        return fallbackColor;
    }

    private void notifyListeners() {
        for (Iterator<WeakReference<Listener>> it = listeners.iterator(); it.hasNext();) {
            Listener l = it.next().get();
            if (l == null) it.remove();
            else l.onGlassLightChanged();
        }
    }
}
