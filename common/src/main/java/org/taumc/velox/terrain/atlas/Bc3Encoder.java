package org.taumc.velox.terrain.atlas;

import java.nio.IntBuffer;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;

/**
 * Velox (a fork of Celeritas), 2026-12-17: a small BC3 (DXT5, {@code GL_COMPRESSED_RGBA_S3TC_DXT5_EXT}) encoder for
 * the compressed block atlas ({@code -Dvelox.compressedAtlas}). One pass per 4 x 4 block: color endpoints from the
 * extremes along the block's principal axis (inset by 1/16 of the range), nearest-palette indices, then one
 * least-squares refit of the endpoints; alpha endpoints at the block's minimum and maximum with 8 interpolated levels.
 * Done on the CPU so the result doesn't depend on the driver's compressor and can be tested here.
 *
 * <p>Input pixels are packed {@code 0xAARRGGBB} (what 1.8.9's texture code uploads), rows from the top. Width and
 * height may be any size; edge blocks repeat the last row and column. Output is 16 bytes per block, rows of blocks
 * from the top, as {@code glCompressedTexImage2D} expects.</p>
 */
public final class Bc3Encoder {
    public static final int GL_COMPRESSED_RGBA_S3TC_DXT5_EXT = 0x83F3;

    private Bc3Encoder() {
    }

    /** {@return the compressed size of a level, in bytes} */
    public static int compressedSize(int width, int height) {
        return ((width + 3) / 4) * ((height + 3) / 4) * 16;
    }

    /** Compresses {@code argb} into {@code out} starting at {@code offset}; returns the bytes written. */
    public static int encode(int[] argb, int width, int height, byte[] out, int offset) {
        return encode(IntBuffer.wrap(argb), 0, width, width, height, out, offset, false);
    }

    public static byte[] encode(int[] argb, int width, int height) {
        byte[] out = new byte[compressedSize(width, height)];
        encode(argb, width, height, out, 0);
        return out;
    }

    /**
     * Compresses a {@code width} x {@code height} region of {@code source} (absolute indices: texel (x, y) of the
     * region is at {@code origin + y * stride + x}; the buffer's position is ignored) into {@code out}. With
     * {@code parallel}, rows of blocks are spread over the common fork-join pool. Returns the bytes written.
     */
    public static int encode(IntBuffer source, int origin, int stride, int width, int height, byte[] out, int offset, boolean parallel) {
        int blocksWide = (width + 3) / 4;
        int blockRows = (height + 3) / 4;
        IntConsumer row = by -> {
            int[] block = new int[16];
            int position = offset + by * blocksWide * 16;

            for (int bx = 0; bx < blocksWide; bx++) {
                for (int i = 0; i < 16; i++) {
                    int x = Math.min(bx * 4 + (i & 3), width - 1);
                    int y = Math.min(by * 4 + (i >> 2), height - 1);
                    block[i] = source.get(origin + y * stride + x);
                }

                encodeBlock(block, out, position);
                position += 16;
            }
        };

        if (parallel && blockRows > 1) {
            IntStream.range(0, blockRows).parallel().forEach(row);
        } else {
            for (int by = 0; by < blockRows; by++) {
                row.accept(by);
            }
        }

        return blocksWide * blockRows * 16;
    }

    static void encodeBlock(int[] block, byte[] out, int offset) {
        encodeAlpha(block, out, offset);
        encodeColor(block, out, offset + 8);
    }

    private static void encodeAlpha(int[] block, byte[] out, int offset) {
        int min = 255, max = 0;

        for (int pixel : block) {
            int a = pixel >>> 24;
            min = Math.min(min, a);
            max = Math.max(max, a);
        }

        out[offset] = (byte) max;
        out[offset + 1] = (byte) min;

        long indices = 0;

        if (max != min) {
            // a0 > a1: eight levels, index 0 = a0, 1 = a1, 2..7 = (8-i)/7 a0 + (i-1)/7 a1 blends.
            int[] levels = alphaLevels(max, min);

            for (int i = 0; i < 16; i++) {
                int a = block[i] >>> 24;
                int best = 0, bestError = Integer.MAX_VALUE;

                for (int l = 0; l < 8; l++) {
                    int error = Math.abs(levels[l] - a);

                    if (error < bestError) {
                        bestError = error;
                        best = l;
                    }
                }

                indices |= (long) best << (3 * i);
            }
        }

        for (int i = 0; i < 6; i++) {
            out[offset + 2 + i] = (byte) (indices >>> (8 * i));
        }
    }

