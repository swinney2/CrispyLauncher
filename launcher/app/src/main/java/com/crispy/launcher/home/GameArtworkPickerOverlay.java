package com.crispy.launcher.home;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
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

import com.crispy.launcher.games.GameCatalog;
import com.crispy.launcher.games.GameEntry;
import com.crispy.launcher.games.GameMetadata;
import com.crispy.launcher.media.ArtworkOverridesStore;
import com.crispy.launcher.media.ArtworkPickerModel;
import com.crispy.launcher.media.ArtworkSlot;
import com.crispy.launcher.media.GameArtFetcher;
import com.crispy.launcher.media.ImageArtCache;
import com.crispy.launcher.media.SteamGridDbClient;
import com.crispy.launcher.media.SteamGridDbKeyStore;
import com.crispy.launcher.media.SteamGridDbMatcher;
import com.crispy.launcher.settings.SettingsPrefsStore;
import com.gathin.tvhome.R;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bottom-anchored frosted-glass Artwork Picker overlay for per-game, per-slot (Card / Backdrop) overrides.
 * - Groups choices in strict order: Local, Publisher, LaunchBox, SteamGridDB, Screenshots.
 * - Crops previews centered to the slot so thumbnails match what gets displayed 1:1.
 * - Progressive batch loading (12 at a time) keeps TV scrolling responsive.
 * - Calls SteamGridDB only when the picker opens (and hides it completely without a key).
 * - Keeps live blurred Backdrop preview, single white focus ring, and Back focus restore intact.
 */
public final class GameArtworkPickerOverlay {

    private static final String TAG = "Crispy.ArtPicker";
    private static final int BATCH_SIZE = ArtworkPickerModel.DEFAULT_BATCH_SIZE;
    private static final int LOAD_AHEAD_TILES = 4;
    private static final int MIN_INITIAL_VALID_TILES = 8;

    public interface Callback {
        void onArtworkChanged(GameEntry game, ArtworkSlot slot);
        void onReturnToMenu(GameEntry game);
    }

    private static final class TileHandle {
        final View root;
        final ArtworkOverridesStore.Choice.Mode mode;
        final String uri;
        final GameArtFetcher.ArtSource source;
        final String sourceLabel;
        final View checkBadge;
        final View focusRing;
        final ImageView previewImage;
        final View scrim;
        final TextView titleOverlay;
        final TextView centerLabel;
        final ImageView centerIcon;
        int width;
        int height;

        TileHandle(
                View root,
                ArtworkOverridesStore.Choice.Mode mode,
                String uri,
                GameArtFetcher.ArtSource source,
                String sourceLabel,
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
            this.source = source;
            this.sourceLabel = sourceLabel;
            this.checkBadge = checkBadge;
            this.focusRing = focusRing;
            this.previewImage = previewImage;
            this.scrim = scrim;
            this.titleOverlay = titleOverlay;
            this.centerLabel = centerLabel;
            this.centerIcon = centerIcon;
        }
    }

    private static final class ValidChoice {
        final String uri;
        final String label;
        final GameArtFetcher.ArtSource source;
        final Bitmap thumb;
        final int width;
        final int height;

        ValidChoice(String uri, String label, GameArtFetcher.ArtSource source, Bitmap thumb, int width, int height) {
            this.uri = uri;
            this.label = label;
            this.source = source;
            this.thumb = thumb;
            this.width = width;
            this.height = height;
        }
    }

    private final Activity activity;
    private final FrameLayout overlayHost;
    private final ViewGroup backgroundContent;
    private final Callback callback;
    private GlassLightSource glassLightSource;

    public void setGlassLightSource(GlassLightSource source) {
        this.glassLightSource = source;
    }
    private final float dp;
    private final Typeface asapRegular;
    private final Typeface asapBold;
    private final int colorTextPrimary;
    private final int colorTextSecondary;

    private boolean showing = false;
    private GameEntry currentGame;
    private ArtworkSlot activeSlot = ArtworkSlot.CARD;
    private AtomicBoolean activeCancel = new AtomicBoolean(true);
    private final Map<ArtworkSlot, String> lastFocusedUri = new EnumMap<>(ArtworkSlot.class);
    private final List<TileHandle> tiles = new ArrayList<>();

    private TextView tabCard;
    private TextView tabBackdrop;
    private TextView matchPill;
    private TextView choiceCountView;
    private OneLightGlowLayerView tabGlow;
    private TextView statusView;
    private TextView errorView;
    private HorizontalScrollView matchScroll;
    private LinearLayout matchRow;
    private HorizontalScrollView scrollView;
    private LinearLayout stripContainer;

    // Merged candidate state per active slot
    private List<GameArtFetcher.ArtCandidate> baseCandidates = new ArrayList<>();
    private List<GameArtFetcher.ArtCandidate> sgdbCandidates = new ArrayList<>();
    private List<GameArtFetcher.ArtCandidate> mergedCandidates = new ArrayList<>();
    private final Set<String> probedKeys = new HashSet<>();
    private final Map<String, ValidChoice> validByKey = new HashMap<>();

