package com.crispy.launcher.home;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.media.ArtworkOverridesStore;
import com.crispy.launcher.media.ArtworkSlot;
import com.crispy.launcher.media.GameArtFetcher;
import com.crispy.launcher.media.ImageArtCache;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bottom-anchored frosted-glass Artwork Picker overlay for per-game, per-slot (Card / Backdrop) overrides.
 * - Keeps the top ~55% of the screen visible so live blurred Backdrop updates show immediately behind it.
 * - Uses append-only validated tiles (no placeholders collapsing under the D-pad cursor, no right-edge wrap).
 * - Deduplicates any currently pinned URI against probed candidates and never erases a broken pin.
 * - Keeps the picker open after OK so both slots can be adjusted in one visit.
 */
public final class GameArtworkPickerOverlay {

    public interface Callback {
        void onArtworkChanged(GameEntry game, ArtworkSlot slot);
        void onReturnToMenu(GameEntry game);
    }

    private static final class TileHandle {
        final View root;
        final ArtworkOverridesStore.Choice.Mode mode;
        final String uri;
        final View checkBadge;
        final View focusRing;
        final ImageView previewImage;
        final View scrim;
        final TextView titleOverlay;
        final TextView centerLabel;
        final ImageView centerIcon;

        TileHandle(
                View root,
                ArtworkOverridesStore.Choice.Mode mode,
                String uri,
                View checkBadge,
                View focusRing,
                ImageView previewImage,
                View scrim,
                TextView titleOverlay,
                TextView centerLabel,
                ImageView centerIcon
        ) {
            this.root = root;
            this.mode = mode;
            this.uri = uri;
            this.checkBadge = checkBadge;
            this.focusRing = focusRing;
            this.previewImage = previewImage;
            this.scrim = scrim;
            this.titleOverlay = titleOverlay;
            this.centerLabel = centerLabel;
            this.centerIcon = centerIcon;
        }
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup backgroundContent;
    private final Callback callback;
    private final float dp;
    private final Typeface interRegular;
    private final Typeface interBold;
    private final int colorTextPrimary;
    private final int colorTextSecondary;

    private boolean showing = false;
    private GameEntry currentGame;
    private ArtworkSlot activeSlot = ArtworkSlot.CARD;
    private AtomicBoolean activeCancel = new AtomicBoolean(true);
    private final Map<ArtworkSlot, Integer> lastFocusedIndex = new EnumMap<>(ArtworkSlot.class);
    private final List<TileHandle> tiles = new ArrayList<>();

    private TextView tabCard;
    private TextView tabBackdrop;
    private TextView slotHintView;
    private TextView statusView;
    private HorizontalScrollView scrollView;
    private LinearLayout stripContainer;

    private int probeTotal = 0;
    private int probeChecked = 0;
    private int extraValidCount = 0;
    private boolean hasPinnedTile = false;

    public GameArtworkPickerOverlay(
            Activity activity,
            FrameLayout overlayHost,
            ViewGroup backgroundContent,
            Callback callback
    ) {
        this.activity = activity;
        this.overlayHost = overlayHost;
        this.backgroundContent = backgroundContent;
        this.callback = callback;
        this.dp = activity.getResources().getDisplayMetrics().density;
        this.interRegular = activity.getResources().getFont(R.font.inter_regular);
        this.interBold = activity.getResources().getFont(R.font.inter_bold);
        this.colorTextPrimary = activity.getColor(R.color.crispy_color_text_primary);
        this.colorTextSecondary = activity.getColor(R.color.crispy_color_text_secondary);
    }

    public boolean isShowing() {
        return showing;
    }