    static int[] alphaLevels(int a0, int a1) {
        int[] levels = new int[8];
        levels[0] = a0;
        levels[1] = a1;

        if (a0 > a1) {
            for (int i = 1; i <= 6; i++) {
                levels[i + 1] = ((7 - i) * a0 + i * a1) / 7;
            }
        } else {
            for (int i = 1; i <= 4; i++) {
                levels[i + 1] = ((5 - i) * a0 + i * a1) / 5;
            }

            levels[6] = 0;
            levels[7] = 255;
        }

        return levels;
    }

    private static void encodeColor(int[] block, byte[] out, int offset) {
        float[] r = new float[16], g = new float[16], b = new float[16];
        float mr = 0, mg = 0, mb = 0;

        for (int i = 0; i < 16; i++) {
            r[i] = (block[i] >> 16) & 0xFF;
            g[i] = (block[i] >> 8) & 0xFF;
            b[i] = block[i] & 0xFF;
            mr += r[i];
            mg += g[i];
            mb += b[i];
        }

        mr /= 16;
        mg /= 16;
        mb /= 16;

        // Principal axis by power iteration on the covariance matrix.
        float crr = 0, cgg = 0, cbb = 0, crg = 0, crb = 0, cgb = 0;

        for (int i = 0; i < 16; i++) {
            float dr = r[i] - mr, dg = g[i] - mg, db = b[i] - mb;
            crr += dr * dr;
            cgg += dg * dg;
            cbb += db * db;
            crg += dr * dg;
            crb += dr * db;
            cgb += dg * db;
        }

        float ar = 1, ag = 1, ab = 1;

        for (int iteration = 0; iteration < 6; iteration++) {
            float nr = crr * ar + crg * ag + crb * ab;
            float ng = crg * ar + cgg * ag + cgb * ab;
            float nb = crb * ar + cgb * ag + cbb * ab;
            float length = (float) Math.sqrt(nr * nr + ng * ng + nb * nb);

            if (length < 1e-6f) {
                break;
            }

            ar = nr / length;
            ag = ng / length;
            ab = nb / length;
        }

        float minT = Float.POSITIVE_INFINITY, maxT = Float.NEGATIVE_INFINITY;

        for (int i = 0; i < 16; i++) {
            float t = (r[i] - mr) * ar + (g[i] - mg) * ag + (b[i] - mb) * ab;
            minT = Math.min(minT, t);
            maxT = Math.max(maxT, t);
        }

        float inset = (maxT - minT) / 16.0f;
        minT += inset;
        maxT -= inset;

        int c0 = to565(mr + ar * maxT, mg + ag * maxT, mb + ab * maxT);
        int c1 = to565(mr + ar * minT, mg + ag * minT, mb + ab * minT);
        int indices = pickIndices(r, g, b, c0, c1);

        // One least-squares refit of the endpoints for the chosen indices.
        int[] refit = refit(r, g, b, indices);

        if (refit != null) {
            int refitIndices = pickIndices(r, g, b, refit[0], refit[1]);

            if (error(r, g, b, refit[0], refit[1], refitIndices) < error(r, g, b, c0, c1, indices)) {
                c0 = refit[0];
                c1 = refit[1];
                indices = refitIndices;
            }
        }

        // Four-color mode needs c0 > c1; BC3 always decodes four colors, but some decoders follow the BC1 rule.
        if (c0 < c1) {
            int t = c0;
            c0 = c1;
            c1 = t;
            indices ^= 0x55555555; // swap 0<->1 and 2<->3
        } else if (c0 == c1) {
            indices = 0;
        }

        out[offset] = (byte) c0;
        out[offset + 1] = (byte) (c0 >> 8);
        out[offset + 2] = (byte) c1;
        out[offset + 3] = (byte) (c1 >> 8);
        out[offset + 4] = (byte) indices;
        out[offset + 5] = (byte) (indices >> 8);
        out[offset + 6] = (byte) (indices >> 16);
        out[offset + 7] = (byte) (indices >> 24);
    }

    private static int pickIndices(float[] r, float[] g, float[] b, int c0, int c1) {
        int[] palette = palette(c0, c1);
        int indices = 0;

        for (int i = 0; i < 16; i++) {
            int best = 0;
            float bestError = Float.POSITIVE_INFINITY;

            for (int p = 0; p < 4; p++) {
                float dr = r[i] - ((palette[p] >> 16) & 0xFF), dg = g[i] - ((palette[p] >> 8) & 0xFF), db = b[i] - (palette[p] & 0xFF);
                float error = dr * dr + dg * dg + db * db;

                if (error < bestError) {
                    bestError = error;
                    best = p;
                }
            }

            indices |= best << (2 * i);
        }

        return indices;
    }