    private TileHandle currentPinTile;
    private String currentPinnedUri;
    private int nextBatchOffset = 0;
    private int pendingProbes = 0;
    private boolean sgdbLoading = false;
    private String sgdbErrorMessage = "";
    private List<SteamGridDbMatcher.SearchMatch> pendingSgdbChoices = new ArrayList<>();
    private boolean matchChooserExpanded = false;
    private String activeSgdbMatchLabel = "";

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
        this.asapRegular = activity.getResources().getFont(R.font.asap_regular);
        this.asapBold = activity.getResources().getFont(R.font.asap_bold);
        this.colorTextPrimary = activity.getColor(R.color.crispy_color_text_primary);
        this.colorTextSecondary = activity.getColor(R.color.crispy_color_text_secondary);
    }

    public boolean isShowing() {
        return showing;
    }

    public void show(GameEntry game) {
        if (game == null) return;
        SteamGridDbKeyStore.importPendingKeyIfPresent(activity);
        cancelActiveWork();
        currentGame = game;
        showing = true;
        activeSlot = ArtworkSlot.CARD;
        lastFocusedUri.clear();
        sgdbCandidates.clear();
        pendingSgdbChoices.clear();
        sgdbErrorMessage = "";
        matchChooserExpanded = false;
        activeSgdbMatchLabel = "";

        FrameLayout scrim = new FrameLayout(activity);
        scrim.setBackgroundColor(0xE607080B);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss());

        tabGlow = new OneLightGlowLayerView(activity);
        scrim.addView(tabGlow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        int padH = Math.round(20f * dp);
        int padV = Math.round(14f * dp);
        panel.setPadding(padH, padV, padH, padV);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        int marginH = Math.round(48f * dp);
        plp.leftMargin = marginH;
        plp.rightMargin = marginH;
        plp.bottomMargin = Math.round(24f * dp);
        scrim.addView(panel, plp);

        LinearLayout hero = new LinearLayout(activity);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout.LayoutParams heroParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        heroParams.setMarginStart(marginH);
        heroParams.setMarginEnd(marginH);
        scrim.addView(hero, heroParams);

        TextView titleTv = new TextView(activity);
        titleTv.setText(game.title);
        titleTv.setTextAppearance(R.style.TextAppearance_Crispy_HeroTitle);
        titleTv.setTextColor(colorTextPrimary);
        titleTv.setGravity(Gravity.CENTER);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        hero.addView(titleTv);

        choiceCountView = new TextView(activity);
        choiceCountView.setTextAppearance(R.style.TextAppearance_Crispy_HeroSubtitle);
        choiceCountView.setTextColor(colorTextPrimary);
        choiceCountView.setAlpha(OneLightTokens.SUBTITLE_ALPHA);
        choiceCountView.setGravity(Gravity.CENTER);
        hero.addView(choiceCountView);
        scrim.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left == oldRight - oldLeft && bottom - top == oldBottom - oldTop) return;
            hero.setTranslationY((bottom - top) * 0.265f);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    (right - left) * OneLightTokens.TITLE_SIZE_CQW / 100f);
        });

        FrameLayout topBar = new FrameLayout(activity);
        LinearLayout tabsRow = new LinearLayout(activity);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);

        matchPill = buildMatchPill();
        topBar.addView(matchPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL));

        tabCard = buildTabPill(activity.getString(R.string.crispy_art_slot_card), ArtworkSlot.CARD);
        tabBackdrop = buildTabPill(activity.getString(R.string.crispy_art_slot_backdrop), ArtworkSlot.BACKDROP);
        LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabLp.setMarginStart(Math.round(10f * dp));
        tabsRow.addView(tabCard);
        tabsRow.addView(tabBackdrop, tabLp);
        topBar.addView(tabsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        panel.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Status line: total choices + focused source + resolution
        statusView = new TextView(activity);
        statusView.setFocusable(false);
        statusView.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        statusView.setTypeface(asapRegular);
        statusView.setTextColor(colorTextSecondary);
        statusView.setMaxLines(1);
        statusView.setEllipsize(TextUtils.TruncateAt.END);
        statusView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = Math.round(8f * dp);
        panel.addView(statusView, statusLp);

        // Optional warning line when a source fails (never blocks other sources)
        errorView = new TextView(activity);
        errorView.setFocusable(false);
        errorView.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        errorView.setTypeface(asapRegular);
        errorView.setTextColor(0xFFF3B37A);
        errorView.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = Math.round(2f * dp);
        panel.addView(errorView, errLp);

        // Optional inline SteamGridDB match chooser bar (only visible when ambiguous or user taps Match pill)
        matchScroll = new HorizontalScrollView(activity);
        matchScroll.setHorizontalScrollBarEnabled(false);
        matchScroll.setFocusable(false);
        matchScroll.setVisibility(View.GONE);
        matchRow = new LinearLayout(activity);
        matchRow.setOrientation(LinearLayout.HORIZONTAL);
        matchRow.setGravity(Gravity.CENTER_VERTICAL);
        matchScroll.addView(matchRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams msLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        msLp.topMargin = Math.round(8f * dp);
        panel.addView(matchScroll, msLp);

        // Horizontal single-row grouped artwork strip
        scrollView = new HorizontalScrollView(activity);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setSmoothScrollingEnabled(true);
        scrollView.setClipToPadding(false);
        scrollView.setClipChildren(false);
        scrollView.setFocusable(false);
        scrollView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        int stripPad = Math.round(4f * dp);
        scrollView.setPadding(stripPad, stripPad, stripPad, stripPad);
        scrollView.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            int viewport = right - left;
            if (viewport <= 0 || viewport == oldRight - oldLeft) return;
            int sidePad = Math.round(viewport * 0.38f);
            stripContainer.setPadding(sidePad, 0, sidePad, 0);
        });
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        svLp.topMargin = Math.round(8f * dp);

        stripContainer = new LinearLayout(activity);
        stripContainer.setOrientation(LinearLayout.HORIZONTAL);
        stripContainer.setClipToPadding(false);
        stripContainer.setClipChildren(false);
        stripContainer.setGravity(Gravity.CENTER_VERTICAL);
        scrollView.addView(stripContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scrollView, svLp);

        overlayHost.removeAllViews();
        overlayHost.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        overlayHost.setVisibility(View.VISIBLE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        startSlotLoad(ArtworkSlot.CARD, true);
    }

    public void dismiss() {
        if (!showing) return;
        GameEntry returnGame = currentGame;
        showing = false;
        cancelActiveWork();
        currentGame = null;
        tiles.clear();
        overlayHost.removeAllViews();
        overlayHost.setVisibility(View.GONE);
        backgroundContent.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (callback != null && returnGame != null) {
            callback.onReturnToMenu(returnGame);
        }
    }

    private void cancelActiveWork() {
        if (activeCancel != null) {
            activeCancel.set(true);
        }
    }

    private TextView buildMatchPill() {
        TextView tv = new TextView(activity);
        tv.setId(View.generateViewId());
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setTypeface(asapRegular);
        tv.setTextSize(12f);
        tv.setTextColor(colorTextSecondary);
        CrispyGlassSurface.applyFilterPill(tv, activity, new SettingsPrefsStore(activity), glassLightSource);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(Math.round(220f * dp));
        int ph = Math.round(12f * dp);
        int pv = Math.round(7f * dp);
        tv.setPadding(ph, pv, ph, pv);
        tv.setVisibility(View.GONE);

        tv.setOnClickListener(v -> {
            if (currentGame == null || !SteamGridDbKeyStore.hasKey(activity)) return;
            if (pendingSgdbChoices.isEmpty()) {
                // Re-query SteamGridDB so user can pick a different game match
                ArtworkOverridesStore.clearSteamGridDbMatch(activity, currentGame.id);
                matchChooserExpanded = true;
                startSteamGridDbLookup(currentGame, activeSlot, activeCancel, true);
            } else {
                matchChooserExpanded = !matchChooserExpanded;
                renderMatchChooserBar();
                if (matchChooserExpanded && matchRow.getChildCount() > 0) {
                    matchRow.getChildAt(0).requestFocus();
                }
            }
        });
        tv.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                tabCard.requestFocus();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (matchScroll.getVisibility() == View.VISIBLE && matchRow.getChildCount() > 0) {
                    matchRow.getChildAt(0).requestFocus();
                } else {
                    focusPreferredStripTile();
                }
                return true;
            }
            return false;
        });
        return tv;
    }

    private TextView buildTabPill(String label, ArtworkSlot slot) {
        TextView tv = new TextView(activity);
        tv.setId(View.generateViewId());
        tv.setText(label);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setTypeface(asapRegular);
        tv.setTextSize(14f);
        tv.setTextColor(colorTextSecondary);
        tv.setOnFocusChangeListener((view, hasFocus) -> {
            updateTabStyles();
            if (hasFocus) {
                tabGlow.focusOn(view, OneLightGlowDrawable.Preset.SMALL, currentGame.platform.glowColor);
            }
        });
        int ph = Math.round(16f * dp);
        int pv = Math.round(8f * dp);
        tv.setPadding(ph, pv, ph, pv);

        tv.setOnClickListener(v -> {
            if (activeSlot != slot) {
                switchSlot(slot);
            }
        });
        tv.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                dismiss();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (slot == ArtworkSlot.BACKDROP) {
                    switchSlot(ArtworkSlot.CARD);
                    tabCard.requestFocus();
                } else if (matchPill.getVisibility() == View.VISIBLE) {
                    matchPill.requestFocus();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (slot == ArtworkSlot.CARD) {
                    switchSlot(ArtworkSlot.BACKDROP);
                    tabBackdrop.requestFocus();
                }
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (matchScroll.getVisibility() == View.VISIBLE && matchRow.getChildCount() > 0) {
                    matchRow.getChildAt(0).requestFocus();
                } else {
                    focusPreferredStripTile();
                }
                return true;
            }
            return false;
        });
        return tv;
    }

    private void updateTabStyles() {
        boolean isCard = activeSlot == ArtworkSlot.CARD;
        tabCard.setSelected(isCard);
        tabCard.setTypeface(isCard || tabCard.hasFocus() ? asapBold : asapRegular);
        tabCard.setTextColor(colorTextPrimary);
        tabCard.setAlpha(isCard || tabCard.hasFocus() ? 1f : OneLightTokens.QUIET_ALPHA);

        tabBackdrop.setSelected(!isCard);
        tabBackdrop.setTypeface(!isCard || tabBackdrop.hasFocus() ? asapBold : asapRegular);
        tabBackdrop.setTextColor(colorTextPrimary);
        tabBackdrop.setAlpha(!isCard || tabBackdrop.hasFocus() ? 1f : OneLightTokens.QUIET_ALPHA);

        boolean showMatch = SteamGridDbKeyStore.hasKey(activity)
                && (!activeSgdbMatchLabel.isEmpty() || !pendingSgdbChoices.isEmpty());
        if (showMatch) {
            String pillText = !activeSgdbMatchLabel.isEmpty()
                    ? "Match: " + activeSgdbMatchLabel
                    : "Choose SteamGridDB match";
            matchPill.setText(pillText);
            matchPill.setVisibility(View.VISIBLE);
        } else {
            matchPill.setVisibility(View.GONE);
        }
    }

    private void switchSlot(ArtworkSlot newSlot) {
        if (currentGame == null) return;
        TileHandle focused = getFocusedTile();
        if (focused != null) {
            lastFocusedUri.put(activeSlot, focusedKeyFor(focused));
        }
        cancelActiveWork();
        activeSlot = newSlot;
        startSlotLoad(newSlot, false);
    }

    private String focusedKeyFor(TileHandle t) {
        if (t.mode == ArtworkOverridesStore.Choice.Mode.AUTO) return "__AUTO__";
        if (t.mode == ArtworkOverridesStore.Choice.Mode.NONE) return "__NONE__";
        return t.uri == null ? "" : t.uri;
    }

    private TileHandle getFocusedTile() {
        View focused = activity.getCurrentFocus();
        if (focused == null) return null;
        for (TileHandle t : tiles) {
            if (t.root == focused) return t;
        }
        return null;
    }

    private int getFocusedTileIndex() {
        View focused = activity.getCurrentFocus();
        if (focused == null) return -1;
        for (int i = 0; i < tiles.size(); i++) {
            if (tiles.get(i).root == focused) return i;
        }
        return -1;
    }

    private void focusPreferredStripTile() {
        if (tiles.isEmpty()) return;
        String saved = lastFocusedUri.get(activeSlot);
        int idx = -1;
        if (saved != null) {
            for (int i = 0; i < tiles.size(); i++) {
                if (saved.equals(focusedKeyFor(tiles.get(i)))) {
                    idx = i;
                    break;
                }
            }
        }
        if (idx < 0) idx = findActiveTileIndex();
        final int targetIdx = Math.max(0, Math.min(idx, tiles.size() - 1));
        View target = tiles.get(targetIdx).root;
        target.post(target::requestFocus);
    }

    private int findActiveTileIndex() {
        if (currentGame == null) return 0;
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

    private void startSlotLoad(ArtworkSlot slot, boolean focusStripOnOpen) {
        final AtomicBoolean cancel = new AtomicBoolean(false);
        activeCancel = cancel;
        final GameEntry game = currentGame;
        if (game == null) return;

        ArtworkOverridesStore.Choice choice = ArtworkOverridesStore.get(activity, game.id, slot);
        currentPinnedUri = choice.mode == ArtworkOverridesStore.Choice.Mode.PINNED ? choice.uri : null;

        baseCandidates = GameArtFetcher.pickerCandidatesFor(game, slot);
        sgdbCandidates = new ArrayList<>();
        probedKeys.clear();
        validByKey.clear();
        nextBatchOffset = 0;
        pendingProbes = 0;
        sgdbErrorMessage = "";
        sgdbLoading = false;

        mergedCandidates = ArtworkPickerModel.mergeAndDeduplicate(baseCandidates, sgdbCandidates, currentPinnedUri);
        renderStripFromCurrentState(focusStripOnOpen ? null : lastFocusedUri.get(slot));
        updateTabStyles();

        if (focusStripOnOpen) {
            focusPreferredStripTile();
        }

        // Probe current pinned tile first if present
        if (currentPinnedUri != null && currentPinTile != null) {
            final TileHandle pinTile = currentPinTile;
            boolean isRetro = currentPinnedUri.contains("/Named_Snaps/") || currentPinnedUri.contains("/Named_Titles/");
            ImageArtCache.probePickerCandidate(activity, currentPinnedUri, currentPinnedUri, slot, isRetro, 0, 0, cancel,
                    (uri, thumb, w, h, valid) -> {
                        if (cancel.get() || !showing || activeSlot != slot) return;
                        pinTile.width = w;
                        pinTile.height = h;
                        if (valid && thumb != null && !thumb.isRecycled()) {
                            applyPreviewBitmap(pinTile, thumb, slot, game.title);
                        } else if (pinTile.centerLabel != null) {
                            pinTile.centerLabel.setText(
                                    activity.getString(R.string.crispy_art_current) + " · "
                                            + activity.getString(R.string.crispy_art_unavailable));
                            pinTile.centerLabel.setVisibility(View.VISIBLE);
                        }
                        updateStatusLine();
                    });
        }

        // Kick off first batch of 12 local/publisher/launchbox/screenshot probes immediately
        loadNextBatch(slot, cancel);

        // Kick off opt-in SteamGridDB lookup (only when API key is configured)
        if (SteamGridDbKeyStore.hasKey(activity)) {
            startSteamGridDbLookup(game, slot, cancel, false);
        } else {
            activeSgdbMatchLabel = "";
            pendingSgdbChoices.clear();
            matchChooserExpanded = false;
            renderMatchChooserBar();
            updateTabStyles();
        }
    }

    private void startSteamGridDbLookup(
            GameEntry game,
            ArtworkSlot slot,
            AtomicBoolean cancel,
            boolean forceShowChooser
    ) {
        ArtworkOverridesStore.SteamGridDbMatch saved = ArtworkOverridesStore.getSteamGridDbMatch(activity, game.id);
        if (!forceShowChooser && saved != null) {
            if (saved.skipped) {
                activeSgdbMatchLabel = "Skipped";
                updateTabStyles();
                return;
            }
            activeSgdbMatchLabel = saved.name;
            updateTabStyles();
            fetchSteamGridDbAssets(saved.id, slot, cancel);
            return;
        }

        sgdbLoading = true;
        sgdbErrorMessage = "";
        updateStatusLine();

        GameMetadata meta = GameCatalog.find(game);
        int expectedYear = 0;
        if (meta != null && meta.year != null && !meta.year.isEmpty()) {
            try {
                expectedYear = Integer.parseInt(meta.year.trim());
            } catch (NumberFormatException ignored) {}
        }

        SteamGridDbClient.searchAndDecide(activity, game, expectedYear, cancel, (error, decision) -> {
            if (cancel.get() || !showing || activeSlot != slot) return;
            if (error == SteamGridDbClient.ErrorKind.NO_KEY) {
                sgdbLoading = false;
                updateTabStyles();
                updateStatusLine();
                return;
            }
            if (error != SteamGridDbClient.ErrorKind.NONE) {
                sgdbLoading = false;
                sgdbErrorMessage = errorMessageFor(error);
                updateStatusLine();
                return;
            }
            pendingSgdbChoices = new ArrayList<>(decision.choices);
            if (!forceShowChooser && decision.confident && decision.autoMatch != null) {
                SteamGridDbMatcher.SearchMatch m = decision.autoMatch;
                ArtworkOverridesStore.setSteamGridDbMatch(activity, game.id, m.id, m.name);
                activeSgdbMatchLabel = m.displayLabel();
                matchChooserExpanded = false;
                renderMatchChooserBar();
                updateTabStyles();
                fetchSteamGridDbAssets(m.id, slot, cancel);
            } else {
                sgdbLoading = false;
                activeSgdbMatchLabel = "";
                matchChooserExpanded = !pendingSgdbChoices.isEmpty();
                renderMatchChooserBar();
                updateTabStyles();
                updateStatusLine();
            }
        });
    }

    private void fetchSteamGridDbAssets(int sgdbId, ArtworkSlot slot, AtomicBoolean cancel) {
        sgdbLoading = true;
        sgdbErrorMessage = "";
        updateStatusLine();

        SteamGridDbClient.fetchAssets(activity, sgdbId, slot, cancel, (error, items) -> {
            if (cancel.get() || !showing || activeSlot != slot) return;
            sgdbLoading = false;
            if (error != SteamGridDbClient.ErrorKind.NONE && error != SteamGridDbClient.ErrorKind.NO_RESULTS) {
                sgdbErrorMessage = errorMessageFor(error);
                updateStatusLine();
                return;
            }
            sgdbCandidates = new ArrayList<>(items);
            mergedCandidates = ArtworkPickerModel.mergeAndDeduplicate(baseCandidates, sgdbCandidates, currentPinnedUri);
            // Reset batch offset to scan newly merged SteamGridDB items that aren't probed yet
            nextBatchOffset = 0;
            loadNextBatch(slot, cancel);
            updateStatusLine();
        });
    }

    private String errorMessageFor(SteamGridDbClient.ErrorKind error) {
        switch (error) {
            case UNAUTHORIZED:
                return "SteamGridDB key rejected \u2014 update it in Settings";
            case RATE_LIMITED:
                return "SteamGridDB limit reached \u2014 try again later";
            case NETWORK:
                return "SteamGridDB unavailable \u2014 showing other sources";
            case NO_RESULTS:
            case NO_KEY:
            case NONE:
            default:
                return "";
        }
    }

    private void renderMatchChooserBar() {
        matchRow.removeAllViews();
        if (!matchChooserExpanded || pendingSgdbChoices.isEmpty() || currentGame == null) {
            matchScroll.setVisibility(View.GONE);
            return;
        }
        TextView prompt = new TextView(activity);
        prompt.setText("SteamGridDB match:");
        prompt.setTextAppearance(R.style.TextAppearance_Crispy_Caption);
        prompt.setTextColor(colorTextSecondary);
        prompt.setFocusable(false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.rightMargin = Math.round(10f * dp);
        matchRow.addView(prompt, plp);

        for (SteamGridDbMatcher.SearchMatch m : pendingSgdbChoices) {
            TextView pill = makeChoicePill(m.displayLabel(), () -> {
                if (currentGame == null) return;
                ArtworkOverridesStore.setSteamGridDbMatch(activity, currentGame.id, m.id, m.name);
                activeSgdbMatchLabel = m.displayLabel();
                matchChooserExpanded = false;
                renderMatchChooserBar();
                updateTabStyles();
                fetchSteamGridDbAssets(m.id, activeSlot, activeCancel);
                focusPreferredStripTile();
            });
            matchRow.addView(pill);
        }

        TextView skip = makeChoicePill("Skip", () -> {
            if (currentGame == null) return;
            ArtworkOverridesStore.skipSteamGridDbMatch(activity, currentGame.id);
            activeSgdbMatchLabel = "Skipped";
            matchChooserExpanded = false;
            renderMatchChooserBar();
            updateTabStyles();
            focusPreferredStripTile();
        });
        matchRow.addView(skip);
        matchScroll.setVisibility(View.VISIBLE);
    }

    private TextView makeChoicePill(String label, Runnable onClick) {
        TextView tv = new TextView(activity);
        tv.setId(View.generateViewId());
        tv.setText(label);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setTypeface(asapRegular);
        tv.setTextSize(12f);
        tv.setTextColor(colorTextPrimary);
        CrispyGlassSurface.applyFilterPill(tv, activity, new SettingsPrefsStore(activity), glassLightSource);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMaxWidth(Math.round(280f * dp));
        int ph = Math.round(12f * dp);
        int pv = Math.round(6f * dp);
        tv.setPadding(ph, pv, ph, pv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(8f * dp);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> onClick.run());
        tv.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                matchChooserExpanded = false;
                renderMatchChooserBar();
                focusPreferredStripTile();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                (activeSlot == ArtworkSlot.CARD ? tabCard : tabBackdrop).requestFocus();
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

    private void loadNextBatch(ArtworkSlot slot, AtomicBoolean cancel) {
        if (currentGame == null || cancel.get() || !showing || activeSlot != slot) return;
        List<GameArtFetcher.ArtCandidate> toProbe = new ArrayList<>();
        while (nextBatchOffset < mergedCandidates.size() && toProbe.size() < BATCH_SIZE) {
            GameArtFetcher.ArtCandidate c = mergedCandidates.get(nextBatchOffset++);
            String key = ArtworkPickerModel.canonicalUriKey(c.uri);
            if (!key.isEmpty() && probedKeys.add(key)) {
                toProbe.add(c);
            }
        }
        if (toProbe.isEmpty()) {
            updateStatusLine();
            logCountsSummary();
            return;
        }
        pendingProbes += toProbe.size();
        updateStatusLine();

        final GameEntry game = currentGame;
        for (GameArtFetcher.ArtCandidate cand : toProbe) {
            final String key = ArtworkPickerModel.canonicalUriKey(cand.uri);
            if (!cand.fallbackUris.isEmpty()) {
                ImageArtCache.probePickerVariants(activity, cand.fallbackUris, slot, cand.isRetroScreenshot(), cancel,
                        (resolvedUri, thumb, w, h, valid) -> {
                            if (cancel.get() || !showing || activeSlot != slot) return;
                            pendingProbes = Math.max(0, pendingProbes - 1);
                            if (valid && thumb != null && !thumb.isRecycled()) {
                                String resolvedKey = ArtworkPickerModel.canonicalUriKey(resolvedUri);
                                if (!validByKey.containsKey(resolvedKey)) {
                                    validByKey.put(key, new ValidChoice(resolvedUri, cand.label, cand.source, thumb, w, h));
                                    rebuildStripPreservingFocus();
                                }
                            }
                            onBatchProbeCompleted(slot, cancel);
                        });
            } else {
                ImageArtCache.probePickerCandidate(
                        activity,
                        cand.uri,
                        cand.thumbUri,
                        slot,
                        cand.isRetroScreenshot(),
                        cand.width,
                        cand.height,
                        cancel,
                        (uri, thumb, w, h, valid) -> {
                            if (cancel.get() || !showing || activeSlot != slot) return;
                            pendingProbes = Math.max(0, pendingProbes - 1);
                            if (valid && thumb != null && !thumb.isRecycled()) {
                                validByKey.put(key, new ValidChoice(uri, cand.label, cand.source, thumb, w, h));
                                rebuildStripPreservingFocus();
                            }
                            onBatchProbeCompleted(slot, cancel);
                        });
            }
        }
    }

    private void onBatchProbeCompleted(ArtworkSlot slot, AtomicBoolean cancel) {
        if (pendingProbes == 0) {
            // Auto-pull another batch if the first batch had lots of dead/small images.
            if (validByKey.size() < MIN_INITIAL_VALID_TILES && nextBatchOffset < mergedCandidates.size()) {
                loadNextBatch(slot, cancel);
                return;
            }
            logCountsSummary();
        }
        updateStatusLine();
    }

    private void rebuildStripPreservingFocus() {
        TileHandle focused = getFocusedTile();
        String preserveKey = focused != null ? focusedKeyFor(focused) : lastFocusedUri.get(activeSlot);
        int prevScrollX = scrollView != null ? scrollView.getScrollX() : 0;
        renderStripFromCurrentState(preserveKey);
        if (scrollView != null && prevScrollX > 0) {
            scrollView.post(() -> scrollView.scrollTo(prevScrollX, 0));
        }
    }

    private void renderStripFromCurrentState(String preserveFocusKey) {
        GameEntry game = currentGame;
        if (game == null) return;
        ArtworkSlot slot = activeSlot;

        stripContainer.removeAllViews();
        tiles.clear();

        // 1. Fixed head tile: Auto (Card) or Match card (Backdrop)
        String autoLabel = activity.getString(
                slot == ArtworkSlot.CARD ? R.string.crispy_art_auto : R.string.crispy_art_match_card);
        TileHandle autoTile = createTile(
                ArtworkOverridesStore.Choice.Mode.AUTO,
                null,
                null,
                autoLabel,
                slot == ArtworkSlot.CARD ? R.drawable.ic_crispy_artwork : 0,
                0xFF1A1D24
        );
        appendTile(autoTile);

        // 2. Fixed head tile: None
        TileHandle noneTile = createTile(
                ArtworkOverridesStore.Choice.Mode.NONE,
                null,
                null,
                activity.getString(R.string.crispy_art_none),
                slot == ArtworkSlot.CARD ? game.platform.iconRes : 0,
                game.platform.backdropTint
        );
        appendTile(noneTile);

        // 3. Fixed head tile: Current pin (never dropped or duplicated)
        if (currentPinnedUri != null) {
            TileHandle pinTile = createTile(
                    ArtworkOverridesStore.Choice.Mode.PINNED,
                    currentPinnedUri,
                    null,
                    activity.getString(R.string.crispy_art_current),
                    0,
                    0xFF1A1D24
            );
            int[] dims = ArtworkOverridesStore.getCachedDims(activity, currentPinnedUri);
            if (dims != null && dims[0] > 0) {
                pinTile.width = dims[0];
                pinTile.height = dims[1];
            }
            if (currentPinTile != null && currentPinTile.previewImage.getDrawable() != null) {
                pinTile.previewImage.setImageDrawable(currentPinTile.previewImage.getDrawable());
                pinTile.previewImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
                pinTile.previewImage.setVisibility(View.VISIBLE);
                pinTile.centerLabel.setVisibility(View.GONE);
                pinTile.centerIcon.setVisibility(View.GONE);
                pinTile.scrim.setVisibility(View.VISIBLE);
                pinTile.titleOverlay.setText(game.title);
                pinTile.titleOverlay.setVisibility(View.VISIBLE);
                pinTile.scrim.setAlpha(slot == ArtworkSlot.BACKDROP ? 0.65f : 1f);
            }
            currentPinTile = pinTile;
            appendTile(pinTile);
        } else {
            currentPinTile = null;
        }

        // 4. Valid choices rendered in strict grouped order:
        //    Local -> Publisher -> LaunchBox -> SteamGridDB -> Screenshots
        GameArtFetcher.ArtSource lastSource = null;
        Set<String> renderedKeys = new HashSet<>();
        if (currentPinnedUri != null) {
            renderedKeys.add(ArtworkPickerModel.canonicalUriKey(currentPinnedUri));
        }

        for (GameArtFetcher.ArtCandidate cand : mergedCandidates) {
            String key = ArtworkPickerModel.canonicalUriKey(cand.uri);
            ValidChoice vc = validByKey.get(key);
            if (vc == null || vc.thumb == null || vc.thumb.isRecycled()) continue;
            if (!renderedKeys.add(ArtworkPickerModel.canonicalUriKey(vc.uri))) continue;

            if (vc.source != lastSource) {
                appendGroupDivider(vc.source.label);
                lastSource = vc.source;
            }
            TileHandle tile = createTile(
                    ArtworkOverridesStore.Choice.Mode.PINNED,
                    vc.uri,
                    vc.source,
                    vc.label,
                    0,
                    0xFF1A1D24
            );
            tile.width = vc.width;
            tile.height = vc.height;
            String caption = slot == ArtworkSlot.CARD ? game.title : vc.label;
            applyPreviewBitmap(tile, vc.thumb, slot, caption);
            appendTile(tile);
        }

        updateActiveBadges();

        if (preserveFocusKey != null) {
            for (TileHandle t : tiles) {
                if (preserveFocusKey.equals(focusedKeyFor(t))) {
                    t.root.requestFocus();
                    break;
                }
            }
        }
        updateStatusLine();
    }

    private void appendGroupDivider(String groupTitle) {
        LinearLayout divider = new LinearLayout(activity);
        divider.setOrientation(LinearLayout.VERTICAL);
        divider.setGravity(Gravity.CENTER_VERTICAL);
        divider.setFocusable(false);
        divider.setClickable(false);
        int padH = Math.round(6f * dp);
        divider.setPadding(padH, 0, Math.round(10f * dp), 0);

        View line = new View(activity);
        line.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                Math.round(1f * dp), Math.round(28f * dp));
        llp.gravity = Gravity.CENTER_HORIZONTAL;
        llp.bottomMargin = Math.round(6f * dp);
        divider.addView(line, llp);

        TextView label = new TextView(activity);
        label.setText(groupTitle);
        label.setTypeface(asapBold);
        label.setTextSize(10f);
        label.setTextColor(colorTextSecondary);
        label.setSingleLine(true);
        divider.addView(label);

        stripContainer.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(116f * dp)));
    }

    private int countUnprobedCandidates() {
        int unprobed = 0;
        for (GameArtFetcher.ArtCandidate c : mergedCandidates) {
            String key = ArtworkPickerModel.canonicalUriKey(c.uri);
            if (!key.isEmpty() && !probedKeys.contains(key)) {
                unprobed++;
            }
        }
        return unprobed;
    }

    private void updateStatusLine() {
        if (statusView == null) return;
        int unprobed = countUnprobedCandidates();
        int totalChoices = validByKey.size() + unprobed + (currentPinnedUri != null ? 1 : 0);
        choiceCountView.setText(totalChoices + (totalChoices == 1 ? " choice" : " choices"));
        StringBuilder sb = new StringBuilder();

        TileHandle focused = getFocusedTile();
        if (focused != null && focused.mode == ArtworkOverridesStore.Choice.Mode.PINNED) {
            String src = focused.source != null ? focused.source.label : "Current";
            sb.append(src);
            if (focused.width > 0 && focused.height > 0) {
                sb.append(" (").append(focused.width).append("\u00D7").append(focused.height).append(")");
            }
        } else if (focused != null) {
            sb.append(focused.sourceLabel);
        }

        if (pendingProbes > 0 || sgdbLoading) {
            if (sb.length() != 0) sb.append(" \u00B7 ");
            sb.append("Loading\u2026");
        } else if (totalChoices == 0) {
            if (sb.length() != 0) sb.append(" \u00B7 ");
            sb.append(activity.getString(R.string.crispy_art_no_more));
        }

        statusView.setText(sb.toString());
        statusView.setVisibility(View.VISIBLE);

        if (errorView != null) {
            if (sgdbErrorMessage != null && !sgdbErrorMessage.isEmpty()) {
                errorView.setText(sgdbErrorMessage);
                errorView.setVisibility(View.VISIBLE);
            } else {
                errorView.setVisibility(View.GONE);
            }
        }
    }

    private void logCountsSummary() {
        if (currentGame == null) return;
        Map<GameArtFetcher.ArtSource, Integer> loaded = new EnumMap<>(GameArtFetcher.ArtSource.class);
        for (ValidChoice vc : validByKey.values()) {
            loaded.put(vc.source, loaded.getOrDefault(vc.source, 0) + 1);
        }
        Map<GameArtFetcher.ArtSource, Integer> avail = new EnumMap<>(GameArtFetcher.ArtSource.class);
        for (GameArtFetcher.ArtCandidate c : mergedCandidates) {
            avail.put(c.source, avail.getOrDefault(c.source, 0) + 1);
        }
        int unprobed = countUnprobedCandidates();
        int availableTotal = validByKey.size() + unprobed;
        Log.i(TAG, "Picker summary game='" + currentGame.title + "' slot=" + activeSlot.key
                + " loadedValid=" + validByKey.size()
                + " availableTotal=" + availableTotal
                + " merged=" + mergedCandidates.size()
                + " local=" + loaded.getOrDefault(GameArtFetcher.ArtSource.LOCAL, 0) + "/" + avail.getOrDefault(GameArtFetcher.ArtSource.LOCAL, 0)
                + " pub=" + loaded.getOrDefault(GameArtFetcher.ArtSource.PUBLISHER, 0) + "/" + avail.getOrDefault(GameArtFetcher.ArtSource.PUBLISHER, 0)
                + " lb=" + loaded.getOrDefault(GameArtFetcher.ArtSource.LAUNCHBOX, 0) + "/" + avail.getOrDefault(GameArtFetcher.ArtSource.LAUNCHBOX, 0)
                + " sgdb=" + loaded.getOrDefault(GameArtFetcher.ArtSource.STEAMGRIDDB, 0) + "/" + avail.getOrDefault(GameArtFetcher.ArtSource.STEAMGRIDDB, 0)
                + " shots=" + loaded.getOrDefault(GameArtFetcher.ArtSource.SCREENSHOTS, 0) + "/" + avail.getOrDefault(GameArtFetcher.ArtSource.SCREENSHOTS, 0)
                + (sgdbErrorMessage.isEmpty() ? "" : " sgdbErr=" + sgdbErrorMessage));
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
        tile.scrim.setAlpha(slot == ArtworkSlot.BACKDROP ? 0.65f : 1f);
    }

    private TileHandle createTile(
            ArtworkOverridesStore.Choice.Mode mode,
            String uri,
            GameArtFetcher.ArtSource source,
            String label,
            int centerIconRes,
            int bgColor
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

        ImageView preview = new ImageView(activity);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setVisibility(View.GONE);
        root.addView(preview, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(activity);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xCC000000}
        );
        scrim.setBackground(grad);
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(52f * dp), Gravity.BOTTOM));

        TextView titleOverlay = new TextView(activity);
        titleOverlay.setTypeface(asapRegular);
        titleOverlay.setTextSize(12f);
        titleOverlay.setTextColor(colorTextPrimary);
        titleOverlay.setMaxLines(1);
        titleOverlay.setEllipsize(TextUtils.TruncateAt.END);
        titleOverlay.setVisibility(View.GONE);
        int tpH = Math.round(10f * dp);
        int tpB = Math.round(8f * dp);
        titleOverlay.setPadding(tpH, 0, tpH, tpB);
        root.addView(titleOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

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
        centerLabel.setTypeface(asapBold);
        centerLabel.setTextSize(13f);
        centerLabel.setTextColor(colorTextPrimary);
        centerLabel.setGravity(Gravity.CENTER);
        centerLabel.setMaxLines(2);
        centerLabel.setEllipsize(TextUtils.TruncateAt.END);
        centerBox.addView(centerLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(centerBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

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

        View focusRing = new View(activity);
        focusRing.setBackgroundResource(R.drawable.crispy_focus_outline);
        focusRing.setVisibility(View.INVISIBLE);
        root.addView(focusRing, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tileW, tileH);
        lp.rightMargin = Math.round(10f * dp);
        root.setLayoutParams(lp);

        TileHandle handle = new TileHandle(
                root, mode, uri, source, label, checkBadge, focusRing, preview, scrim, titleOverlay, centerLabel, centerIcon);

        root.setOnFocusChangeListener((v, hasFocus) -> {
            focusRing.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
            if (hasFocus) {
                lastFocusedUri.put(activeSlot, focusedKeyFor(handle));
                tabGlow.returnToRow(currentGame.platform.glowColor);
                v.post(() -> {
                    if (showing && v.hasFocus()) {
                        int centered = v.getLeft() + v.getWidth() / 2 - scrollView.getWidth() / 2;
                        scrollView.smoothScrollTo(Math.max(0, centered), 0);
                    }
                });
                updateStatusLine();
                int idx = tiles.indexOf(handle);
                if (idx >= 0 && idx >= tiles.size() - LOAD_AHEAD_TILES
                        && pendingProbes == 0
                        && nextBatchOffset < mergedCandidates.size()) {
                    loadNextBatch(activeSlot, activeCancel);
                }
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
                if (matchScroll.getVisibility() == View.VISIBLE && matchRow.getChildCount() > 0) {
                    matchRow.getChildAt(0).requestFocus();
                } else {
                    (activeSlot == ArtworkSlot.CARD ? tabCard : tabBackdrop).requestFocus();
                }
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
