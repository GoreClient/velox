package org.taumc.velox.vulkan;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;

import java.nio.ByteBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * All terrain of a world: one vertex buffer and one index buffer, shared by every region. Takes the place of the
 * staging buffer, which is what the region manager creates once and hands to its regions.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkTerrainMemory implements StagingBuffer {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static final int VERTEX_MIB = Math.max(16, Math.min(4096, Integer.getInteger("velox.vkVertexMiB", 256)));
    private static final int INDEX_MIB = Math.max(4, Math.min(1024, Integer.getInteger("velox.vkIndexMiB", 32)));

    /** Regions that can be loaded at the same time. 64 chunks of view distance need about 1,200. */
    static final int REGIONS = 4096;

    static final int INDEX_BYTES = 4;

    private static VkTerrainMemory current;

    /** Empty memory of the last world. A reload gives everything back and asks again at once; new buffers would stall it. */
    private static Native spare;

    /** The buffers on the card and who owns which part. The heaps stay with them: they know what the card may still read. */
    private static final class Native {
        final long handle;
        final int unit;
        final VkHeap vertices, indices;

        Native(int unit) {
            long vertexBytes = (long) VERTEX_MIB << 20, indexBytes = (long) INDEX_MIB << 20;
            this.unit = unit;
            this.handle = VkTerrain.create(vertexBytes, indexBytes, REGIONS, VkCommandBatch.PATTERN_QUADS);
            this.vertices = new VkHeap(this.backing(VkTerrain.VERTICES, unit), 0, (int) (vertexBytes / unit), Integer.MAX_VALUE / 4);
            // The renderer keeps index offsets in bytes in a signed int.
            this.indices = new VkHeap(this.backing(VkTerrain.INDICES, INDEX_BYTES), VkCommandBatch.PATTERN_QUADS * 6,
                    (int) (indexBytes / INDEX_BYTES), Integer.MAX_VALUE / INDEX_BYTES);
        }

        private VkHeap.Backing backing(int buffer, int unit) {
            return new VkHeap.Backing() {
                @Override
                public long frame() {
                    return VkTerrain.frame();
                }

                @Override
                public void grow(int units) {
                    VkTerrain.grow(Native.this.handle, buffer, (long) units * unit);
                }
            };
        }
    }

    private long terrain;
    private final int unit;
    private final Native memory;
    private final VkHeap vertices, indices;

    /** @param unit bytes of one unit of the vertex buffer: a quad */
    public VkTerrainMemory(int unit) {
        VkMode.refuseOpenGlExperiments();

        if (current != null) {
            throw new IllegalStateException("The last world's terrain memory was not given back");
        }

        // Also loads the LWJGL access class here: it needs the render thread, and otherwise a meshing thread would be first.
        if (LWJGL.getPointerSize() != 8) {
            throw new IllegalStateException("The Vulkan renderer needs a 64-bit Java");
        }

        boolean ready;

        try {
            ready = VkTerrain.ready();
        } catch (UnsatisfiedLinkError e) {
            throw new IllegalStateException("-Dgore.vulkan=true, but the Vulkan engine's library is not loaded", e);
        }

        if (!ready) {
            throw new IllegalStateException("-Dgore.vulkan=true, but the Vulkan engine was not started");
        }

        if (spare != null && spare.unit != unit) {
            VkTerrain.destroy(spare.handle);
            spare = null;
        }

        this.memory = spare != null ? spare : new Native(unit);
        spare = null;
        this.unit = unit;
        this.terrain = this.memory.handle;
        this.vertices = this.memory.vertices;
        this.indices = this.memory.indices;
        current = this;
    }

    /** {@return the terrain memory of the world being drawn} */
    static VkTerrainMemory current() {
        if (current == null) {
            throw new IllegalStateException("No terrain memory");
        }

        return current;
    }

    long handle() {
        if (this.terrain == 0) {
            throw new IllegalStateException("Terrain memory was given back");
        }

        return this.terrain;
    }

    public VkHeap vertices() {
        return this.vertices;
    }

    public VkHeap indices() {
        return this.indices;
    }

    /** Copies a mesh or an index list to where {@code heap} put it. The data can be freed right after. */
    public void upload(VkHeap heap, int start, ByteBuffer data) {
        boolean vertex = heap == this.vertices;
        VkTerrain.upload(this.handle(), vertex ? VkTerrain.VERTICES : VkTerrain.INDICES,
                (long) start * (vertex ? this.unit : INDEX_BYTES), LWJGL.memAddress(data), data.remaining());
    }

    @Override
    public void enqueueCopy(CommandList commandList, ByteBuffer data, GlBuffer dst, long writeOffset) {
        throw new UnsupportedOperationException("OpenGL buffers do not exist in the Vulkan renderer");
    }

    @Override
    public void flush(CommandList commandList) {
    }

    @Override
    public void flip() {
    }

    @Override
    public void delete(CommandList commandList) {
        if (this.terrain == 0) {
            return;
        }

        LOGGER.info("Velox: terrain memory given back: {} of {} MiB vertices still in use, {} MiB copied, grown {} times",
                ((long) this.vertices.used() * this.unit) >> 20, ((long) this.vertices.capacity() * this.unit) >> 20,
                VkTerrain.stat(this.terrain, 0) >> 20, VkTerrain.stat(this.terrain, 2));

        // Memory that is not empty would leak, and memory that grew is better given back.
        if (this.vertices.used() == 0 && this.indices.used() == 0 && VkTerrain.stat(this.terrain, 2) == 0) {
            spare = this.memory;
        } else {
            VkTerrain.destroy(this.terrain);
        }

        this.terrain = 0;

        if (current == this) {
            current = null;
        }
    }

    @Override
    public String toString() {
        long v = this.unit;
        return String.format("Vulkan, vertices %d of %d MiB (%d holes), indices %d of %d MiB, %d MiB copied, %d draws",
                (this.vertices.used() * v) >> 20, (this.vertices.capacity() * v) >> 20, this.vertices.holes(),
                ((long) this.indices.used() * INDEX_BYTES) >> 20, ((long) this.indices.capacity() * INDEX_BYTES) >> 20,
                this.terrain == 0 ? 0 : VkTerrain.stat(this.terrain, 0) >> 20, this.terrain == 0 ? 0 : VkTerrain.stat(this.terrain, 1));
    }
}
