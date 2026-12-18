package com.crispy.launcher.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.gathin.tvhome.R;

import java.util.ArrayList;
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
    }

    private static final float CARD_ASPECT_HEIGHT_RATIO = 0.62f;
    private static final long STEP_ANIM_MS = 160L;

    private final List<HomeItem> items = new ArrayList<>();
    private final Paint cardFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint emptyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cardRect = new RectF();
    private final Rect iconBounds = new Rect();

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
        invalidate();
        notifyFocusedItem();
    }

    public HomeItem getSelectedItem() {
        if (items.isEmpty()) return null;
        return items.get(selectedIndex);
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public boolean isReorderMode() {
        return reorderMode;
    }

    public void setReorderMode(boolean active) {
        if (this.reorderMode == active) return;
        this.reorderMode = active;
        invalidate();
    }

    public List<HomeItem> getItemsSnapshot() {
        return new ArrayList<>(items);
    }

    private void notifyFocusedItem() {
        if (listener != null) {
            listener.onFocusChangedItem(getSelectedItem());
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float availW = Math.max(0f, width - getPaddingLeft() - getPaddingRight());
        float centerW = CarouselMath.computeCenterCardWidth(availW, cardGap, focusStrokeWidth * 2f);
        float centerH = Math.min(144f * dp, Math.max(108f * dp, centerW * CARD_ASPECT_HEIGHT_RATIO));
        float totalH = getPaddingTop() + getPaddingBottom()
                + centerH + focusStrokeWidth * 2f + focusDotMarginTop + focusDotRadius * 2f + 8f * dp;
        setMeasuredDimension(width, resolveSize((int) Math.ceil(totalH), heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float availW = getWidth() - getPaddingLeft() - getPaddingRight();
        if (availW <= 0f) return;

        float centerX = getPaddingLeft() + availW * 0.5f;
        boolean focused = hasFocus();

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

        // Draw outer slots first (-3, +3, -2, +2, -1, +1), then center slot (0) on top.
        int[] drawOrder = {-3, 3, -2, 2, -1, 1, 0};
        for (int slot : drawOrder) {
            int itemIdx = CarouselMath.resolveSlotIndex(selectedIndex, slot, items.size());
            if (itemIdx < 0) continue;

            float visualPos = slot + slideOffset;
            float absDist = Math.abs(visualPos);
            float alpha = CarouselMath.alphaForDistance(absDist);
            if (alpha <= 0.01f) continue;

            float scale = CarouselMath.scaleForDistance(absDist);
            float w = centerW * scale;
            float h = centerH * scale;
            float cx = centerX + CarouselMath.centerOffsetX(visualPos, centerW, cardGap);
            float r = cardRadius * scale;

            cardRect.set(cx - w * 0.5f, centerY - h * 0.5f, cx + w * 0.5f, centerY + h * 0.5f);

            boolean isCenterSlot = (slot == 0);
            int bgColor = (isCenterSlot && focused) ? surfaceElevatedColor : surfaceColor;
            cardFillPaint.setColor(bgColor);
            cardFillPaint.setAlpha(Math.round(255f * alpha));
            canvas.drawRoundRect(cardRect, r, r, cardFillPaint);

            HomeItem item = items.get(itemIdx);
            drawCardContent(canvas, item, cardRect, scale, alpha);

            if (isCenterSlot && focused) {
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

    private void drawCardContent(Canvas canvas, HomeItem item, RectF rect, float scale, float alpha) {
        int contentAlpha = Math.round(255f * alpha);
        float iconSize = baseIconSize * scale;
        float labelSize = baseLabelSize * scale;
        labelPaint.setTextSize(labelSize);
        labelPaint.setAlpha(contentAlpha);

        float labelGap = 10f * dp * scale;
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
        selectedIndex = next;
        notifyFocusedItem();

        if (slideAnimator != null) slideAnimator.cancel();
        float startOffset = slideOffset + delta;
        slideAnimator = ValueAnimator.ofFloat(startOffset, 0f);
        slideAnimator.setDuration(STEP_ANIM_MS);
        slideAnimator.setInterpolator(new DecelerateInterpolator());
        slideAnimator.addUpdateListener(anim -> {
            slideOffset = (float) anim.getAnimatedValue();
            invalidate();
        });
        slideAnimator.start();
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
                // Single bottom carousel only: consume Down so focus never escapes into nowhere.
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
