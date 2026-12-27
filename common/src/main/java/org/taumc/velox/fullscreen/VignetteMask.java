package org.taumc.velox.fullscreen;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the vignette can change the image, from its texture: Minecraft blends it as {@code dst * (1 - texel * colour)},
 * so a texel whose value times the colour rounds to nothing leaves the screen alone. For a few thresholds this works
 * out, in 16 horizontal bands, the run of such texels around the centre column (shrunk by one texel for bilinear
 * filtering), and gives back the rectangles outside it in texture coordinates (0..1, v down), which the front end
 * draws instead of one full-screen quad. Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17.
 */
public final class VignetteMask {
    /** Texel values (0..255, largest of R, G, B) treated as "no effect", for colours of decreasing strength. */
    static final int[] THRESHOLDS = {0, 1, 3, 7, 15};
    public static final int BANDS = 16;

    private final float[][] rects;
    private final float[] drawnFraction;

    private VignetteMask(float[][] rects, float[] drawnFraction) {
        this.rects = rects;
        this.drawnFraction = drawnFraction;
    }

    /** Whether a vignette drawn with this colour (largest RGB component, 0..1) changes no pixel at all. */
    public static boolean invisible(float maxColor) {
        return maxColor * 255.0f < 0.5f;
    }

    /**
     * @param width  texture width in texels
     * @param height texture height in texels
     * @param rgba   texels, 4 bytes each (R, G, B, A), rows from v = 0
     */
    public static VignetteMask compute(int width, int height, byte[] rgba) {
        if (width <= 0 || height <= 0 || rgba.length < 4L * width * height) {
            throw new IllegalArgumentException("bad texture " + width + "x" + height);
        }

        int[] maxRgb = new int[width * height];

        for (int i = 0; i < maxRgb.length; i++) {
            int r = rgba[4 * i] & 0xFF;
            int g = rgba[4 * i + 1] & 0xFF;
            int b = rgba[4 * i + 2] & 0xFF;
            maxRgb[i] = Math.max(r, Math.max(g, b));
        }

        float[][] rects = new float[THRESHOLDS.length][];
        float[] fraction = new float[THRESHOLDS.length];

        for (int t = 0; t < THRESHOLDS.length; t++) {
            List<float[]> list = rectsFor(width, height, maxRgb, THRESHOLDS[t]);
            float[] flat = new float[list.size() * 4];
            float area = 0;

            for (int i = 0; i < list.size(); i++) {
                float[] r = list.get(i);
                System.arraycopy(r, 0, flat, i * 4, 4);
                area += (r[2] - r[0]) * (r[3] - r[1]);
            }

            rects[t] = flat;
            fraction[t] = area;
        }

        return new VignetteMask(rects, fraction);
    }

    private static List<float[]> rectsFor(int width, int height, int[] maxRgb, int threshold) {
        // Per row: the dark run [start, end) containing the centre column, or empty.
        int cx = width / 2;
        int[] start = new int[height];
        int[] end = new int[height];

        for (int y = 0; y < height; y++) {
            int row = y * width;

            if (maxRgb[row + cx] > threshold) {
                start[y] = end[y] = cx;
                continue;
            }

            int a = cx;

            while (a > 0 && maxRgb[row + a - 1] <= threshold) {
                a--;
            }

            int b = cx + 1;

            while (b < width && maxRgb[row + b] <= threshold) {
                b++;
            }

            start[y] = a;
            end[y] = b;
        }

        List<float[]> out = new ArrayList<>();
        float fullFrom = -1;

        for (int band = 0; band < BANDS; band++) {
            int y0 = band * height / BANDS;
            int y1 = (band + 1) * height / BANDS;

            if (y1 <= y0) {
                continue;
            }

            // A fragment in rows [y0, y1) can sample rows y0-1 .. y1 (bilinear), and columns one texel either side.
            int a = 0;
            int b = width;

            for (int y = Math.max(0, y0 - 1); y <= Math.min(height - 1, y1); y++) {
                a = Math.max(a, start[y] + 1);
                b = Math.min(b, end[y] - 1);
            }

            if (y0 == 0 || y1 == height) {
                a = b; // the outermost bands touch the clamped edge texels; draw them whole
            }

            float v0 = (float) y0 / height;
            float v1 = (float) y1 / height;

            if (b <= a) {
                if (fullFrom < 0) {
                    fullFrom = v0;
                }

                if (band == BANDS - 1) {
                    out.add(new float[]{0, fullFrom, 1, v1});
                }

                continue;
            }

            if (fullFrom >= 0) {
                out.add(new float[]{0, fullFrom, 1, v0});
                fullFrom = -1;
            }

            if (a > 0) {
                out.add(new float[]{0, v0, (float) a / width, v1});
            }

            if (b < width) {
                out.add(new float[]{(float) b / width, v0, 1, v1});
            }
        }

        return out;
    }

    private static int thresholdIndex(float maxColor) {
        // texel * colour < 0.5 (in 0..255 units) changes nothing; pick the largest threshold that guarantees it.
        int index = 0;

        for (int t = 1; t < THRESHOLDS.length; t++) {
            if (THRESHOLDS[t] * maxColor < 0.5f) {
                index = t;
            }
        }

        return index;
    }

    /** Rectangles to draw for a vignette of this colour, as u0, v0, u1, v1 groups. */
    public float[] rects(float maxColor) {
        return this.rects[thresholdIndex(maxColor)];
    }

    /** Share of the screen still drawn for this colour (1 = the whole quad). */
    public float drawnFraction(float maxColor) {
        return this.drawnFraction[thresholdIndex(maxColor)];
    }
}
