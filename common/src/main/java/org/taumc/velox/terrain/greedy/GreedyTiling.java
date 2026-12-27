package org.taumc.velox.terrain.greedy;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.VanillaLikeChunkVertex;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: how a merged quad carries its tiling in the VANILLA_LIKE format, read by
 * {@code vanilla_like.glsl} under {@code VELOX_GREEDY}.
 *
 * <p>A merged quad's four corners share one color, so its color correction factor ({@code a_RdhFactor}, bytes 28-31)
 * is zero and those bytes are free. They hold, per corner, the signed tiling coordinates along u and v (in repeats of
 * the texture rectangle) and the rectangle's size as {@code -log2} along u and v. Bit 7 of the material byte (byte
 * 24), which materials don't use, marks the quad as merged. The texture coordinates hold the rectangle's origin.</p>
 */
public final class GreedyTiling {
    /** Bit of the material byte that marks a merged quad. */
    public static final int MERGED_FLAG = 0x80;

    private static final int STRIDE = VanillaLikeChunkVertex.STRIDE;
    private static final int OFFSET_MATERIAL = 24, OFFSET_TILE = 28;

    private GreedyTiling() {
    }

    /** Writes the tiling words of a quad just written at {@code address} and marks it merged. */
    public static void patchVanillaLike(long address, int[] tileWords) {
        for (int i = 0; i < 4; i++) {
            long vertex = address + (long) i * STRIDE;
            LWJGL.memPutInt(vertex + OFFSET_TILE, tileWords[i]);
            LWJGL.memPutByte(vertex + OFFSET_MATERIAL, (byte) (LWJGL.memGetByte(vertex + OFFSET_MATERIAL) | MERGED_FLAG));
        }
    }

    /** {@return the u tiling coordinate of a tiling word} */
    public static int tileU(int word) {
        return (byte) word;
    }

    /** {@return the v tiling coordinate of a tiling word} */
    public static int tileV(int word) {
        return (byte) (word >> 8);
    }

    /** {@return the rectangle's width in texture coordinates} */
    public static float sizeU(int word) {
        return Math.scalb(1.0f, -((word >> 16) & 0xFF));
    }

    /** {@return the rectangle's height in texture coordinates} */
    public static float sizeV(int word) {
        return Math.scalb(1.0f, -((word >>> 24) & 0xFF));
    }
}