    public void show(GameEntry game) {
        if (game == null) return;
        cancelActiveProbes();
        currentGame = game;
        showing = true;
        activeSlot = ArtworkSlot.CARD;
        lastFocusedIndex.clear();

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0x44000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        CrispyGlassSurface.applyPanel(panel, activity, new SettingsPrefsStore(activity), 16f);
        int padH = Math.round(20f * dp);
        int padV = Math.round(16f * dp);
        panel.setPadding(padH, padV, padH, padV);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        int marginH = Math.round(48f * dp);
        plp.leftMargin = marginH;
        plp.rightMargin = marginH;
        plp.bottomMargin = Math.round(28f * dp);
        scrim.addView(panel, plp);

        // Top bar: title + slot label on left, [Card] [Backdrop] tabs on right
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(activity);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleColLp.rightMargin = Math.round(16f * dp);

        TextView titleTv = new TextView(activity);
        titleTv.setText(game.title);
        titleTv.setTextAppearance(R.style.TextAppearance_Crispy_SectionTitle);
        titleTv.setTypeface(interBold);
        titleTv.setTextColor(colorTextPrimary);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(titleTv);

        slotHintView = new TextView(activity);
        slotHintView.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        slotHintView.setTypeface(interRegular);
        slotHintView.setTextColor(colorTextSecondary);
        titleCol.addView(slotHintView);
        topBar.addView(titleCol, titleColLp);

        LinearLayout tabsRow = new LinearLayout(activity);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabCard = buildTabPill(activity.getString(R.string.crispy_art_slot_card), ArtworkSlot.CARD);
        tabBackdrop = buildTabPill(activity.getString(R.string.crispy_art_slot_backdrop), ArtworkSlot.BACKDROP);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabLp.leftMargin = Math.round(10f * dp);
        tabsRow.addView(tabCard);
        tabsRow.addView(tabBackdrop, tabLp);
        topBar.addView(tabsRow);
        panel.addView(topBar);

        // Non-focusable status line outside the strip
        statusView = new TextView(activity);
        statusView.setFocusable(false);
        statusView.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        statusView.setTypeface(interRegular);
        statusView.setTextColor(colorTextSecondary);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = Math.round(10f * dp);
        statusLp.bottomMargin = Math.round(10f * dp);
        panel.addView(statusView, statusLp);

        // Horizontal single-row strip
        scrollView = new HorizontalScrollView(activity);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setSmoothScrollingEnabled(true);
        scrollView.setClipToPadding(false);
        scrollView.setClipChildren(false);
        scrollView.setFocusable(false);
        scrollView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        int stripPad = Math.round(4f * dp);
        scrollView.setPadding(stripPad, stripPad, stripPad, stripPad);

        stripContainer = new LinearLayout(activity);
        stripContainer.setOrientation(LinearLayout.HORIZONTAL);
        stripContainer.setClipToPadding(false);
        stripContainer.setClipChildren(false);
        stripContainer.setGravity(Gravity.CENTER_VERTICAL);
        scrollView.addView(stripContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        rebuildStripForSlot(ArtworkSlot.CARD, true);
    }

    public void dismiss() {
        if (!showing) return;
        GameEntry returnGame = currentGame;
        showing = false;
        cancelActiveProbes();
        currentGame = null;
        tiles.clear();
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (callback != null && returnGame != null) {
            callback.onReturnToMenu(returnGame);
        }
    }

    private void cancelActiveProbes() {
        if (activeCancel != null) {
            activeCancel.set(true);
        }
    }

    private TextView buildTabPill(String label, ArtworkSlot slot) {
        TextView tv = new TextView(activity);
        tv.setId(View.generateViewId());
        tv.setText(label);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setTypeface(interRegular);
        tv.setTextSize(14f);
        tv.setTextColor(colorTextSecondary);
        tv.setBackgroundResource(R.drawable.crispy_filter_pill_bg);
        int ph = Math.round(16f * dp);
        int pv = Math.round(8f * dp);
        tv.setPadding(ph, pv, ph, pv);

        tv.setOnClickListener(v -> {
            if (activeSlot != slot) {
                switchSlot(slot, false);
            }
        });
        tv.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (activeSlot != ArtworkSlot.CARD) {
                    switchSlot(ArtworkSlot.CARD, false);
                    tabCard.requestFocus();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (activeSlot != ArtworkSlot.BACKDROP) {
                    switchSlot(ArtworkSlot.BACKDROP, false);
                    tabBackdrop.requestFocus();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusPreferredStripTile();
                return true;
            }
            return false;
        });
        return tv;
    }

