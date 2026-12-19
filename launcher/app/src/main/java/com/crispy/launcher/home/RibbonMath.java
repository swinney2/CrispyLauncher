package com.crispy.launcher.home;

/** Pure math that feeds the uniforms of res/raw/ribbon.frag. Free of Android types for JVM tests. */
public final class RibbonMath {

    public static final int MAX_TILES = 16;
    public static final int SLOTS = 5;
    /** CarouselMath stops growing after slot 3; the ribbon needs one more slot past the screen edge. */
    public static final float SCALE_SLOT_4 = 0.46f;
    public static final float ROW_Y = OneLightTokens.ROW_Y;
    public static final int SCAN_TILE_COLOR = 0xFF7E8CA3;
    /** Same value as DR in ribbon.frag. At 0 the wave holds its shape. */
    public static final float SWAY_PER_SECOND = 0f;

    private static final float LIGHT_FOLLOW_SECONDS = OneLightTokens.LIGHT_TRAIL_MS / 1000f;
    private static final float CLOCK_WRAP = 628.3185307f;
    private static final float LIGHT_SETTLED = 0.0005f;

    /** ribbon.frag's icon box: ICON * 1.2 wide and tall, its center .816 above the row center (% of width). */
    private static final float ICON_HALF_BOX = 10.668f * 1.2f * 0.5f;
    private static final float ICON_LIFT = 0.816f;

    private RibbonMath() {}

    /** First pixel row that can hold part of an icon. Everything above is plain light. */
    public static int iconBandTop(int width, int height) {
        return Math.max(0, (int) Math.floor(height * ROW_Y - (ICON_HALF_BOX + ICON_LIFT) * width / 100f) - 1);
    }

    /** Pixel row just past the last one that can hold part of an icon. */
    public static int iconBandBottom(int width, int height) {
        return Math.min(height, (int) Math.ceil(height * ROW_Y + (ICON_HALF_BOX - ICON_LIFT) * width / 100f) + 1);
    }

    public static boolean wraps(int count) {
        return count >= CarouselMath.VISIBLE_SLOTS;
    }

    /** uK: scale of slots 0..4. */
    public static float[] slotScales() {
        float[] k = new float[SLOTS];
        for (int i = 0; i < SLOTS - 1; i++) k[i] = CarouselMath.scaleForDistance(i);
        k[SLOTS - 1] = SCALE_SLOT_4;
        return k;
    }

    /** uX: center offset of slots 0..4 in percent of the view width. */
    public static float[] slotOffsetsPercent(float centerCardWidth, float gapPx, float viewWidth) {
        float toPercent = 100f / viewWidth;
        float[] x = new float[SLOTS];
        for (int i = 0; i < SLOTS - 1; i++) {
            x[i] = CarouselMath.centerOffsetX(i, centerCardWidth, gapPx) * toPercent;
        }
        float lastStep = centerCardWidth * (CarouselMath.SCALE_OUT + SCALE_SLOT_4) * 0.5f + gapPx;
        x[SLOTS - 1] = x[SLOTS - 2] + lastStep * toPercent;
        return x;
    }

    /** uColor: sRGB tile colors converted to linear light (power 2.2), always MAX_TILES long. */
    public static float[] linearColors(int[] argb) {
        float[] out = new float[MAX_TILES * 3];
        for (int i = 0; i < Math.min(argb.length, MAX_TILES); i++) {
            out[i * 3] = linear(argb[i] >> 16);
            out[i * 3 + 1] = linear(argb[i] >> 8);
            out[i * 3 + 2] = linear(argb[i]);
        }
        return out;
    }

    private static float linear(int channel) {
        return (float) Math.pow((channel & 0xFF) / 255.0, 2.2);
    }

    /** uLight: trail pos by exp(-dt/LIGHT_FOLLOW_SECONDS), going the short way around rows that loop. */
    public static float followLight(float light, float pos, int count, float dtSeconds) {
        float behind = pos - light;
        if (wraps(count)) behind -= count * Math.round(behind / count);
        if (Math.abs(behind) < LIGHT_SETTLED) return pos;
        return pos - behind * (float) Math.exp(-dtSeconds / LIGHT_FOLLOW_SECONDS);
    }

    public static float advanceClock(float clock, float amount) {
        return (clock + amount) % CLOCK_WRAP;
    }
}
