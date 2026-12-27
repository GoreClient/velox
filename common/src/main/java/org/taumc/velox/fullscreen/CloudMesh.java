package org.taumc.velox.fullscreen;

import java.util.Arrays;

/**
 * Cuts the game's recorded fancy clouds down to what can be seen. The game draws each tile of 8 by 8 cells as whole
 * sheets and strips and leaves the empty cells to the alpha test, so its clouds cover the sky several times over even
 * where there are none. Here empty cells are left out, and so are the walls between two filled cells while the eye is
 * above or below the layer: they lie inside a solid block. The visible faces stay where they were.
 *
 * <p>A vertex is {@code words} ints: position 0-2, texture 3-4, colour 5 (ABGR), normal 6; anything after is copied.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-25.</p>
 */
public final class CloudMesh {
    /** Width and height of the clouds texture this understands. */
    public static final int SIZE = 256;
    private static final int CELLS = 8;

    private CloudMesh() {
    }

    /** {@return which cells the game's alpha test keeps} From bytes of red, green, blue and alpha. */
    public static boolean[] filled(byte[] rgba) {
        boolean[] cells = new boolean[SIZE * SIZE];

        for (int i = 0; i < cells.length; i++) {
            // Drawn with an alpha of 0.8 (204 of 255), kept above 0.1.
            cells[i] = (rgba[i * 4 + 3] & 255) / 255f * (204 / 255f) > 0.1f;
        }

        return cells;
    }

    /** @return the reduced vertices, or null if these are not the quads this knows */
    public static int[] reduce(int[] in, int words, boolean[] filled, boolean eyeInside) {
        int[] out = new int[in.length];
        int used = 0;
        boolean[] keep = new boolean[CELLS * CELLS];

        for (int q = 0; q + words * 4 <= in.length; q += words * 4) {
            int a = q, b = q + words, c = q + 2 * words, d = q + 3 * words;
            float u = f(in, a + 3) * SIZE, v = f(in, a + 4) * SIZE;
            float ub = f(in, b + 3) * SIZE - u, vb = f(in, b + 4) * SIZE - v;
            float ud = f(in, d + 3) * SIZE - u, vd = f(in, d + 4) * SIZE - v;
            int nb = Math.round(Math.abs(ub) + Math.abs(vb)), nd = Math.round(Math.abs(ud) + Math.abs(vd));

            if (nb != 0 && nb != CELLS || nd != 0 && nd != CELLS || nb + nd == 0 || !parallel(in, a, b, c, d)) {
                return null;
            }

            nb = Math.max(1, nb);
            nd = Math.max(1, nd);
            // A strip looks along x or z; its neighbour cell in that direction hides it.
            int normal = in[a + 6], sideX = Integer.signum((byte) normal), sideZ = Integer.signum((byte) (normal >> 16));
            boolean wall = nb == 1 || nd == 1;

            if (wall && (sideX == 0) == (sideZ == 0)) {
                return null;
            }

            for (int i = 0; i < nb; i++) {
                for (int j = 0; j < nd; j++) {
                    float s = (i + 0.5f) / nb, t = (j + 0.5f) / nd;
                    int x = (int) Math.floor(u + ub * s + ud * t), z = (int) Math.floor(v + vb * s + vd * t);
                    keep[i * CELLS + j] = at(filled, x, z) && !(wall && !eyeInside && at(filled, x + sideX, z + sideZ));
                }
            }

            for (int i = 0; i < nb; i++) {
                for (int j = 0; j < nd; j++) {
                    if (!keep[i * CELLS + j]) {
                        continue;
                    }

                    int j2 = j + 1, i2 = i + 1;

                    while (j2 < nd && keep[i * CELLS + j2]) {
                        j2++;
                    }

                    while (i2 < nb && full(keep, i2, j, j2)) {
                        i2++;
                    }

                    for (int k = i; k < i2; k++) {
                        Arrays.fill(keep, k * CELLS + j, k * CELLS + j2, false);
                    }

                    if (used + words * 4 > out.length) {
                        out = Arrays.copyOf(out, out.length * 2);
                    }

                    corner(in, words, a, b, d, (float) i / nb, (float) j / nd, out, used);
                    corner(in, words, a, b, d, (float) i2 / nb, (float) j / nd, out, used + words);
                    corner(in, words, a, b, d, (float) i2 / nb, (float) j2 / nd, out, used + 2 * words);
                    corner(in, words, a, b, d, (float) i / nb, (float) j2 / nd, out, used + 3 * words);
                    used += words * 4;
                }
            }
        }

        return Arrays.copyOf(out, used);
    }

    /** The game's shade of a face: 1 above, 0.7 below, 0.9 and 0.8 at the sides. */
    private static float shade(int normal) {
        return (byte) (normal >> 8) > 0 ? 1 : (byte) (normal >> 8) < 0 ? 0.7f : (byte) normal != 0 ? 0.9f : 0.8f;
    }

    private static int colour(int old, int normal, float r, float g, float b) {
        float k = shade(normal);
        return old & 0xff000000 | (int) (b * k * 255) << 16 | (int) (g * k * 255) << 8 | (int) (r * k * 255);
    }

    /** {@return whether the vertices carry exactly the colours {@link #recolour} would give them} */
    public static boolean coloured(int[] v, int words, float r, float g, float b) {
        for (int i = 0; i < v.length; i += words) {
            if (v[i + 5] != colour(v[i + 5], v[i + 6], r, g, b)) {
                return false;
            }
        }

        return true;
    }

    /** Another colour of the sky for the same clouds. In a new array, because the old one may still be in use. */
    public static int[] recolour(int[] v, int words, float r, float g, float b) {
        int[] out = v.clone();

        for (int i = 0; i < v.length; i += words) {
            out[i + 5] = colour(v[i + 5], v[i + 6], r, g, b);
        }

        return out;
    }

    private static boolean full(boolean[] keep, int i, int from, int to) {
        for (int j = from; j < to; j++) {
            if (!keep[i * CELLS + j]) {
                return false;
            }
        }

        return true;
    }

    private static boolean at(boolean[] filled, int x, int z) {
        return filled[(x & SIZE - 1) + (z & SIZE - 1) * SIZE];
    }

    private static boolean parallel(int[] in, int a, int b, int c, int d) {
        for (int i = 0; i < 5; i++) {
            if (Math.abs(f(in, a + i) + f(in, c + i) - f(in, b + i) - f(in, d + i)) > 1e-3f) {
                return false;
            }
        }

        return true;
    }

    private static void corner(int[] in, int words, int a, int b, int d, float s, float t, int[] out, int to) {
        System.arraycopy(in, a, out, to, words);

        for (int i = 0; i < 5; i++) {
            float p = f(in, a + i);
            // Nothing is rounded along an edge the quad does not have.
            float value = p + (s == 0 ? 0 : (f(in, b + i) - p) * s) + (t == 0 ? 0 : (f(in, d + i) - p) * t);
            out[to + i] = Float.floatToRawIntBits(value);
        }
    }

    private static float f(int[] v, int at) {
        return Float.intBitsToFloat(v[at]);
    }
}
