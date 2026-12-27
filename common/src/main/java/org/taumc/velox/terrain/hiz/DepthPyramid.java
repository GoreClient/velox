package org.taumc.velox.terrain.hiz;

/**
 * Velox (a fork of Celeritas), 2026-12-17: a max-depth pyramid on the CPU. Level 0 is the base given (for example a
 * level read back from the GPU pyramid); each next level halves the size, rounding up, and keeps the farthest depth of
 * the texels it covers, so a box nearer than a texel's value is in front of everything drawn in that texel's area.
 *
 * <p>Every texel of level {@code k} covers {@code baseTexelSize << k} by {@code baseTexelSize << k} pixels of the
 * full-resolution depth buffer. Immutable once built.</p>
 */
public final class DepthPyramid {
    private final float[][] levels;
    private final int[] widths, heights;
    private final int baseTexelSize;
    private final int screenWidth, screenHeight;

    private DepthPyramid(float[][] levels, int[] widths, int[] heights, int baseTexelSize, int screenWidth, int screenHeight) {
        this.levels = levels;
        this.widths = widths;
        this.heights = heights;
        this.baseTexelSize = baseTexelSize;
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
    }

    /**
     * Builds the pyramid over a base level ({@code base[y * width + x]}, rows from the bottom of the screen up, as GL
     * reads them back).
     *
     * @param baseTexelSize full-resolution pixels per base texel along each axis (a power of two)
     */
    public static DepthPyramid build(float[] base, int width, int height, int baseTexelSize, int screenWidth, int screenHeight) {
        if (width <= 0 || height <= 0 || base.length < width * height) {
            throw new IllegalArgumentException("Bad base level " + width + "x" + height);
        }

        int count = 1;

        for (int w = width, h = height; w > 1 || h > 1; w = (w + 1) >> 1, h = (h + 1) >> 1) {
            count++;
        }

        float[][] levels = new float[count][];
        int[] widths = new int[count], heights = new int[count];
        levels[0] = base;
        widths[0] = width;
        heights[0] = height;

        for (int k = 1; k < count; k++) {
            int pw = widths[k - 1], ph = heights[k - 1];
            int w = (pw + 1) >> 1, h = (ph + 1) >> 1;
            float[] prev = levels[k - 1];
            float[] next = new float[w * h];

            for (int y = 0; y < h; y++) {
                int y0 = y * 2, y1 = Math.min(y0 + 1, ph - 1);

                for (int x = 0; x < w; x++) {
                    int x0 = x * 2, x1 = Math.min(x0 + 1, pw - 1);
                    next[y * w + x] = Math.max(Math.max(prev[y0 * pw + x0], prev[y0 * pw + x1]),
                            Math.max(prev[y1 * pw + x0], prev[y1 * pw + x1]));
                }
            }

            levels[k] = next;
            widths[k] = w;
            heights[k] = h;
        }

        return new DepthPyramid(levels, widths, heights, baseTexelSize, screenWidth, screenHeight);
    }

    public int levelCount() {
        return this.levels.length;
    }

    public int width(int level) {
        return this.widths[level];
    }

    public int height(int level) {
        return this.heights[level];
    }

    /** {@return full-resolution pixels covered by one texel of the level, along each axis} */
    public int texelSize(int level) {
        return this.baseTexelSize << level;
    }

    public int screenWidth() {
        return this.screenWidth;
    }

    public int screenHeight() {
        return this.screenHeight;
    }

    /** {@return the farthest depth over the given texel rectangle of a level, inclusive and clamped to the level} */
    public float maxDepth(int level, int x0, int y0, int x1, int y1) {
        int w = this.widths[level], h = this.heights[level];
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(w - 1, x1);
        y1 = Math.min(h - 1, y1);
        float[] data = this.levels[level];
        float max = 0.0f;

        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                max = Math.max(max, data[y * w + x]);
            }
        }

        return max;
    }
}
