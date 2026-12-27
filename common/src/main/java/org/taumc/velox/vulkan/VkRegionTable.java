package org.taumc.velox.vulkan;

import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;

import java.nio.IntBuffer;

/**
 * What the shader looks up per region: where it is and when each of its sections appeared. A row is 260 ints: origin
 * x, y, z in blocks, a gap, and 256 times. Times count tenths of a millisecond; 0 means "does not fade in".
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
final class VkRegionTable {
    static final int INTS = 4 + RenderRegion.REGION_SIZE;

    private static final long EPOCH = System.nanoTime();

    private final RenderRegion[] regions = new RenderRegion[VkTerrainMemory.REGIONS];
    private final int[] revisions = new int[VkTerrainMemory.REGIONS];

    /** {@return the shader's clock for a {@link System#nanoTime()} value; never 0} */
    static int time(long nanos) {
        int time = (int) Math.floorDiv(nanos - EPOCH, 100_000L);
        return time == 0 ? 1 : time;
    }

    /** {@return whether the region's row on the card is out of date; it counts as sent from now on} */
    boolean needs(RenderRegion region) {
        int slot = region.getId();

        if (this.regions[slot] == region && this.revisions[slot] == region.getLoadTimeRevision()) {
            return false;
        }

        this.regions[slot] = region;
        this.revisions[slot] = region.getLoadTimeRevision();
        return true;
    }

    static void write(IntBuffer row, int x, int y, int z, long[] loadTimes) {
        row.clear();
        row.put(x).put(y).put(z).put(0);

        for (long time : loadTimes) {
            row.put(time == 0 ? 0 : time(time));
        }
    }
}
