package org.taumc.velox.terrain.atlas;

import org.taumc.velox.VeloxTerrainTuning;

import java.util.Arrays;

/**
 * Velox (a fork of Celeritas), 2026-12-17: when the block atlas is compressed ({@code -Dvelox.compressedAtlas}, terrain
 * plan #10) and which levels of an animated sprite's update can be written into it.
 *
 * <p>Only HD packs: the typical (median) sprite must be at least {@link #MIN_SPRITE_SIZE} texels wide, since at 16x
 * the 4 x 4 blocks of S3TC are a quarter of a sprite and pixel art shows block artifacts.</p>
 */
public final class CompressedAtlasPolicy {
    /** Median sprite width below which the atlas stays uncompressed ({@code -Dvelox.compressedAtlasMinSprite}). */
    public static final int MIN_SPRITE_SIZE = VeloxTerrainTuning.COMPRESSED_ATLAS_MIN_SPRITE;

    private CompressedAtlasPolicy() {
    }

    /** {@return whether an atlas with these sprite widths should be compressed} */
    public static boolean shouldCompress(int[] spriteWidths, int atlasWidth, int atlasHeight) {
        if (spriteWidths.length == 0 || atlasWidth < 4 || atlasHeight < 4) {
            return false;
        }

        int[] sorted = spriteWidths.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2] >= MIN_SPRITE_SIZE;
    }

    /**
     * {@return whether level {@code level} of a sub-image update at (x, y) of size w x h (in level-0 texels) lines up
     * with 4 x 4 blocks, so it can be written with {@code glCompressedTexSubImage2D}}
     */
    public static boolean levelAligned(int level, int x, int y, int width, int height) {
        int lx = x >> level, ly = y >> level, lw = width >> level, lh = height >> level;
        return lw >= 4 && lh >= 4 && (lx & 3) == 0 && (ly & 3) == 0 && (lw & 3) == 0 && (lh & 3) == 0
                && (lx << level) == x && (ly << level) == y && (lw << level) == width && (lh << level) == height;
    }

    /**
     * {@return the smallest rectangle {x, y, width, height} of whole 4 x 4 blocks, inside a level of
     * {@code levelWidth} x {@code levelHeight}, that covers the given rectangle} Its offsets are multiples of 4 and its
     * sizes are multiples of 4 or reach the level's edge, as {@code glCompressedTexSubImage2D} needs for S3TC.
     */
    public static int[] blockRect(int x, int y, int width, int height, int levelWidth, int levelHeight) {
        int x0 = x & ~3, y0 = y & ~3;
        int x1 = Math.min((x + width + 3) & ~3, levelWidth);
        int y1 = Math.min((y + height + 3) & ~3, levelHeight);
        return new int[] { x0, y0, x1 - x0, y1 - y0 };
    }

    /** {@return the size of mip level {@code level} of a dimension, as GL computes it} */
    public static int levelSize(int size, int level) {
        return Math.max(1, size >> level);
    }
}