    private void updateTabStyles() {
        boolean isCard = activeSlot == ArtworkSlot.CARD;
        tabCard.setSelected(isCard);
        tabCard.setTypeface(isCard ? interBold : interRegular);
        tabCard.setTextColor(isCard ? colorTextPrimary : colorTextSecondary);

        tabBackdrop.setSelected(!isCard);
        tabBackdrop.setTypeface(!isCard ? interBold : interRegular);
        tabBackdrop.setTextColor(!isCard ? colorTextPrimary : colorTextSecondary);

        String slotLabel = activity.getString(isCard ? R.string.crispy_art_slot_card : R.string.crispy_art_slot_backdrop);
        slotHintView.setText(slotLabel);
    }

    private void switchSlot(ArtworkSlot newSlot, boolean focusStrip) {
        if (currentGame == null) return;
        int currentStripIdx = getFocusedStripIndex();
        if (currentStripIdx >= 0) {
            lastFocusedIndex.put(activeSlot, currentStripIdx);
        }
        cancelActiveProbes();
        activeSlot = newSlot;
        rebuildStripForSlot(newSlot, focusStrip);
    }

    private int getFocusedStripIndex() {
        View focused = activity.getCurrentFocus();
        if (focused == null) return -1;
        for (int i = 0; i < tiles.size(); i++) {
            if (tiles.get(i).root == focused) return i;
        }
        return -1;
    }

    private void focusPreferredStripTile() {
        if (tiles.isEmpty()) return;
        Integer saved = lastFocusedIndex.get(activeSlot);
        int idx;
        if (saved != null && saved >= 0 && saved < tiles.size()) {
            idx = saved;
        } else {
            idx = findActiveTileIndex();
        }
        final int targetIdx = Math.max(0, Math.min(idx, tiles.size() - 1));
        View target = tiles.get(targetIdx).root;
        target.post(target::requestFocus);
    }

    private int findActiveTileIndex() {
        ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(activity, currentGame.id, activeSlot);
        for (int i = 0; i < tiles.size(); i++) {
            TileHandle t = tiles.get(i);
            if (t.mode == choice.mode) {
                if (choice.mode != ArtworkOverridesStore.Choice.Mode.PINNED
                        || (choice.uri != null && choice.uri.equals(t.uri))) {
                    return i;
                }
            }
        }
        return 0;
    }

