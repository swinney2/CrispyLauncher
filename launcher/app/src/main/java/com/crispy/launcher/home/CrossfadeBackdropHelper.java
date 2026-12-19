package com.crispy.launcher.home;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.crispy.launcher.media.BackdropBlurRenderer;

/**
 * Debounced (180ms) two-layer cross-fading (260ms) blurred backdrop controller.
 * Keeps D-pad focus and carousel motion instant while letting atmospheric backdrops settle
 * smoothly without flashing black or letting stale async blur results overwrite newer focus.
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

    public void update(String key, Bitmap sourceBitmap, int blurRadius, float targetAlpha, boolean enabled, boolean immediate) {
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
        if (!enabled || sourceBitmap == null || sourceBitmap.isRecycled()) {
            pendingKey = "";
            activeKey = "";
            frontLayer.animate().cancel();
            backLayer.animate().cancel();
            frontLayer.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
            backLayer.animate().alpha(0f).setDuration(CROSSFADE_MS).start();
            return;
        }

        final String expectedKey = (key != null ? key : "art") + "@r" + blurRadius;
        final float clampedAlpha = Math.max(0.05f, Math.min(1f, targetAlpha));
        pendingKey = expectedKey;

        // If same blurred image is already showing, just adjust brightness alpha cleanly
        if (expectedKey.equals(activeKey)) {
            frontLayer.animate().alpha(clampedAlpha).setDuration(140L).start();
            return;
        }

        Runnable task = () -> BackdropBlurRenderer.render(key, sourceBitmap, blurRadius, (cacheKey, blurred) -> {
            if (!expectedKey.equals(pendingKey) || blurred == null || blurred.isRecycled()) return;
            crossfadeTo(blurred, clampedAlpha, expectedKey);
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

    private void crossfadeTo(Bitmap nextBlurred, float targetAlpha, String key) {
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
        frontLayer.animate().alpha(targetAlpha).setDuration(CROSSFADE_MS).start();
        activeKey = key;
    }
}
