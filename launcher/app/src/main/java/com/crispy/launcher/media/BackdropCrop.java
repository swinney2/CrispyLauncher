package com.crispy.launcher.media;

/** Centered 16:9 source bounds before downsampling. */
final class BackdropCrop {
    final int left, top, width, height;

    BackdropCrop(int w, int h) {
        width = Math.min(w, Math.max(1, Math.round(h * (16f / 9f))));
        height = Math.min(h, Math.max(1, Math.round(w * (9f / 16f))));
        left = (w - width) / 2;
        top = (h - height) / 2;
    }
}