    private void rebuildStripForSlot(ArtworkSlot slot, boolean focusStripOnOpen) {
        updateTabStyles();
        stripContainer.removeAllViews();
        tiles.clear();
        scrollView.scrollTo(0, 0);

        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancel = cancel;
        final GameEntry game = currentGame;
        final ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(activity, game.id, slot);
        final String pinnedUri = choice.mode == ArtworkOverridesStore.Choice.Mode.PINNED ? choice.uri : null;

        // 1. Fixed head tile: Auto (Card) or Match card (Backdrop)
        String autoLabel = activity.getString(
                slot == ArtworkSlot.CARD ? R.string.crispy_art_auto : R.string.crispy_art_match_card);
        TileHandle autoTile = createTile(
                ArtworkOverridesStore.Choice.Mode.AUTO,
                null,
                autoLabel,
                slot == ArtworkSlot.CARD ? R.drawable.ic_crispy_artwork : 0,
                0xFF1A1D24,
                slot
        );
        appendTile(autoTile);

        // 2. Fixed head tile: None (dark console tile / solid console tint)
        TileHandle noneTile = createTile(
                ArtworkOverridesStore.Choice.Mode.NONE,
                null,
                activity.getString(R.string.crispy_art_none),
                slot == ArtworkSlot.CARD ? game.platform.iconRes : 0,
                game.platform.backdropTint,
                slot
        );
        appendTile(noneTile);

        // 3. Immediate stable Current tile if slot currently has a pinned URI
        final TileHandle currentPinTile;
        hasPinnedTile = (pinnedUri != null);
        if (pinnedUri != null) {
            currentPinTile = createTile(
                    ArtworkOverridesStore.Choice.Mode.PINNED,
                    pinnedUri,
                    activity.getString(R.string.crispy_art_current) + " · " + activity.getString(R.string.crispy_art_loading),
                    0,
                    0xFF1A1D24,
                    slot
            );
            appendTile(currentPinTile);
        } else {
            currentPinTile = null;
        }

        updateActiveBadges();

        // Collect deduplicated candidate list (excluding pinned URI so it never duplicates)
        List<GameArtFetcher.ArtCandidate> allCandidates = GameArtFetcher.pickerCandidatesFor(game, slot);
        List<GameArtFetcher.ArtCandidate> extraCandidates = new ArrayList<>();
        for (GameArtFetcher.ArtCandidate c : allCandidates) {
            if (pinnedUri != null && pinnedUri.equals(c.uri)) continue;
            extraCandidates.add(c);
        }

        probeTotal = (currentPinTile != null ? 1 : 0) + extraCandidates.size();
        probeChecked = 0;
        extraValidCount = 0;
        updateStatusLine();

        if (focusStripOnOpen) {
            focusPreferredStripTile();
        }

        // Prioritize probing the current pinned tile first
        if (currentPinTile != null) {
            ImageArtCache.probePickerCandidate(activity, pinnedUri, slot, cancel, (uri, thumb, w, h, valid) -> {
                if (cancel.get() || !showing || activeSlot != slot) return;
                probeChecked++;
                if (valid && thumb != null && !thumb.isRecycled()) {
                    applyPreviewBitmap(currentPinTile, thumb, slot, game.title);
                } else {
                    if (currentPinTile.centerLabel != null) {
                        currentPinTile.centerLabel.setText(
                                activity.getString(R.string.crispy_art_current) + " · "
                                        + activity.getString(R.string.crispy_art_unavailable));
                        currentPinTile.centerLabel.setVisibility(View.VISIBLE);
                    }
                }
                updateStatusLine();
            });
        }

        // Append-only probes for remaining candidates
        for (GameArtFetcher.ArtCandidate cand : extraCandidates) {
            final String label = cand.label;
            ImageArtCache.probePickerCandidate(activity, cand.uri, slot, cancel, (uri, thumb, w, h, valid) -> {
                if (cancel.get() || !showing || activeSlot != slot) return;
                probeChecked++;
                if (valid && thumb != null && !thumb.isRecycled()) {
                    extraValidCount++;
                    TileHandle tile = createTile(
                            ArtworkOverridesStore.Choice.Mode.PINNED,
                            uri,
                            label,
                            0,
                            0xFF1A1D24,
                            slot
                    );
                    applyPreviewBitmap(tile, thumb, slot, slot == ArtworkSlot.CARD ? game.title : label);
                    appendTile(tile);
                    updateActiveBadges();
                }
                updateStatusLine();
            });
        }
    }

    private void updateStatusLine() {
        if (statusView == null) return;
        if (probeTotal == 0) {
            statusView.setText(R.string.crispy_art_no_more);
            statusView.setVisibility(View.VISIBLE);
            return;
        }
        if (probeChecked < probeTotal) {
            statusView.setText("Checking artwork · " + probeChecked + " of " + probeTotal);
            statusView.setVisibility(View.VISIBLE);
        } else if (extraValidCount == 0) {
            statusView.setText(R.string.crispy_art_no_more);
            statusView.setVisibility(View.VISIBLE);
        } else {
            statusView.setText("");
            statusView.setVisibility(View.GONE);
        }
    }

