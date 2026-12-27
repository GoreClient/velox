// Modified by Velox (a fork of Celeritas), 2026-12-16: splits long indirect command lists into capped calls; 2026-12-17: keeps
// each command's section and culled copies of the commands for GPU-driven culling (-Dvelox.gpuCulling); 16-bit indices when flagged.
package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.buffer.GlBufferTarget;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
import org.taumc.celeritas.lwjgl.LWJGLServiceProvider;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.terrain.IndirectDrawSplit;

/**
 * A {@link MultiDrawBatch} that builds commands directly into the layout expected by
 * {@code glMultiDrawElementsIndirect}, then uploads them to its own GPU buffer once assembly is done.
 */
public final class IndirectMultiDrawBatch extends MultiDrawBatch {
    // uint  count;
    // uint  instanceCount;
    // uint  firstIndex;
    // int  baseVertex;
    // uint  baseInstance;
    private static final int COMMAND_SIZE = 4 * 5;

    private long pCommands;
    private final GlMutableBuffer bufferObject;

    // Velox: GPU culling data, null unless the batch was made for culling
    private int[] veloxSections;
    private GlMutableBuffer veloxSectionBuffer, veloxPhaseOne, veloxPhaseTwo;

    public IndirectMultiDrawBatch(int capacity) {
        this(capacity, false);
    }

    /** Velox: with {@code gpuCulling}, each command's section is kept and uploaded for the culling shader. */
    public IndirectMultiDrawBatch(int capacity, boolean gpuCulling) {
        super(capacity);

        if (gpuCulling) {
            this.veloxSections = new int[this.capacity()];
        }

        int allocCount = this.capacity();

        this.pCommands = LWJGL.nmemAlignedAlloc(32, (long) allocCount * COMMAND_SIZE);
        if (this.pCommands == LWJGLServiceProvider.NULL) {
            throw new OutOfMemoryError("Failed to allocate indirect command buffer");
        }

        // Prefill the constants that never change between commands.
        long ptr = this.pCommands;
        for (int i = 0; i < allocCount; i++) {
            LWJGL.memPutInt(ptr + 4L, 1); // instanceCount
            LWJGL.memPutInt(ptr + 16L, 0); // baseInstance
            ptr += COMMAND_SIZE;
        }

        this.bufferObject = new GlMutableBuffer();
    }

    @Override
    public void appendDrawCommand(int baseVertex, int elementCount, long elementPointer) {
        int index = this.size;

        long ptr = this.pCommands + ((long) index * COMMAND_SIZE);

        LWJGL.memPutInt(ptr + 0L, elementCount); // count
        LWJGL.memPutInt(ptr + 8L, (int) (elementPointer / 4L)); // firstIndex
        LWJGL.memPutInt(ptr + 12L, baseVertex); // baseVertex

        if (this.veloxSections != null) {
            this.veloxSections[index] = this.veloxSection;
        }

        // Element counts are never negative, so the sign bit of the negation is set iff the command is non-empty.
        this.size = index + ((-elementCount) >>> 31);

        // Safe to apply unconditionally: an empty command cannot raise the maximum.
        this.maxElementCount = Math.max(this.maxElementCount, elementCount);
    }

    @Override
    public void mergeIntoLastCommand(int additionalElementCount) {
        long countPointer = this.pCommands + ((long) (this.size - 1) * COMMAND_SIZE);
        int mergedCount = LWJGL.memGetInt(countPointer) + additionalElementCount;

        LWJGL.memPutInt(countPointer, mergedCount);
        this.maxElementCount = Math.max(this.maxElementCount, mergedCount);
    }

