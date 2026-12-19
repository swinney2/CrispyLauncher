package com.crispy.launcher.home;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.crispy.launcher.media.BackdropBlurRenderer;
import com.crispy.launcher.media.BackdropOverlay;
import com.crispy.launcher.media.BackdropParams;

/**
 * Debounced (180ms) two-layer cross-fading (260ms) atmospheric backdrop controller.
 * Every picture arrives finished (artwork or a plain color, with the dark overlay already in it),
 * so the layers are shown as they are and nothing is drawn over them.
 */
public final class CrossfadeBackdropHelper {

    private static final long DEBOUNCE_MS = 180L;
    private static final long CROSSFADE_MS = 260L;

    private final ImageView backLayer;
    private final ImageView frontLayer;
    private final BackdropOverlay.Profile profile;
    private final int width;
    private final int height;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ValueAnimator fadeAnimator;
    private Runnable pendingDebounce;
    private Runnable waitingFade;
    private String activeKey = "";
    private String pendingKey = "";

    public CrossfadeBackdropHelper(ImageView backLayer, ImageView frontLayer, BackdropOverlay.Profile profile) {
        this.backLayer = backLayer;
        this.frontLayer = frontLayer;
        this.profile = profile;
        android.util.DisplayMetrics dm = frontLayer.getResources().getDisplayMetrics();
        this.width = dm.widthPixels;
        this.height = dm.heightPixels;
    }

    /** Shows the artwork, or the plain params.tintColor when there is none. */
    public void update(String key, Bitmap sourceBitmap, BackdropParams params, boolean immediate) {
        final Bitmap source = sourceBitmap != null && !sourceBitmap.isRecycled() ? sourceBitmap : null;
        final String expectedKey = BackdropBlurRenderer.cacheKey(key, source, params, profile);
        if (pendingDebounce != null) {
            handler.removeCallbacks(pendingDebounce);
            pendingDebounce = null;
        }
        pendingKey = expectedKey;
        if (expectedKey.equals(activeKey)) return;

        Runnable task = () -> BackdropBlurRenderer.render(key, source, params, profile, width, height,
                (cacheKey, picture) -> {
                    waitingFade = () -> {
                        if (expectedKey.equals(pendingKey) && !expectedKey.equals(activeKey)) {
                            crossfadeTo(picture, expectedKey);
                        }
                    };
                    // Two layers can only fade one picture at a time, so a running fade finishes first.
                    if (fadeAnimator == null) startWaitingFade();
                });

        if (immediate) {
            task.run();
        } else {
            pendingDebounce = task;
            handler.postDelayed(task, DEBOUNCE_MS);
        }
    }

    private void startWaitingFade() {
        Runnable fade = waitingFade;
        waitingFade = null;
        if (fade != null) fade.run();
    }

    private void crossfadeTo(Bitmap next, String key) {
        Drawable previous = frontLayer.getDrawable();
        if (previous != null) {
            // Fully opaque underneath, so the fade never dips toward the color behind both layers.
            backLayer.setImageDrawable(previous);
            backLayer.setAlpha(1f);
        }
        frontLayer.setImageBitmap(next);
        frontLayer.setAlpha(0f);

        activeKey = key;
        fadeAnimator = ValueAnimator.ofFloat(0f, 1f);
        fadeAnimator.setDuration(CROSSFADE_MS);
        fadeAnimator.addUpdateListener(anim -> {
            float t = (Float) anim.getAnimatedValue();
            frontLayer.setAlpha(t);
            if (t >= 1f) {
                // Fully covered now: stop drawing it and let its full-size picture go.
                backLayer.setAlpha(0f);
                backLayer.setImageDrawable(null);
                fadeAnimator = null;
                startWaitingFade();
            }
        });
        fadeAnimator.start();
    }
}