    private void applyPreviewBitmap(TileHandle tile, Bitmap thumb, ArtworkSlot slot, String caption) {
        tile.previewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.previewImage.setImageBitmap(thumb);
        tile.previewImage.setVisibility(View.VISIBLE);
        tile.centerLabel.setVisibility(View.GONE);
        tile.centerIcon.setVisibility(View.GONE);
        tile.scrim.setVisibility(View.VISIBLE);
        tile.titleOverlay.setText(caption);
        tile.titleOverlay.setVisibility(View.VISIBLE);
        if (slot == ArtworkSlot.BACKDROP) {
            tile.scrim.setAlpha(0.65f);
        } else {
            tile.scrim.setAlpha(1f);
        }
    }

    private TileHandle createTile(
            ArtworkOverridesStore.Choice.Mode mode,
            String uri,
            String label,
            int centerIconRes,
            int bgColor,
            ArtworkSlot slot
    ) {
        int tileW = Math.round(188f * dp);
        int tileH = Math.round(116f * dp);
        float radiusPx = activity.getResources().getDimension(R.dimen.crispy_radius_card);

        FrameLayout root = new FrameLayout(activity);
        root.setId(View.generateViewId());
        root.setFocusable(true);
        root.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(radiusPx);
        root.setBackground(bg);
        root.setClipToOutline(true);
        root.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });

