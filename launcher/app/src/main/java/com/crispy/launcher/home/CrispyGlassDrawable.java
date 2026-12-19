package com.crispy.launcher.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.lang.ref.WeakReference;

/**
 * Stateful shared glass Drawable used by buttons, filter pills, header buttons, menu rows,
 * panels, and card frames. Zero allocations inside draw().
 */
public final class CrispyGlassDrawable extends Drawable implements GlassLightSource.Listener {

    public enum Role {
        PANEL,
        CARD_FRAME,
        BUTTON,
        FILTER_PILL,
        HEADER_BUTTON,
        MENU_ROW
    }

    private final Role role;
    private final GlassLightSource lightSource;
    private final float dp;
    private final float cornerRadiusPx;
    private final float focusStrokePx;
    private final CrispyGlassSurface.GlassScratch scratch = new CrispyGlassSurface.GlassScratch();
    private final RectF drawRect = new RectF();
    private final int[] windowLoc = new int[2];

    private WeakReference<View> hostViewRef;
    private boolean focused = false;
    private boolean selected = false;

    public CrispyGlassDrawable(
            Role role,
            GlassLightSource lightSource,
            float dp,
            float cornerRadiusPx,
            float focusStrokePx
    ) {
        this.role = role;
        this.lightSource = lightSource;
        this.dp = dp;
        this.cornerRadiusPx = cornerRadiusPx;
        this.focusStrokePx = focusStrokePx;
        if (lightSource != null) {
            lightSource.addListener(this);
        }
    }

    void attachTo(View view) {
        hostViewRef = view != null ? new WeakReference<>(view) : null;
    }

    @Override
    public void onGlassLightChanged() {
        View host = hostViewRef != null ? hostViewRef.get() : null;
        if (host != null) {
            host.invalidate();
        } else {
            invalidateSelf();
        }
    }

    @Override
    public boolean isStateful() {
        return role == Role.BUTTON
                || role == Role.FILTER_PILL
                || role == Role.HEADER_BUTTON
                || role == Role.MENU_ROW;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean nextFocus = false;
        boolean nextSelect = false;
        if (state != null) {
            for (int st : state) {
                if (st == android.R.attr.state_focused) nextFocus = true;
                else if (st == android.R.attr.state_selected) nextSelect = true;
            }
        }
        if (nextFocus != focused || nextSelect != selected) {
            focused = nextFocus;
            selected = nextSelect;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;

        // Unselected & unfocused pills / menu rows stay transparent so only active controls read as glass.
        if ((role == Role.FILTER_PILL && !focused && !selected)
                || (role == Role.MENU_ROW && !focused)) {
            return;
        }

        drawRect.set(bounds);
        float screenLeft = drawRect.left;
        float screenTop = drawRect.top;
        View host = hostViewRef != null ? hostViewRef.get() : null;
        if (host != null) {
            host.getLocationInWindow(windowLoc);
            screenLeft = windowLoc[0] + drawRect.left;
            screenTop = windowLoc[1] + drawRect.top;
        }

        boolean oval = (role == Role.HEADER_BUTTON);
        float radius = cornerRadiusPx;
        if (role == Role.FILTER_PILL) {
            radius = Math.min(drawRect.width(), drawRect.height()) * 0.5f;
        }

        boolean drawFocus = isStateful() && focused;
        boolean frosted = lightSource == null || lightSource.isFrostedEnabled();
        int opacity = lightSource != null ? lightSource.getSurfaceOpacityPct() : 65;
        int fallback = lightSource != null ? lightSource.getFallbackColor() : 0xFF1F2735;

        CrispyGlassSurface.drawGlassRect(
                canvas,
                drawRect,
                screenLeft,
                screenTop,
                radius,
                dp,
                oval,
                lightSource,
                frosted,
                opacity,
                fallback,
                drawFocus,
                0, // never add console glow on buttons/pills/panels
                0f,
                drawRect.centerX(),
                drawRect.centerY(),
                1f,
                drawFocus,
                focusStrokePx,
                scratch
        );
    }

    @Override
    public void getOutline(Outline outline) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) {
            super.getOutline(outline);
            return;
        }
        if (role == Role.HEADER_BUTTON) {
            outline.setOval(bounds);
        } else if (role == Role.FILTER_PILL) {
            outline.setRoundRect(bounds, Math.min(bounds.width(), bounds.height()) * 0.5f);
        } else {
            outline.setRoundRect(bounds, cornerRadiusPx);
        }
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter colorFilter) {}

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
