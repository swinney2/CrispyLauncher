package com.crispy.launcher.home;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.crispy.launcher.media.GlassContrastMath;

import java.lang.ref.WeakReference;

/**
 * Stateful shared glass Drawable used by buttons, filter pills, header buttons, menu rows,
 * panels, and card frames. Controls are plain text and icons until focused: only the focused
 * one gets a box. Panels are fully solid so nothing shows through a menu.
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

    private WeakReference<View> hostViewRef;
    private boolean focused = false;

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
        if (state != null) {
            for (int st : state) {
                if (st == android.R.attr.state_focused) nextFocus = true;
            }
        }
        if (nextFocus != focused) {
            focused = nextFocus;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;

        if (isStateful() && !focused) return;

        drawRect.set(bounds);
        boolean oval = (role == Role.HEADER_BUTTON);
        float radius = cornerRadiusPx;
        if (role == Role.FILTER_PILL) {
            radius = Math.min(drawRect.width(), drawRect.height()) * 0.5f;
        }

        int fill;
        if (isStateful()) {
            fill = GlassContrastMath.FOCUSED_ARGB;
        } else if (role == Role.PANEL) {
            fill = GlassContrastMath.PANEL_ARGB;
        } else {
            fill = GlassContrastMath.cardFill(
                    lightSource == null || lightSource.isFrostedEnabled(),
                    lightSource != null ? lightSource.getSurfaceOpacityPct() : 65);
        }

        CrispyGlassSurface.drawGlassRect(canvas, drawRect, radius, dp, oval, fill, 1f,
                isStateful(), focusStrokePx, scratch);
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