        // Preview bitmap layer
        ImageView preview = new ImageView(activity);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setVisibility(View.GONE);
        root.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Lower dark gradient scrim (matches Carousel card preview)
        View scrim = new View(activity);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xCC000000}
        );
        scrim.setBackground(grad);
        scrim.setVisibility(View.GONE);
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(52f * dp), Gravity.BOTTOM);
        root.addView(scrim, scrimLp);

        // Title overlay at bottom-left for image tiles
        TextView titleOverlay = new TextView(activity);
        titleOverlay.setTypeface(interRegular);
        titleOverlay.setTextSize(12f);
        titleOverlay.setTextColor(colorTextPrimary);
        titleOverlay.setMaxLines(1);
        titleOverlay.setEllipsize(TextUtils.TruncateAt.END);
        titleOverlay.setVisibility(View.GONE);
        int tpH = Math.round(10f * dp);
        int tpB = Math.round(8f * dp);
        titleOverlay.setPadding(tpH, 0, tpH, tpB);
        FrameLayout.LayoutParams toLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(titleOverlay, toLp);

        // Center placeholder icon + label (for Auto / Match card / None / Loading / Unavailable)
        LinearLayout centerBox = new LinearLayout(activity);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER);
        centerBox.setPadding(Math.round(10f * dp), 0, Math.round(10f * dp), 0);

        ImageView centerIcon = new ImageView(activity);
        if (centerIconRes != 0) {
            centerIcon.setImageResource(centerIconRes);
            centerIcon.setAlpha(0.85f);
            centerIcon.setVisibility(View.VISIBLE);
        } else {
            centerIcon.setVisibility(View.GONE);
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                Math.round(28f * dp), Math.round(28f * dp));
        iconLp.bottomMargin = Math.round(6f * dp);
        centerBox.addView(centerIcon, iconLp);

        TextView centerLabel = new TextView(activity);
        centerLabel.setText(label);
        centerLabel.setTypeface(interBold);
        centerLabel.setTextSize(13f);
        centerLabel.setTextColor(colorTextPrimary);
        centerLabel.setGravity(Gravity.CENTER);
        centerLabel.setMaxLines(2);
        centerLabel.setEllipsize(TextUtils.TruncateAt.END);
        centerBox.addView(centerLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(centerBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top-right checkmark badge for active selection
        FrameLayout checkBadge = new FrameLayout(activity);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(0xDD0F1218);
        badgeBg.setStroke(Math.round(1.5f * dp), Color.WHITE);
        checkBadge.setBackground(badgeBg);
        ImageView checkIv = new ImageView(activity);
        checkIv.setImageResource(R.drawable.ic_crispy_check);
        int checkPad = Math.round(4f * dp);
        checkIv.setPadding(checkPad, checkPad, checkPad, checkPad);
        checkBadge.addView(checkIv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        checkBadge.setVisibility(View.GONE);
        int badgeSize = Math.round(24f * dp);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                badgeSize, badgeSize, Gravity.TOP | Gravity.END);
        badgeLp.topMargin = Math.round(8f * dp);
        badgeLp.rightMargin = Math.round(8f * dp);
        root.addView(checkBadge, badgeLp);

        // Crisp white focus outline ring
        View focusRing = new View(activity);
        focusRing.setBackgroundResource(R.drawable.crispy_focus_outline);
        focusRing.setVisibility(View.INVISIBLE);
        root.addView(focusRing, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileW, tileH);
        lp.rightMargin = Math.round(12f * dp);
        root.setLayoutParams(lp);

        TileHandle handle = new TileHandle(
                root, mode, uri, checkBadge, focusRing, preview, scrim, titleOverlay, centerLabel, centerIcon);

        root.setOnFocusChangeListener((v, hasFocus) -> {
            focusRing.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
            if (hasFocus) {
                int idx = tiles.indexOf(handle);
                if (idx >= 0) lastFocusedIndex.put(activeSlot, idx);
            }
        });

        root.setOnClickListener(v -> selectTile(handle));
        root.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                TextView targetTab = activeSlot == ArtworkSlot.CARD ? tabCard : tabBackdrop;
                targetTab.requestFocus();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                int idx = tiles.indexOf(handle);
                if (idx > 0) {
                    tiles.get(idx - 1).root.requestFocus();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                int idx = tiles.indexOf(handle);
                if (idx >= 0 && idx < tiles.size() - 1) {
                    tiles.get(idx + 1).root.requestFocus();
                }
                // Never wrap at the right edge; user presses Right again to enter newly appended tiles.
                return true;
            }
            return false;
        });

        return handle;
    }

    private void appendTile(TileHandle tile) {
        if (!tiles.isEmpty()) {
            TileHandle prev = tiles.get(tiles.size() - 1);
            prev.root.setNextFocusRightId(tile.root.getId());
            tile.root.setNextFocusLeftId(prev.root.getId());
        } else {
            tile.root.setNextFocusLeftId(tile.root.getId());
        }
        tile.root.setNextFocusRightId(tile.root.getId());
        TextView activeTab = activeSlot == ArtworkSlot.CARD ? tabCard : tabBackdrop;
        tile.root.setNextFocusUpId(activeTab.getId());
        tile.root.setNextFocusDownId(tile.root.getId());

        tiles.add(tile);
        stripContainer.addView(tile.root);
    }

    private void selectTile(TileHandle tile) {
        if (currentGame == null) return;
        switch (tile.mode) {
            case AUTO:
                ArtworkOverridesStore.setAuto(activity, currentGame.id, activeSlot);
                break;
            case NONE:
                ArtworkOverridesStore.setNone(activity, currentGame.id, activeSlot);
                break;
            case PINNED:
                ArtworkOverridesStore.setPinned(activity, currentGame.id, activeSlot, tile.uri);
                break;
        }
        updateActiveBadges();
        if (callback != null) {
            callback.onArtworkChanged(currentGame, activeSlot);
        }
        // Keep picker open so user can switch slots immediately.
    }

    private void updateActiveBadges() {
        if (currentGame == null) return;
        ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(activity, currentGame.id, activeSlot);
        for (TileHandle t : tiles) {
            boolean active = (t.mode == choice.mode)
                    && (choice.mode != ArtworkOverridesStore.Choice.Mode.PINNED
                    || (choice.uri != null && choice.uri.equals(t.uri)));
            t.checkBadge.setVisibility(active ? View.VISIBLE : View.GONE);
        }
    }
}
