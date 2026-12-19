package com.crispy.launcher.home;

/**
 * One Left/Right slide of the light ribbon, as an immutable snapshot. The carousel (main thread)
 * makes it and the render thread reads its position at each frame's own time, without locks.
 */
public final class CarouselSlide {

    public static final long RIBBON_SLIDE_NANOS = OneLightTokens.SLIDE_MS * 1_000_000L;

    public final int selectedIndex;
    public final float startOffset;
    public final long startNanos;
    public final long durationNanos;

    private CarouselSlide(int selectedIndex, float startOffset, long startNanos, long durationNanos) {
        this.selectedIndex = selectedIndex;
        this.startOffset = startOffset;
        this.startNanos = startNanos;
        this.durationNanos = durationNanos;
    }

    /** Resting on a tile, with no motion. */
    public static CarouselSlide at(int index) {
        return new CarouselSlide(index, 0f, 0L, 0L);
    }

    /**
     * Continue from wherever this slide is now to nextIndex. Rows that loop take the single step
     * across the seam; shorter rows travel back over the tiles in between.
     */
    public CarouselSlide stepTo(int nextIndex, int delta, int count, long nowNanos) {
        int travel = RibbonMath.wraps(count) ? delta : nextIndex - selectedIndex;
        return new CarouselSlide(nextIndex, offsetAt(nowNanos) + travel, nowNanos, RIBBON_SLIDE_NANOS);
    }

    /** Slide offset in slots, easing out to 0 (cubic). */
    public float offsetAt(long nowNanos) {
        if (!isMovingAt(nowNanos)) return 0f;
        float left = 1f - Math.max(0L, nowNanos - startNanos) / (float) durationNanos;
        return startOffset * left * left * left;
    }

    public float positionAt(long nowNanos) {
        return selectedIndex - offsetAt(nowNanos);
    }

    public boolean isMovingAt(long nowNanos) {
        return startOffset != 0f && nowNanos - startNanos < durationNanos;
    }
}
