// Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.
package org.embeddedt.embeddium.impl.gl.arena;

import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.taumc.velox.vulkan.VkHeap;
import org.taumc.velox.vulkan.VkTerrainMemory;

import java.nio.ByteBuffer;
import java.util.stream.Stream;

/**
 * One region's share of the terrain buffers of the Vulkan renderer. It has no buffer of its own: its segments lie
 * anywhere in the shared one and never move, so an upload never changes what is already there.
 */
public final class VkBufferArena extends GlBufferArena {
    private final VkTerrainMemory memory;
    private final VkHeap heap;
    private final int stride;
    private int used;
    private boolean deleted;

    public VkBufferArena(VkTerrainMemory memory, VkHeap heap, int stride) {
        super(stride);
        this.memory = memory;
        this.heap = heap;
        this.stride = stride;
    }

    @Override
    public boolean upload(CommandList commandList, Stream<PendingUpload> stream) {
        stream.forEach(upload -> {
            ByteBuffer data = upload.getDataBuffer().getDirectBuffer();
            int length = (int) (((long) data.remaining() + this.stride - 1) / this.stride);
            GlBufferSegment segment = new GlBufferSegment(this, this.heap.allocate(length), length);
            this.used += length;
            this.memory.upload(this.heap, segment.getOffset(), data);
            upload.setResult(segment);
        });

        return false;
    }

    @Override
    public void free(GlBufferSegment entry) {
        if (entry.isFree()) {
            throw new IllegalStateException("Already freed");
        }

        entry.setFree(true);
        this.used -= entry.getLength();
        this.heap.free(entry.getOffset(), entry.getLength());
    }

    @Override
    public void delete(CommandList commands) {
        if (this.used != 0) {
            throw new IllegalStateException(this.used + " units of terrain memory would be lost");
        }

        this.deleted = true;
    }

    @Override
    public boolean isDeleted() {
        return this.deleted;
    }

    @Override
    public boolean isEmpty() {
        return this.used <= 0;
    }

    @Override
    public GlBuffer getBufferObject() {
        throw new UnsupportedOperationException("OpenGL buffers do not exist in the Vulkan renderer");
    }

    @Override
    public void ensureCapacity(CommandList commandList, int elementCount) {
    }

    @Override
    @Deprecated
    public int getDeviceUsedMemory() {
        return this.used * this.stride;
    }

    @Override
    @Deprecated
    public int getDeviceAllocatedMemory() {
        return this.used * this.stride;
    }

    @Override
    public long getDeviceUsedMemoryL() {
        return (long) this.used * this.stride;
    }

    @Override
    public long getDeviceAllocatedMemoryL() {
        return (long) this.used * this.stride;
    }
}
