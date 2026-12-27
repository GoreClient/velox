// Modified by Velox (a fork of Celeritas), 2026-12-17: commands can carry the section they draw, for GPU culling; 16-bit index flag.
package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;

/**
 * A fixed-size queue for building a draw-command list, usable with either direct or indirect multidraw.
 * Concrete subclasses own the storage format the underlying GL call expects, and how to execute it.
 */
public abstract class MultiDrawBatch {
    public static final int MAX_COMMAND_COUNT = (ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE) + 1;

    private final int capacity;

    protected int size;

    protected int maxElementCount;

    /**
     * Velox: the local section index of the commands being appended, for GPU-driven culling
     * ({@code -Dvelox.gpuCulling}). Only {@link IndirectMultiDrawBatch} with culling data keeps it.
     */
    protected int veloxSection;

    /** Velox: draw with 16-bit indices ({@code -Dvelox.u16Indices}); set by the assembler when every command fits. */
    private boolean veloxShortIndices;

    protected MultiDrawBatch(int capacity) {
        // Always allow room for one extra command, to allow branchless tricks
        this.capacity = capacity + 1;
    }

    public final int size() {
        return this.size;
    }

    public final int capacity() {
        return this.capacity;
    }

    public void clear() {
        this.size = 0;
        this.maxElementCount = 0;
    }

    public abstract void delete(CommandList commandList);

    /** Velox: the commands appended from here on draw the section at this local section index. */
    public final void veloxBeginSection(int localSectionIndex) {
        this.veloxSection = localSectionIndex;
    }

    /** Velox: draws this batch with {@code GL_UNSIGNED_SHORT} indices (the 16-bit shared index buffer). */
    public final void veloxSetShortIndices(boolean shortIndices) {
        this.veloxShortIndices = shortIndices;
    }

    public final boolean veloxShortIndices() {
        return this.veloxShortIndices;
    }

    /** Velox: the index type this batch is drawn with. */
    protected final org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType veloxIndexType() {
        return this.veloxShortIndices ? org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType.UNSIGNED_SHORT
                : org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType.UNSIGNED_INT;
    }

    public final boolean isEmpty() {
        return this.size <= 0;
    }

    public final int getIndexBufferSize() {
        return this.maxElementCount;
    }

    /**
     * Appends one draw command to the batch. If {@code elementCount} is 0, the command is discarded
     * and {@link #size()} does not advance.
     */
    public abstract void appendDrawCommand(int baseVertex, int elementCount, long elementPointer);

    /**
     * Adds {@code additionalElementCount} elements onto the most recently appended command, for
     * coalescing adjacent runs. Only valid when {@code size() > 0}.
     */
    public abstract void mergeIntoLastCommand(int additionalElementCount);

    /**
     * Must be called once assembly of the batch is complete, before the batch is {@link #execute}d for the
     * first time (possibly repeatedly, across frames, if cached).
     */
    public abstract void upload(CommandList commandList);

    /**
     * Issues the multidraw call for this batch against the currently bound {@code tessellation}.
     */
    public abstract void execute(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType);
}