    @Override
    public void upload(CommandList commandList) {
        commandList.uploadData(this.bufferObject, this.pCommands, (long) this.size * COMMAND_SIZE, GlBufferUsage.STATIC_DRAW);

        // Nothing after this point needs the CPU-side copy.
        LWJGL.nmemAlignedFree(this.pCommands);
        this.pCommands = LWJGLServiceProvider.NULL;

        // Velox: the culling shader reads each command's section and writes culled copies of the commands. A batch
        // uploaded again without sections drops the old culling data instead of keeping stale buffers.
        if (this.veloxSections == null) {
            this.deleteVeloxBuffers(commandList);
        }

        if (this.veloxSections != null && this.size > 0) {
            this.deleteVeloxBuffers(commandList);

            long bytes = (long) this.size * 4L;
            long pSections = LWJGL.nmemAlloc(bytes);

            try {
                for (int i = 0; i < this.size; i++) {
                    LWJGL.memPutInt(pSections + (long) i * 4L, this.veloxSections[i]);
                }

                this.veloxSectionBuffer = new GlMutableBuffer();
                commandList.uploadData(this.veloxSectionBuffer, pSections, bytes, GlBufferUsage.STATIC_DRAW);
            } finally {
                LWJGL.nmemFree(pSections);
            }

            this.veloxPhaseOne = new GlMutableBuffer();
            this.veloxPhaseTwo = new GlMutableBuffer();
            commandList.allocateStorage(this.veloxPhaseOne, (long) this.size * COMMAND_SIZE, GlBufferUsage.DYNAMIC_COPY);
            commandList.allocateStorage(this.veloxPhaseTwo, (long) this.size * COMMAND_SIZE, GlBufferUsage.DYNAMIC_COPY);
        }

        this.veloxSections = null;
    }

    /** Velox: whether this batch was uploaded with GPU culling data. */
    public boolean veloxHasCullingData() {
        return this.veloxSectionBuffer != null;
    }

    public GlMutableBuffer veloxCommandBuffer() {
        return this.bufferObject;
    }

    public GlMutableBuffer veloxSectionBuffer() {
        return this.veloxSectionBuffer;
    }

    /** Velox: the culled copy of the commands written by culling phase 1 or 2. */
    public GlMutableBuffer veloxCulledBuffer(int phase) {
        return phase == 2 ? this.veloxPhaseTwo : this.veloxPhaseOne;
    }

    @Override
    public void delete(CommandList commandList) {
        if (this.pCommands != LWJGLServiceProvider.NULL) {
            LWJGL.nmemAlignedFree(this.pCommands);
            this.pCommands = LWJGLServiceProvider.NULL;
        }
        commandList.deleteBuffer(this.bufferObject);
        this.deleteVeloxBuffers(commandList);
    }

    private void deleteVeloxBuffers(CommandList commandList) {
        for (GlMutableBuffer buffer : new GlMutableBuffer[] { this.veloxSectionBuffer, this.veloxPhaseOne, this.veloxPhaseTwo }) {
            if (buffer != null) {
                commandList.deleteBuffer(buffer);
            }
        }

        this.veloxSectionBuffer = this.veloxPhaseOne = this.veloxPhaseTwo = null;
    }

    @Override
    public void execute(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType) {
        this.executeFrom(commandList, tessellation, primitiveType, this.bufferObject);
    }

    /** Velox: draws the commands from {@code commands}, which holds this batch's commands or a culled copy of them. */
    public void executeFrom(CommandList commandList, GlTessellation tessellation, GlPrimitiveType primitiveType,
                            GlMutableBuffer commands) {
        commandList.bindBuffer(GlBufferTarget.DRAW_INDIRECT_BUFFER, commands);
        try (DrawCommandList drawCommandList = commandList.beginTessellating(tessellation)) {
            // Velox: at most -Dvelox.maxIndirectDraws draws per call, for drivers that misbehave on long command lists.
            int total = this.size();
            int perCall = IndirectDrawSplit.drawsPerCall(total, VeloxTerrainTuning.MAX_INDIRECT_DRAWS_PER_CALL);

            for (int first = 0; first < total; first += perCall) {
                drawCommandList.multiDrawElementsIndirect(commands, (long) first * COMMAND_SIZE,
                        Math.min(perCall, total - first), primitiveType, this.veloxIndexType());
            }
        }
    }
}
