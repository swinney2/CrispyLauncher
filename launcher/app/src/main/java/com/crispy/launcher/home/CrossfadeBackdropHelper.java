package com.crispy.launcher.home;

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
 * Uses BackdropBlurRenderer.cacheKey() so keys match strictly.
 */
public final class CrossfadeBackdropHelper {

    private static final long DEBOUNCE_MS = 180L;
    private static final long CROSSFADE_MS = 260L;

    private final ImageView backLayer;
    private final ImageView frontLayer;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Runnable pendingDebounce;
    private String activeKey = "";
    private String pendingKey = "";

    public CrossfadeBackdropHelper(ImageView backLayer, ImageView frontLayer) {
        this.backLayer = backLayer;
        this.frontLayer = frontLayer;
    }

    public void update(String key, Bitmap sourceBitmap, BackdropParams params, boolean enabled, boolean immediate) {
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
        if (!enabled || sourceBitmap == null || sourceBitmap.isRecycled() || params == null) {
            pendingKey = "";
            activeKey = "";
            frontLayer.animate().cancel();
            backLayer.animate().cancel();
            frontLayer.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
            backLayer.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
            return;
        }

        final String expectedKey = BackdropBlurRenderer.cacheKey(key, sourceBitmap, params);
        pendingKey = expectedKey;

        if (expectedKey.equals(activeKey)) {
            if (frontLayer.getAlpha() < 0.99f) {
                frontLayer.animate().alpha(1f).setDuration(140L).start();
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
    }

    private void crossfadeTo(Bitmap nextBlurred, String key) {
        frontLayer.animate().cancel();
        backLayer.animate().cancel();

        Drawable previous = frontLayer.getDrawable();
        float prevAlpha = frontLayer.getAlpha();
        if (previous != null && prevAlpha > 0.01f) {
            backLayer.setImageDrawable(previous);
            backLayer.setAlpha(prevAlpha);
            backLayer.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
        } else {
            backLayer.setAlpha(0f);
        }

        frontLayer.setImageBitmap(nextBlurred);
        frontLayer.setAlpha(0f);
        frontLayer.animate().alpha(1f).setDuration(CROSSFADE_MS).start();
        activeKey = key;
    }
}
