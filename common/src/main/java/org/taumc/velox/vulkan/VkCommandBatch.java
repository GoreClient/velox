package org.taumc.velox.vulkan;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;

import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * One region's draw commands for one layer, as {@code VkDrawIndexedIndirectCommand}: index count, 1, first index,
 * first vertex, region. Kept on the CPU; {@link VkChunkRenderer} joins the batches of a layer.
 *
 * <p>Commands without an index list of their own use the quad pattern at the start of the index buffer. A run that is
 * longer than the pattern becomes several commands.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkCommandBatch extends MultiDrawBatch {
    /** Quads of the pattern at the start of the index buffer. */
    public static final int PATTERN_QUADS = 65536;

    static final int INTS = 5;
    private static final int PATTERN_INDICES = PATTERN_QUADS * 6;

    // Batches are filled one after the other on the render thread and keep a copy that fits.
    private static int[] scratch = new int[4096];

    private final int region;
    private int[] commands;

    public VkCommandBatch(int capacity, int region) {
        super(capacity);

        if (region < 0 || region >= VkTerrainMemory.REGIONS) {
            throw new IllegalStateException("Too many regions loaded: number " + region);
        }

        this.region = region;
    }

    @Override
    public void appendDrawCommand(int baseVertex, int elementCount, long elementPointer) {
        if (elementCount == 0) {
            return;
        }

        if (elementPointer != 0) {
            this.add(baseVertex, elementCount, (int) (elementPointer >>> 2));
            return;
        }

        while (elementCount > PATTERN_INDICES) {
            this.add(baseVertex, PATTERN_INDICES, 0);
            baseVertex += PATTERN_QUADS * 4;
            elementCount -= PATTERN_INDICES;
        }

        this.add(baseVertex, elementCount, 0);
    }

    private void add(int baseVertex, int elementCount, int firstIndex) {
        int at = this.size * INTS;

        if (at + INTS > scratch.length) {
            scratch = Arrays.copyOf(scratch, scratch.length * 2);
        }

        int[] c = scratch;
        c[at] = elementCount;
        c[at + 1] = 1;
        c[at + 2] = firstIndex;
        c[at + 3] = baseVertex;
        c[at + 4] = this.region;
        this.size++;
        this.maxElementCount = Math.max(this.maxElementCount, elementCount);
    }

    @Override
    public void mergeIntoLastCommand(int additionalElementCount) {
        int at = (this.size - 1) * INTS;
        int count = scratch[at] + additionalElementCount;
        int base = scratch[at + 3];
        this.size--;
        this.appendDrawCommand(base, count, 0L);
    }

    @Override
    public void upload(CommandList commandList) {
        this.commands = Arrays.copyOf(scratch, this.size * INTS);
    }

    /** Adds the commands to a layer's list. */
    void copyTo(IntBuffer target) {
        target.put(this.commands);
    }

    @Override
    public void execute(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType) {
        throw new UnsupportedOperationException("Regions are not drawn one by one in the Vulkan renderer");
    }

    @Override
    public void delete(CommandList commandList) {
        this.commands = null;
    }
}
