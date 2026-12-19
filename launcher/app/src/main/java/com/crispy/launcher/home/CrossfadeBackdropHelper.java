package com.crispy.launcher.home;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.crispy.launcher.media.BackdropBlurRenderer;
import com.crispy.launcher.media.BackdropParams;

/**
 * Debounced (180ms) two-layer cross-fading (260ms) atmospheric backdrop controller.
 * Always displays filtered backdrop bitmaps at full 1.0 alpha — brightness and contrast
 * are baked into the filter and dark overlay rather than ImageView alpha.
 * Drives GlassLightSource in exact lockstep with the backdrop crossfade.
 */
public final class CrossfadeBackdropHelper {

    private static final long DEBOUNCE_MS = 180L;
    private static final long CROSSFADE_MS = 260L;

    private final ImageView backLayer;
    private final ImageView frontLayer;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private GlassLightSource glassLightSource;
    private ValueAnimator fadeAnimator;
    private Runnable pendingDebounce;
    private String activeKey = "";
    private String pendingKey = "";

    public CrossfadeBackdropHelper(ImageView backLayer, ImageView frontLayer) {
        this.backLayer = backLayer;
        this.frontLayer = frontLayer;
    }

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }

    public void update(String key, Bitmap sourceBitmap, BackdropParams params, boolean enabled, boolean immediate) {
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
        if (!enabled || sourceBitmap == null || sourceBitmap.isRecycled() || params == null) {
            pendingKey = "";
            activeKey = "";
            cancelAnimator();
            final float startFront = frontLayer.getAlpha();
            final float startBack = backLayer.getAlpha();
            if (glassLightSource != null) {
                glassLightSource.clearBackdropLight();
            }
            if (startFront < 0.01f && startBack < 0.01f) {
                frontLayer.setAlpha(0f);
                backLayer.setAlpha(0f);
                return;
            }
            fadeAnimator = ValueAnimator.ofFloat(1f, 0f);
            fadeAnimator.setDuration(CROSSFADE_MS);
            fadeAnimator.addUpdateListener(anim -> {
                float a = (Float) anim.getAnimatedValue();
                frontLayer.setAlpha(startFront * a);
                backLayer.setAlpha(startBack * a);
            });
            fadeAnimator.start();
            return;
        }

        final String expectedKey = BackdropBlurRenderer.cacheKey(key, sourceBitmap, params);
        pendingKey = expectedKey;

        if (expectedKey.equals(activeKey)) {
            if (frontLayer.getAlpha() < 0.99f) {
                cancelAnimator();
                frontLayer.setAlpha(1f);
                backLayer.setAlpha(0f);
                if (glassLightSource != null) {
                    glassLightSource.setCrossfadeProgress(1f);
                }
            }
            return;
        }

        Runnable task = () -> BackdropBlurRenderer.render(key, sourceBitmap, params, (cacheKey, blurred) -> {
            if (!expectedKey.equals(pendingKey) || !expectedKey.equals(cacheKey)
                    || blurred == null || blurred.isRecycled()) {
                return;
            }
            crossfadeTo(blurred, expectedKey);
        });

        if (immediate) {
            task.run();
        } else {
            pendingDebounce = task;
            handler.postDelayed(task, DEBOUNCE_MS);
        }
    }

    public void cancel() {
        pendingKey = "";
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
        cancelAnimator();
    }

    private void cancelAnimator() {
        if (fadeAnimator != null) {
            fadeAnimator.cancel();
            fadeAnimator = null;
        }
        frontLayer.animate().cancel();
        backLayer.animate().cancel();
    }

    private void crossfadeTo(Bitmap nextBlurred, String key) {
        cancelAnimator();

        Drawable previous = frontLayer.getDrawable();
        float prevAlpha = frontLayer.getAlpha();
        final boolean hasBack = previous != null && prevAlpha > 0.01f;
        if (hasBack) {
            backLayer.setImageDrawable(previous);
            backLayer.setAlpha(prevAlpha);
        } else {
            backLayer.setAlpha(0f);
        }

        frontLayer.setImageBitmap(nextBlurred);
        frontLayer.setAlpha(0f);

        final Bitmap prevLight = glassLightSource != null ? glassLightSource.getCurrLight() : null;
        final Bitmap nextLight = BackdropBlurRenderer.getCachedGlassLight(key);
        if (glassLightSource != null) {
            glassLightSource.setBackdropLight(prevLight, nextLight, 0f);
        }

        activeKey = key;
        fadeAnimator = ValueAnimator.ofFloat(0f, 1f);
        fadeAnimator.setDuration(CROSSFADE_MS);
        fadeAnimator.addUpdateListener(anim -> {
            float t = (Float) anim.getAnimatedValue();
            frontLayer.setAlpha(t);
            if (hasBack) {
                backLayer.setAlpha(prevAlpha * (1f - t));
            }
            if (glassLightSource != null) {
                glassLightSource.setCrossfadeProgress(t);
            }
        });
        fadeAnimator.start();
    }
}
