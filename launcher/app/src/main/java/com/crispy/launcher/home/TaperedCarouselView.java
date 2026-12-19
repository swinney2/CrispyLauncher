package com.crispy.launcher.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.crispy.launcher.media.GlassContrastMath;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * CrispyLauncher's single bottom Home carousel:
 * - Five visible slots with the focused card centered and largest
 * - Symmetrical taper in size and brightness toward both edges
 * - Crisp opaque thin white focus outline + tiny white dot underneath (only when focused)
 * - Uniform monochrome dark cards with centered white icon and Inter Regular label underneath
 */
public final class TaperedCarouselView extends View {

    public interface Listener {
        void onFocusChangedItem(HomeItem item);
        void onActivateItem(HomeItem item);
        void onContextMenu(HomeItem item);
        void onReorderItem(int fromIndex, int toIndex);
        void onReorderFinished();
        void onNavigateUp();
        default void onNavigateDown() {}
    }

    private static final float CARD_ASPECT_HEIGHT_RATIO = 0.62f;
    private static final long STEP_ANIM_MS = 160L;
    private static final int[] OUTSIDE_IN_SLOTS = {-3, 3, -2, 2, -1, 1, 0};

    private final List<HomeItem> items = new ArrayList<>();
    private final Paint cardFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint railLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient railLight = new RadialGradient(0f, 0f, 1f,
            new int[]{0xFFFFFFFF, 0x8CFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.42f, 1f},
            Shader.TileMode.CLAMP);
    private final IdentityHashMap<HomeItem, ColorFilter> railColors = new IdentityHashMap<>();
    private final IdentityHashMap<HomeItem, ColorFilter> railMarkColors = new IdentityHashMap<>();
    private boolean oneLightRail;
    private final Paint artScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint emptyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final Rect iconBounds = new Rect();
    private final Rect artSrcRect = new Rect();
    private final RectF artDstRect = new RectF();
    private final Path clipPath = new Path();
    private final Matrix shaderMatrix = new Matrix();
    private final LinearGradient bottomScrimShader = new LinearGradient(
            0f, 0f, 0f, 1f, 0x00000000, 0xD9000000, Shader.TileMode.CLAMP);
    private final LinearGradient bannerFadeShader = new LinearGradient(
            0f, 0f, 0f, 1f, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
    private final CrispyGlassSurface.GlassScratch glassScratch = new CrispyGlassSurface.GlassScratch();

    private GlassLightSource glassLightSource;
    private boolean frostedEnabled = true;
    private int surfaceOpacityPct = 65;

    private final GlassLightSource.Listener glassListener = this::invalidate;

    private final int surfaceColor;
    private final int surfaceElevatedColor;
    private final int focusOutlineColor;
    private final int focusDotColor;
    private final int textPrimaryColor;
    private final int textSecondaryColor;
    private final float cardRadius;
    private final float focusStrokeWidth;
    private final float focusDotRadius;
    private final float focusDotMarginTop;
    private final float cardGap;
    private final float baseIconSize;
    private final float baseLabelSize;
    private final float dp;

    private int selectedIndex = 0;
    /** Animated slide offset in slot units (decays smoothly toward 0 after each Left/Right step). */
    private float slideOffset = 0f;
    private ValueAnimator slideAnimator;
    /** Non-null while the Games row shows the light ribbon, which draws the icons itself. */
    private LightRibbonView ribbon;
    private CarouselSlide ribbonSlide = CarouselSlide.at(0);
    private String emptyMessage = "";
    private boolean reorderMode = false;
    private boolean longPressConsumed = false;
    private Listener listener;

    public TaperedCarouselView(Context context) {
        this(context, null);
    }

    public TaperedCarouselView(Context context, AttributeSet attrs) {
        super(context, attrs);
        Resources res = context.getResources();
        dp = res.getDisplayMetrics().density;

        surfaceColor = res.getColor(R.color.crispy_color_surface, null);
        surfaceElevatedColor = res.getColor(R.color.crispy_color_surface_elevated, null);
        focusOutlineColor = res.getColor(R.color.crispy_color_focus_outline, null);
        focusDotColor = res.getColor(R.color.crispy_color_focus_dot, null);
        textPrimaryColor = res.getColor(R.color.crispy_color_text_primary, null);
        textSecondaryColor = res.getColor(R.color.crispy_color_text_secondary, null);

        cardRadius = res.getDimension(R.dimen.crispy_radius_card);
        focusStrokeWidth = res.getDimension(R.dimen.crispy_focus_stroke_width);
        focusDotRadius = res.getDimension(R.dimen.crispy_focus_dot_size) * 0.5f;
        focusDotMarginTop = res.getDimension(R.dimen.crispy_focus_dot_margin_top);
        cardGap = res.getDimension(R.dimen.crispy_space_md);
        baseIconSize = res.getDimension(R.dimen.crispy_icon_card_size);
        baseLabelSize = res.getDimension(R.dimen.crispy_text_card_label);

        Typeface interRegular = res.getFont(R.font.inter_regular);

        cardFillPaint.setStyle(Paint.Style.FILL);
        focusStrokePaint.setStyle(Paint.Style.STROKE);
        focusStrokePaint.setStrokeWidth(focusStrokeWidth);
        focusStrokePaint.setColor(focusOutlineColor);

        focusDotPaint.setStyle(Paint.Style.FILL);
        focusDotPaint.setColor(focusDotColor);

        progressTrackPaint.setStyle(Paint.Style.FILL);
        progressTrackPaint.setColor(0x55FFFFFF);
        progressFillPaint.setStyle(Paint.Style.FILL);
        progressFillPaint.setColor(0xFFFFFFFF);

        labelPaint.setTypeface(interRegular);
        labelPaint.setTextSize(baseLabelSize);
        labelPaint.setColor(textPrimaryColor);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        emptyPaint.setTypeface(interRegular);
        emptyPaint.setTextSize(res.getDimension(R.dimen.crispy_text_body));
        emptyPaint.setColor(textSecondaryColor);
        emptyPaint.setTextAlign(Paint.Align.CENTER);

        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setOneLightRail() {
        oneLightRail = true;
        railLightPaint.setShader(railLight);
        refreshRailColors();
        invalidate();
    }

    public void setItems(List<HomeItem> newItems, int initialIndex, String emptyHint) {
        if (slideAnimator != null) {
            slideAnimator.cancel();
            slideAnimator = null;
        }
        slideOffset = 0f;
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        emptyMessage = emptyHint != null ? emptyHint : "";
        if (items.isEmpty()) {
            selectedIndex = 0;
        } else {
            selectedIndex = Math.max(0, Math.min(initialIndex, items.size() - 1));
        }
        if (ribbon != null) ribbon.setTiles(items);
        restRibbon();
        invalidate();
        notifyFocusedItem();
    }

    /** Hand the row over to the light ribbon, or pass null for the normal cards. Call before setItems. */
    public void setRibbon(LightRibbonView newRibbon) {
        if (ribbon == newRibbon) return;
        ribbon = newRibbon;
        updateRibbonGeometry();
        invalidate();
    }

    private void restRibbon() {
        ribbonSlide = CarouselSlide.at(selectedIndex);
        if (ribbon != null) ribbon.setSlide(ribbonSlide);
    }

    private void updateRibbonGeometry() {
        if (ribbon == null || getWidth() == 0) return;
        float availW = getWidth() - getPaddingLeft() - getPaddingRight();
        float centerW = CarouselMath.computeCenterCardWidth(availW, cardGap, focusStrokeWidth * 2f);
        ribbon.setSlotOffsets(RibbonMath.slotOffsetsPercent(centerW, cardGap, getRootView().getWidth()));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) updateRibbonGeometry();
    }

    public HomeItem getSelectedItem() {
        if (items.isEmpty()) return null;
        return items.get(selectedIndex);
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void jumpToIndex(int index) {
        if (items.isEmpty()) return;
        int clamped = Math.max(0, Math.min(index, items.size() - 1));
        if (clamped == selectedIndex) return;
        if (slideAnimator != null) {
            slideAnimator.cancel();
            slideAnimator = null;
        }
        slideOffset = 0f;
        selectedIndex = clamped;
        restRibbon();
        invalidate();
        notifyFocusedItem();
    }

    public boolean isReorderMode() {
        return reorderMode;
    }

    public void setReorderMode(boolean active) {
        if (this.reorderMode == active) return;
        this.reorderMode = active;
        if (!active) refreshRailColors();
        invalidate();
    }

    private float cardSurfaceAlphaMultiplier = 1f;

    public void setGlassLightSource(GlassLightSource source) {
        if (this.glassLightSource == source) return;
        if (this.glassLightSource != null) {
            this.glassLightSource.removeListener(glassListener);
        }
        this.glassLightSource = source;
        if (source != null) {
            source.addListener(glassListener);
            this.frostedEnabled = source.isFrostedEnabled();
            this.surfaceOpacityPct = source.getSurfaceOpacityPct();
        }
        invalidate();
    }

    public void setGlassSettings(boolean frostedEnabled, int surfaceOpacityPct) {
        this.frostedEnabled = frostedEnabled;
        this.surfaceOpacityPct = Math.max(0, Math.min(100, surfaceOpacityPct));
        invalidate();
    }

    /**
     * Legacy opacity multiplier helper (kept in sync with GlassLightSource when called).
     */
    public void setSurfaceOpacityFraction(float fraction) {
        this.cardSurfaceAlphaMultiplier = Math.max(0.15f, Math.min(1f, fraction));
        invalidate();
    }

    public void notifyArtworkUpdated() {
        refreshRailColors();
        invalidate();
    }

    private void refreshRailColors() {
        if (!oneLightRail) return;
        railColors.clear();
        railMarkColors.clear();
        for (int slot : OUTSIDE_IN_SLOTS) {
            int index = CarouselMath.resolveSlotIndex(selectedIndex, slot, items.size());
            if (index < 0) continue;
            HomeItem item = items.get(index);
            int tint = item.consoleGlowColor != 0 ? item.consoleGlowColor : railTint(item);
            Bitmap art = item.artworkBitmap;
            if (art != null && !art.isRecycled() && art.getConfig() != Bitmap.Config.HARDWARE) {
                // Sample a few points once when artwork changes, outside the drawing loop.
                int red = 0, green = 0, blue = 0;
                for (int x = 1; x <= 3; x++) {
                    for (int y = 1; y <= 3; y++) {
                        int pixel = art.getPixel(art.getWidth() * x / 4, art.getHeight() * y / 4);
                        red += Color.red(pixel);
                        green += Color.green(pixel);
                        blue += Color.blue(pixel);
                    }
                }
                tint = Color.rgb(red / 9, green / 9, blue / 9);
            }
            int peak = Math.max(1, Math.max(Color.red(tint), Math.max(Color.green(tint), Color.blue(tint))));
            int color = tint == 0 ? 0xFFE8EEF7 : Color.rgb(
                    Color.red(tint) * 255 / peak, Color.green(tint) * 255 / peak, Color.blue(tint) * 255 / peak);
            railColors.put(item, new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            int paleMark = Color.rgb((Color.red(color) + 255) / 2,
                    (Color.green(color) + 255) / 2, (Color.blue(color) + 255) / 2);
            railMarkColors.put(item, new PorterDuffColorFilter(paleMark, PorterDuff.Mode.SRC_IN));
        }
    }

    private static int railTint(HomeItem item) {
        if (item.kind == HomeItem.Kind.APP && item.packageName != null) {
            switch (item.packageName) {
                case "com.nuvio.tv": return 0xFF3B9EC4;
                case "com.google.android.youtube.tv": return 0xFFE0322F;
                case "com.spotify.tv.android": return 0xFF1DB954;
                case "com.audible.application": return 0xFFF0921E;
                case "com.android.vending": return 0xFF3E7BE0;
                case "com.explusalpha.Snes9xPlus": return 0xFF8E6BD0;
                default: break;
            }
        }
        return item.backdropTintColor;
    }

    public List<HomeItem> getItemsSnapshot() {
        return new ArrayList<>(items);
    }

    private void notifyFocusedItem() {
        refreshRailColors();
        HomeItem item = getSelectedItem();
        if (oneLightRail) setContentDescription(item == null ? emptyMessage : item.title);
        if (listener != null) {
            listener.onFocusChangedItem(item);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float availW = Math.max(0f, width - getPaddingLeft() - getPaddingRight());
        float centerW = CarouselMath.computeCenterCardWidth(availW, cardGap, focusStrokeWidth * 2f);
        float centerH = Math.min(144f * dp, Math.max(108f * dp, centerW * CARD_ASPECT_HEIGHT_RATIO));
        float shadowPadBottom = 14f * dp;
        float totalH = getPaddingTop() + getPaddingBottom()
                + centerH + focusStrokeWidth * 2f + focusDotMarginTop + focusDotRadius * 2f + shadowPadBottom;
        setMeasuredDimension(width, resolveSize((int) Math.ceil(totalH), heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float availW = getWidth() - getPaddingLeft() - getPaddingRight();
        if (availW <= 0f) return;

        float centerX = getPaddingLeft() + availW * 0.5f;
        boolean focused = hasFocus();

        boolean effFrosted = glassLightSource != null ? glassLightSource.isFrostedEnabled() : frostedEnabled;
        int effOpacity = glassLightSource != null ? glassLightSource.getSurfaceOpacityPct() : surfaceOpacityPct;

        if (items.isEmpty()) {
            if (!emptyMessage.isEmpty()) {
                float cy = getHeight() * 0.48f - (emptyPaint.ascent() + emptyPaint.descent()) * 0.5f;
                canvas.drawText(emptyMessage, centerX, cy, emptyPaint);
            }
            return;
        }

        float centerW = CarouselMath.computeCenterCardWidth(availW, cardGap, focusStrokeWidth * 2f);
        float centerH = Math.min(144f * dp, Math.max(108f * dp, centerW * CARD_ASPECT_HEIGHT_RATIO));
        float centerY = getPaddingTop() + focusStrokeWidth + centerH * 0.5f;
        if (ribbon != null) return; // The ribbon draws the icons, and the hero title names the console.
        if (oneLightRail && !reorderMode) {
            drawOneLightRail(canvas, centerX, centerY, centerW, centerH, focused);
            return;
        }
        int cardFill = GlassContrastMath.cardFill(effFrosted, effOpacity);

        // Draw outer cards first (-3, +3, -2, +2, -1, +1), then center card (0) on top.
        for (int slot : OUTSIDE_IN_SLOTS) {
            int itemIdx = CarouselMath.resolveSlotIndex(selectedIndex, slot, items.size());
            if (itemIdx < 0) continue;

            float visualPos = slot + slideOffset;
            float absDist = Math.abs(visualPos);
            float glassFade = CarouselMath.glassFadeForDistance(absDist);
            float contentFade = CarouselMath.contentFadeForDistance(absDist);
            float artFade = CarouselMath.artworkFadeForDistance(absDist);
            if (glassFade <= 0.01f && contentFade <= 0.01f && artFade <= 0.01f) continue;

            float scale = CarouselMath.scaleForDistance(absDist);
            float w = centerW * scale;
            float h = centerH * scale;
            float cx = centerX + CarouselMath.centerOffsetX(visualPos, centerW, cardGap);
            float r = cardRadius * scale;

            cardRect.set(cx - w * 0.5f, centerY - h * 0.5f, cx + w * 0.5f, centerY + h * 0.5f);
            boolean isCenterSlot = (slot == 0);
            boolean isFocusedCard = (isCenterSlot && focused);
            HomeItem item = items.get(itemIdx);

            if (item.artworkBitmap != null && !item.artworkBitmap.isRecycled()) {
                // Sharp artwork cards keep their clean rounded crop with the wider, fainter shadow.
                CrispyGlassSurface.drawShadowOnly(canvas, cardRect, r, dp, artFade, false, glassScratch);
                drawArtworkCardContent(canvas, item, cardRect, r, scale, artFade, true, 0f);
            } else {
                CrispyGlassSurface.drawGlassRect(canvas, cardRect, r, dp, false, cardFill, glassFade,
                        false, focusStrokeWidth, glassScratch);

                if (item.kind == HomeItem.Kind.GAME) {
                    drawGeneratedGameCardContent(canvas, item, cardRect, r, scale, contentFade);
                } else {
                    drawCardContent(canvas, item, cardRect, scale, contentFade);
                }
            }

            // Only the focused center card gets the crisp opaque white outline.
            if (isFocusedCard) {
                focusStrokePaint.setAlpha(255);
                canvas.drawRoundRect(cardRect, r, r, focusStrokePaint);
                if (reorderMode) {
                    drawReorderArrows(canvas, cardRect);
                }
            }
        }

        // Tiny opaque white dot directly beneath the centered Home card when carousel has focus.
        if (focused) {
            float dotY = centerY + centerH * 0.5f + focusStrokeWidth + focusDotMarginTop + focusDotRadius;
            canvas.drawCircle(centerX, dotY, focusDotRadius, focusDotPaint);
        }
    }

    private void drawOneLightRail(Canvas canvas, float centerX, float centerY, float centerW,
            float centerH, boolean focused) {
        float railWidth = getRootView().getWidth();
        centerY += railWidth * 0.014f;
        for (int pass = 0; pass < 2; pass++) {
            for (int slot : OUTSIDE_IN_SLOTS) {
                int index = CarouselMath.resolveSlotIndex(selectedIndex, slot, items.size());
                if (index < 0) continue;
                HomeItem item = items.get(index);
                float position = slot + slideOffset;
                float distance = Math.abs(position);
                float scale = CarouselMath.scaleForDistance(distance);
                float x = centerX + CarouselMath.centerOffsetX(position, centerW, cardGap);
                Bitmap bitmap = item.artworkBitmap;
                boolean hasArt = bitmap != null && !bitmap.isRecycled();
                float alpha = hasArt ? CarouselMath.artworkFadeForDistance(distance)
                        : CarouselMath.contentFadeForDistance(distance);
                if (alpha <= 0.01f) continue;
                if (pass == 0) {
                    float width = centerW * (0.78f + OneLightTokens.CARD_BLEED_REACH);
                    float height = centerH * 0.86f * (0.64f + scale * 0.36f);
                    shaderMatrix.setScale(width, height);
                    shaderMatrix.postTranslate(x, centerY);
                    railLight.setLocalMatrix(shaderMatrix);
                    railLightPaint.setColorFilter(railColors.get(item));
                    float strength = (hasArt ? OneLightTokens.CARD_BLEED * 1.5f : 0.48f)
                            * (focused ? 1f : 0.72f);
                    railLightPaint.setAlpha(Math.round(255f * alpha * strength));
                    canvas.drawRect(x - width, centerY - height, x + width, centerY + height, railLightPaint);
                    continue;
                }
                if (hasArt) {
                    float width = railWidth * 0.196f * OneLightTokens.CARD_SIZE * scale;
                    float height = width * CARD_ASPECT_HEIGHT_RATIO;
                    cardRect.set(x - width * 0.5f, centerY - height * 0.5f,
                            x + width * 0.5f, centerY + height * 0.5f);
                    float melt = OneLightTokens.CARD_MELT + Math.min(1f, distance)
                            * (OneLightTokens.CARD_MELT_SIDES - OneLightTokens.CARD_MELT);
                    drawArtworkCardContent(canvas, item, cardRect, cardRadius * scale, scale, alpha, false, melt);
                } else if (item.icon != null) {
                    float size = railWidth * 0.103f * OneLightTokens.FILLED_ICON_SIZE * scale;
                    float y = centerY - railWidth * 0.00816f * scale;
                    iconBounds.set(Math.round(x - size * 0.5f), Math.round(y - size * 0.5f),
                            Math.round(x + size * 0.5f), Math.round(y + size * 0.5f));
                    item.icon.setBounds(iconBounds);
                    item.icon.setAlpha(Math.round(255f * alpha));
                    ColorFilter previous = item.icon.getColorFilter();
                    item.icon.setColorFilter(railMarkColors.get(item));
                    item.icon.draw(canvas);
                    item.icon.setColorFilter(previous);
                }
            }
        }
    }

    private void drawArtworkCardContent(Canvas canvas, HomeItem item, RectF rect, float radius,
            float scale, float alpha, boolean showLabel, float melt) {
        Bitmap bmp = item.artworkBitmap;
        int contentAlpha = Math.round(255f * alpha);

        canvas.save();
        clipPath.reset();
        if (melt > 0f) {
            traceArtworkEdge(rect, radius, melt);
        } else {
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
        }
        canvas.clipPath(clipPath);

        float bmpAspect = (float) bmp.getWidth() / Math.max(1, bmp.getHeight());
        float rectAspect = rect.width() / Math.max(1f, rect.height());
        boolean forceCenterCrop = item.artworkCenterCrop
                || com.crispy.launcher.media.GameArtFetcher.isPinnedCardKey(item.artworkUri);
        if (!forceCenterCrop && bmpAspect < 1.05f) {
            // Portrait media: full-bleed darkened color-fill edge-to-edge
            // behind the crisp centered cover so the card never looks like a postage stamp.
            int cropH = Math.round(bmp.getWidth() / rectAspect);
            int y0 = Math.max(0, (bmp.getHeight() - cropH) / 2);
            artSrcRect.set(0, y0, bmp.getWidth(), Math.min(bmp.getHeight(), y0 + cropH));
            artPaint.setAlpha(Math.round(115f * alpha));
            canvas.drawBitmap(bmp, artSrcRect, rect, artPaint);

            // Sharp centered full-height cover on top
            artSrcRect.set(0, 0, bmp.getWidth(), bmp.getHeight());
            float dstH = rect.height();
            float dstW = dstH * bmpAspect;
            float left = rect.centerX() - dstW * 0.5f;
            artDstRect.set(left, rect.top, left + dstW, rect.bottom);
            artPaint.setAlpha(contentAlpha);
            canvas.drawBitmap(bmp, artSrcRect, artDstRect, artPaint);
        } else if (!forceCenterCrop && item.kind == HomeItem.Kind.GAME && bmpAspect > rectAspect) {
            // Keep wide banner lettering uncropped and fade its bottom edge smoothly into the card fill.
            artSrcRect.set(0, 0, bmp.getWidth(), bmp.getHeight());
            float artBottom = rect.top + rect.width() / bmpAspect;
            artDstRect.set(rect.left, rect.top, rect.right, artBottom);
            artPaint.setAlpha(contentAlpha);
            canvas.drawBitmap(bmp, artSrcRect, artDstRect, artPaint);
            if (artBottom < rect.bottom - 1f) {
                float fadeHeight = Math.max(8f * dp * scale, artDstRect.height() * 0.28f);
                float fadeTop = Math.max(rect.top, artBottom - fadeHeight);
                shaderMatrix.setScale(1f, Math.max(1f, artBottom - fadeTop));
                shaderMatrix.postTranslate(0f, fadeTop);
                bannerFadeShader.setLocalMatrix(shaderMatrix);
                artScrimPaint.setShader(bannerFadeShader);
                artScrimPaint.setAlpha(contentAlpha);
                canvas.drawRect(rect.left, fadeTop, rect.right, artBottom + 1f, artScrimPaint);
                artScrimPaint.setAlpha(255);
            }
        } else {
            // Landscape gameplay snap or 16:9 TV/movie poster: lush full-bleed edge-to-edge center-crop.
            if (bmpAspect > rectAspect) {
                int cropW = Math.round(bmp.getHeight() * rectAspect);
                int x0 = (bmp.getWidth() - cropW) / 2;
                artSrcRect.set(x0, 0, x0 + cropW, bmp.getHeight());
            } else {
                int cropH = Math.round(bmp.getWidth() / rectAspect);
                int y0 = (bmp.getHeight() - cropH) / 2;
                artSrcRect.set(0, y0, bmp.getWidth(), y0 + cropH);
            }
            artPaint.setAlpha(contentAlpha);
            canvas.drawBitmap(bmp, artSrcRect, rect, artPaint);
        }

        if (!showLabel) {
            canvas.restore();
            return;
        }

        // Local bottom text scrim for guaranteed contrast over bright artwork (cached shader, zero allocs).
        float scrimTop = rect.top + rect.height() * 0.48f;
        shaderMatrix.setScale(1f, Math.max(1f, rect.bottom - scrimTop));
        shaderMatrix.postTranslate(0f, scrimTop);
        bottomScrimShader.setLocalMatrix(shaderMatrix);
        artScrimPaint.setShader(bottomScrimShader);
        artScrimPaint.setAlpha(contentAlpha);
        canvas.drawRect(rect.left, scrimTop, rect.right, rect.bottom, artScrimPaint);
        artScrimPaint.setAlpha(255);

        float padH = 12f * dp * scale;
        float bottomPad = 10f * dp * scale;
        boolean hasProgress = item.progressFraction >= 0f;
        float barHeight = 3f * dp * scale;
        float textBottom = rect.bottom - bottomPad;

        if (hasProgress) {
            float barBottom = rect.bottom - bottomPad;
            float barTop = barBottom - barHeight;
            float barLeft = rect.left + padH;
            float barRight = rect.right - padH;
            float barRadius = barHeight * 0.5f;
            progressTrackPaint.setAlpha(Math.round(0x66 * alpha));
            progressFillPaint.setAlpha(contentAlpha);
            canvas.drawRoundRect(barLeft, barTop, barRight, barBottom, barRadius, barRadius, progressTrackPaint);
            float fillRight = barLeft + (barRight - barLeft) * item.progressFraction;
            canvas.drawRoundRect(barLeft, barTop, fillRight, barBottom, barRadius, barRadius, progressFillPaint);
            textBottom = barTop - 6f * dp * scale;
        }

        labelPaint.setTextSize(baseLabelSize * scale);
        labelPaint.setAlpha(contentAlpha);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        float maxW = Math.max(0f, rect.width() - padH * 2f);
        CharSequence ellipsized = TextUtils.ellipsize(item.title, labelPaint, maxW, TextUtils.TruncateAt.END);
        canvas.drawText(ellipsized, 0, ellipsized.length(), rect.left + padH, textBottom - labelPaint.descent(), labelPaint);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        canvas.restore();
    }

    private void traceArtworkEdge(RectF rect, float radius, float melt) {
        float ripple = rect.height() * OneLightTokens.CARD_RIPPLE * melt * 0.11f;
        float left = rect.left + ripple;
        float right = rect.right - ripple;
        float top = rect.top + ripple;
        float bottom = rect.bottom - ripple;
        float horizontal = right - left - 2f * radius;
        float vertical = bottom - top - 2f * radius;
        clipPath.moveTo(left + radius, top);
        for (int i = 1; i < 16; i++) {
            float t = i / 16f;
            clipPath.lineTo(left + radius + horizontal * t,
                    top + (float) Math.sin(t * 7f * Math.PI) * ripple);
        }
        clipPath.lineTo(right - radius, top);
        clipPath.quadTo(right, top, right, top + radius);
        for (int i = 1; i < 12; i++) {
            float t = i / 12f;
            clipPath.lineTo(right + (float) Math.sin(t * 5f * Math.PI) * ripple,
                    top + radius + vertical * t);
        }
        clipPath.lineTo(right, bottom - radius);
        clipPath.quadTo(right, bottom, right - radius, bottom);
        for (int i = 1; i < 16; i++) {
            float t = i / 16f;
            clipPath.lineTo(right - radius - horizontal * t,
                    bottom + (float) Math.sin(t * 9f * Math.PI) * ripple);
        }
        clipPath.lineTo(left + radius, bottom);
        clipPath.quadTo(left, bottom, left, bottom - radius);
        for (int i = 1; i < 12; i++) {
            float t = i / 12f;
            clipPath.lineTo(left + (float) Math.sin(t * 7f * Math.PI) * ripple,
                    bottom - radius - vertical * t);
        }
        clipPath.lineTo(left, top + radius);
        clipPath.quadTo(left, top, left + radius, top);
        clipPath.close();
    }

    /**
     * No-art game card drawn on top of the shared glass material:
     * subtle low-opacity console watermark + bottom-left title in crisp white Inter.
     */
    private void drawGeneratedGameCardContent(Canvas canvas, HomeItem item, RectF rect, float radius, float scale, float alpha) {
        int contentAlpha = Math.round(255f * alpha);
        canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.clipPath(clipPath);

        if (item.icon != null) {
            float markSize = baseIconSize * 1.45f * scale;
            int right = Math.round(rect.right - 14f * dp * scale);
            int top = Math.round(rect.top + 12f * dp * scale);
            iconBounds.set(Math.round(right - markSize), top, right, Math.round(top + markSize));
            item.icon.setBounds(iconBounds);
            item.icon.setAlpha(Math.round(70f * alpha));
            item.icon.draw(canvas);
        }

        float padH = 12f * dp * scale;
        float bottomPad = 10f * dp * scale;
        labelPaint.setTextSize(baseLabelSize * scale);
        labelPaint.setAlpha(contentAlpha);
        labelPaint.setTextAlign(Paint.Align.LEFT);
        float maxW = Math.max(0f, rect.width() - padH * 2f);
        CharSequence ellipsized = TextUtils.ellipsize(item.title, labelPaint, maxW, TextUtils.TruncateAt.END);
        canvas.drawText(ellipsized, 0, ellipsized.length(), rect.left + padH,
                rect.bottom - bottomPad - labelPaint.descent(), labelPaint);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        canvas.restore();
    }

    private void drawCardContent(Canvas canvas, HomeItem item, RectF rect, float scale, float alpha) {
        int contentAlpha = Math.round(255f * alpha);
        float iconSize = baseIconSize * scale;
        if (item.kind == HomeItem.Kind.CONSOLE) {
            iconSize = Math.min(iconSize * 1.46f, rect.height() * 0.60f);
        }
        float labelSize = baseLabelSize * scale;
        labelPaint.setTextSize(labelSize);
        labelPaint.setAlpha(contentAlpha);

        float labelGap = (item.kind == HomeItem.Kind.CONSOLE ? 0f : 10f) * dp * scale;
        Paint.FontMetrics fm = labelPaint.getFontMetrics();
        float labelHeight = fm.descent - fm.ascent;
        float groupHeight = iconSize + labelGap + labelHeight;
        float groupTop = rect.centerY() - groupHeight * 0.5f;

        if (item.icon != null) {
            int left = Math.round(rect.centerX() - iconSize * 0.5f);
            int top = Math.round(groupTop);
            int right = Math.round(rect.centerX() + iconSize * 0.5f);
            int bottom = Math.round(groupTop + iconSize);
            iconBounds.set(left, top, right, bottom);
            item.icon.setBounds(iconBounds);
            item.icon.setAlpha(contentAlpha);
            item.icon.draw(canvas);
        }

        float maxTextWidth = Math.max(0f, rect.width() - 16f * dp * scale);
        CharSequence ellipsized = TextUtils.ellipsize(item.title, labelPaint, maxTextWidth, TextUtils.TruncateAt.END);
        float textBaseline = groupTop + iconSize + labelGap - fm.ascent;
        canvas.drawText(ellipsized, 0, ellipsized.length(), rect.centerX(), textBaseline, labelPaint);
    }

    private void drawReorderArrows(Canvas canvas, RectF rect) {
        float cy = rect.centerY();
        float inset = 12f * dp;
        float size = 6f * dp;
        // Left chevron
        float lx = rect.left + inset;
        canvas.drawLine(lx + size, cy - size, lx, cy, focusStrokePaint);
        canvas.drawLine(lx, cy, lx + size, cy + size, focusStrokePaint);
        // Right chevron
        float rx = rect.right - inset;
        canvas.drawLine(rx - size, cy - size, rx, cy, focusStrokePaint);
        canvas.drawLine(rx, cy, rx - size, cy + size, focusStrokePaint);
    }

    private void step(int delta) {
        if (items.size() <= 1) return;
        if (reorderMode) {
            int target = CarouselMath.stepIndex(selectedIndex, items.size(), delta);
            if (target == selectedIndex) return;
            HomeItem moved = items.remove(selectedIndex);
            items.add(target, moved);
            int prev = selectedIndex;
            selectedIndex = target;
            invalidate();
            if (listener != null) {
                listener.onReorderItem(prev, target);
                listener.onFocusChangedItem(moved);
            }
            return;
        }
        int next = CarouselMath.stepIndex(selectedIndex, items.size(), delta);
        if (next == selectedIndex) return;
        if (ribbon != null) {
            stepRibbon(next, delta);
            return;
        }
        selectedIndex = next;
        notifyFocusedItem();

        if (slideAnimator != null) slideAnimator.cancel();
        float startOffset = slideOffset + delta;
        slideAnimator = ValueAnimator.ofFloat(startOffset, 0f);
        slideAnimator.setDuration(oneLightRail ? OneLightTokens.SLIDE_MS : STEP_ANIM_MS);
        slideAnimator.setInterpolator(new DecelerateInterpolator());
        slideAnimator.addUpdateListener(anim -> {
            slideOffset = (float) anim.getAnimatedValue();
            invalidate();
        });
        slideAnimator.start();
    }

    private void stepRibbon(int next, int delta) {
        ribbonSlide = ribbonSlide.stepTo(next, delta, items.size(), System.nanoTime());
        ribbon.setSlide(ribbonSlide);
        selectedIndex = next;
        notifyFocusedItem();
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                step(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                step(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (reorderMode) return true;
                if (listener != null) listener.onNavigateUp();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (reorderMode) return true;
                if (listener != null) listener.onNavigateDown();
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (reorderMode) return true;
                if (listener != null && getSelectedItem() != null) {
                    listener.onContextMenu(getSelectedItem());
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (event.getRepeatCount() == 0) {
                    longPressConsumed = false;
                    event.startTracking();
                }
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            longPressConsumed = true;
            if (!reorderMode && listener != null && getSelectedItem() != null) {
                listener.onContextMenu(getSelectedItem());
            }
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (longPressConsumed) {
                longPressConsumed = false;
                return true;
            }
            if (!event.isCanceled() && listener != null) {
                if (reorderMode) {
                    setReorderMode(false);
                    listener.onReorderFinished();
                    return true;
                }
                HomeItem current = getSelectedItem();
                if (current != null) listener.onActivateItem(current);
            }
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }
}