    private static float error(float[] r, float[] g, float[] b, int c0, int c1, int indices) {
        int[] palette = palette(c0, c1);
        float total = 0;

        for (int i = 0; i < 16; i++) {
            int p = palette[(indices >> (2 * i)) & 3];
            float dr = r[i] - ((p >> 16) & 0xFF), dg = g[i] - ((p >> 8) & 0xFF), db = b[i] - (p & 0xFF);
            total += dr * dr + dg * dg + db * db;
        }

        return total;
    }

    /** {@return endpoints minimising the squared error for these indices, or null if they don't constrain both} */
    private static int[] refit(float[] r, float[] g, float[] b, int indices) {
        float aa = 0, bb = 0, ab = 0;
        float ar = 0, ag = 0, abl = 0, br = 0, bg = 0, bbl = 0;

        for (int i = 0; i < 16; i++) {
            int index = (indices >> (2 * i)) & 3;
            float w = switch (index) {
                case 0 -> 1.0f;
                case 1 -> 0.0f;
                case 2 -> 2.0f / 3.0f;
                default -> 1.0f / 3.0f;
            };
            float v = 1.0f - w;
            aa += w * w;
            bb += v * v;
            ab += w * v;
            ar += w * r[i];
            ag += w * g[i];
            abl += w * b[i];
            br += v * r[i];
            bg += v * g[i];
            bbl += v * b[i];
        }

        float det = aa * bb - ab * ab;

        if (Math.abs(det) < 1e-6f) {
            return null;
        }

        float inv = 1.0f / det;
        return new int[] {
                to565((ar * bb - br * ab) * inv, (ag * bb - bg * ab) * inv, (abl * bb - bbl * ab) * inv),
                to565((br * aa - ar * ab) * inv, (bg * aa - ag * ab) * inv, (bbl * aa - abl * ab) * inv)
        };
    }

    static int to565(float r, float g, float b) {
        int ri = Math.round(clamp(r) * 31.0f / 255.0f);
        int gi = Math.round(clamp(g) * 63.0f / 255.0f);
        int bi = Math.round(clamp(b) * 31.0f / 255.0f);
        return (ri << 11) | (gi << 5) | bi;
    }

    private static float clamp(float v) {
        return Math.max(0.0f, Math.min(255.0f, v));
    }

    /** {@return the 0xRRGGBB color of a 565 value, expanded as GPUs do} */
    static int expand565(int c) {
        int r = (c >> 11) & 31, g = (c >> 5) & 63, b = c & 31;
        return (((r << 3) | (r >> 2)) << 16) | (((g << 2) | (g >> 4)) << 8) | ((b << 3) | (b >> 2));
    }

    /** {@return the four-color palette (0xRRGGBB) of a pair of endpoints} */
    static int[] palette(int c0, int c1) {
        int p0 = expand565(c0), p1 = expand565(c1);
        int[] palette = { p0, p1, 0, 0 };

        for (int k = 0; k < 3; k++) {
            int shift = 16 - 8 * k;
            int a = (p0 >> shift) & 0xFF, b = (p1 >> shift) & 0xFF;
            palette[2] |= ((2 * a + b) / 3) << shift;
            palette[3] |= ((a + 2 * b) / 3) << shift;
        }

        return palette;
    }

    /** Decodes BC3 data back to {@code 0xAARRGGBB}, for tests and checks. */
    public static int[] decode(byte[] data, int width, int height) {
        int[] argb = new int[width * height];
        int position = 0;

        for (int by = 0; by < height; by += 4) {
            for (int bx = 0; bx < width; bx += 4) {
                int[] alpha = alphaLevels(data[position] & 0xFF, data[position + 1] & 0xFF);
                long alphaIndices = 0;

                for (int i = 0; i < 6; i++) {
                    alphaIndices |= (long) (data[position + 2 + i] & 0xFF) << (8 * i);
                }

                int c0 = (data[position + 8] & 0xFF) | ((data[position + 9] & 0xFF) << 8);
                int c1 = (data[position + 10] & 0xFF) | ((data[position + 11] & 0xFF) << 8);
                int indices = (data[position + 12] & 0xFF) | ((data[position + 13] & 0xFF) << 8)
                        | ((data[position + 14] & 0xFF) << 16) | ((data[position + 15] & 0xFF) << 24);
                int[] palette = palette(c0, c1);

                for (int i = 0; i < 16; i++) {
                    int x = bx + (i & 3), y = by + (i >> 2);

                    if (x < width && y < height) {
                        int a = alpha[(int) ((alphaIndices >>> (3 * i)) & 7)];
                        argb[y * width + x] = (a << 24) | palette[(indices >>> (2 * i)) & 3];
                    }
                }

                position += 16;
            }
        }

        return argb;
    }
}
