// Modified by Velox (a fork of Celeritas), 2026-12-17: geometry in a shared page (-Dvelox.pageArena) when a page arena is given;
// tessellations keyed by any object, so a 16-bit-index tessellation (-Dvelox.u16Indices) sits beside the pass's own.
// Modified by Velox (a fork of Celeritas), 2026-12-24: regions share the terrain buffers of the Vulkan renderer (-Dgore.vulkan=true).
package org.embeddedt.embeddium.impl.render.chunk.region;

import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import lombok.Getter;
import org.embeddedt.embeddium.impl.gl.arena.GlBufferArena;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.functions.DeviceFunctions;
import org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation;
import org.embeddedt.embeddium.impl.gl.texture.GlBufferTexture;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataStorage;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class RenderRegion {
    public static final int REGION_WIDTH = 8;
    public static final int REGION_HEIGHT = 4;
    public static final int REGION_LENGTH = 8;

    public static final int REGION_BLOCK_WIDTH = REGION_WIDTH * 16;
    public static final int REGION_BLOCK_HEIGHT = REGION_HEIGHT * 16;
    public static final int REGION_BLOCK_LENGTH = REGION_LENGTH * 16;

    private static final int REGION_WIDTH_M = RenderRegion.REGION_WIDTH - 1;
    private static final int REGION_HEIGHT_M = RenderRegion.REGION_HEIGHT - 1;
    private static final int REGION_LENGTH_M = RenderRegion.REGION_LENGTH - 1;

    public static final int REGION_WIDTH_SH = Integer.bitCount(REGION_WIDTH_M);
    public static final int REGION_HEIGHT_SH = Integer.bitCount(REGION_HEIGHT_M);
    public static final int REGION_LENGTH_SH = Integer.bitCount(REGION_LENGTH_M);

    public static final int REGION_SIZE = REGION_WIDTH * REGION_HEIGHT * REGION_LENGTH;

    static {
        if(!MathUtil.isPowerOfTwo(REGION_WIDTH) || !MathUtil.isPowerOfTwo(REGION_HEIGHT) || !MathUtil.isPowerOfTwo(REGION_LENGTH)) {
            throw new IllegalStateException("Region width/height/length are not powers of two");
        }
    }

    private static final int MINIMUM_GEOMETRY_ARENA_BYTES = 512 * 1024;
    private static final int MINIMUM_INDEX_ARENA_BYTES = 64 * 1024;

    private final StagingBuffer stagingBuffer;
    private final int commonVertexStride;
    private final int x, y, z;

    @Getter
    private final int id;

    private final RenderSection[] sections = new RenderSection[RenderRegion.REGION_SIZE];
    @Getter
    private final long[] sectionLoadTimes = new long[RenderRegion.REGION_SIZE];
    @Getter
    private long newestSectionLoadTime;

    private int sectionCount;

    /** Velox: changes with every change of {@link #sectionLoadTimes}. */
    @Getter
    private int loadTimeRevision;

    private final Map<TerrainRenderPass, SectionRenderDataStorage> sectionRenderData = new Reference2ReferenceOpenHashMap<>();

    @Nullable
    private DeviceResources resources;

    /**
     * Incremented each time the set of render passes in the region is changed.
     */
    @Getter
    private int passSetUpdateCount = 0;

    /**
     * Incremented each time the built data of any section in this region changes, or a section is added to or
     * removed from the region. Consumers that derive per-region state from section data can compare this against a
     * cached value to skip recomputation.
     */
    @Getter
    private int dataRevision = 0;

    // Velox: when set, the region's geometry arena is a span of one of its pages
    @Nullable
    private final org.taumc.velox.terrain.page.VeloxPageArena pageArena;

    RenderRegion(int x, int y, int z, int id, StagingBuffer stagingBuffer, int commonVertexStride) {
        this(x, y, z, id, stagingBuffer, commonVertexStride, null);
    }

    RenderRegion(int x, int y, int z, int id, StagingBuffer stagingBuffer, int commonVertexStride,
                 @Nullable org.taumc.velox.terrain.page.VeloxPageArena pageArena) {
        this.x = x;
        this.y = y;
        this.z = z;

        this.id = id;
        this.stagingBuffer = stagingBuffer;
        this.commonVertexStride = commonVertexStride;
        this.pageArena = pageArena;
    }

    public static long key(int x, int y, int z) {
        return PositionUtil.packSection(x, y, z);
    }

    public int getChunkX() {
        return this.x << REGION_WIDTH_SH;
    }

    public int getChunkY() {
        return this.y << REGION_HEIGHT_SH;
    }

    public int getChunkZ() {
        return this.z << REGION_LENGTH_SH;
    }

    public int getOriginX() {
        return this.getChunkX() << 4;
    }

    public int getOriginY() {
        return this.getChunkY() << 4;
    }

    public int getOriginZ() {
        return this.getChunkZ() << 4;
    }

    public int getCenterX() {
        return (this.getChunkX() + REGION_WIDTH / 2) << 4;
    }

    public int getCenterY() {
        return (this.getChunkY() + REGION_HEIGHT / 2) << 4;
    }

    public int getCenterZ() {
        return (this.getChunkZ() + REGION_LENGTH / 2) << 4;
    }

    public void delete(CommandList commandList) {
        for (var storage : this.sectionRenderData.values()) {
            storage.delete(commandList);
        }

        this.sectionRenderData.clear();

        if (this.resources != null) {
            this.resources.delete(commandList);
            this.resources = null;
        }

        Arrays.fill(this.sections, null);
        Arrays.fill(this.sectionLoadTimes, 0);
    }

    public boolean isEmpty() {
        return this.sectionCount == 0;
    }

    public void onSectionDataChanged() {
        this.dataRevision++;
    }

    public SectionRenderDataStorage getStorage(TerrainRenderPass pass) {
        return this.sectionRenderData.get(pass);
    }

    public SectionRenderDataStorage createStorage(TerrainRenderPass pass, RenderPassConfiguration<?> renderPassConfiguration) {
        var storage = this.sectionRenderData.get(pass);

        if (storage == null) {
            var primitiveType = renderPassConfiguration.getPrimitiveTypeForPass(pass);
            int bytesPerPrimitive = renderPassConfiguration.getVertexTypeForPass(pass).getLayout().bytesPerPrimitive(primitiveType);

            if (this.commonVertexStride % bytesPerPrimitive != 0) {
                throw new IllegalStateException("Pass " + pass + " uses " + bytesPerPrimitive + " bytes per primitive"
                        + ", which does not divide the region's common vertex stride of " + this.commonVertexStride
                        + "; its vertex format was not declared by the render pass configuration");
            }

            int verticesPerArenaElement = (this.commonVertexStride / bytesPerPrimitive) * primitiveType.getVerticesPerPrimitive();
            this.sectionRenderData.put(pass, storage = new SectionRenderDataStorage(primitiveType, pass.isSorted(), verticesPerArenaElement));
            this.passSetUpdateCount++;
        }

        return storage;
    }

    public void removeEmptyStorages(CommandList commandList) {
        if (this.sectionRenderData.isEmpty()) {
            return;
        }

        boolean anyRemoved = this.sectionRenderData.values().removeIf(s -> {
            if (s.isEmpty()) {
                s.delete(commandList);
                return true;
            } else {
                return false;
            }
        });

        if (anyRemoved) {
            this.passSetUpdateCount++;
        }
    }

    public void removeMeshes(int sectionIndex) {
        if (this.sectionRenderData.isEmpty()) {
            return;
        }
        for (var storage : this.sectionRenderData.values()) {
            storage.removeMeshes(sectionIndex);
        }
    }

    public boolean hasSectionsInPass(TerrainRenderPass pass) {
        return this.sectionRenderData.containsKey(pass);
    }

    // Velox: the passes as an array, the same instance for every region with the same set. Render thread only.
    private static final java.util.ArrayList<TerrainRenderPass[]> VELOX_PASS_SETS = new java.util.ArrayList<>();
    private TerrainRenderPass[] veloxPasses;
    private int veloxPassesAt = -1;

    public TerrainRenderPass[] veloxPasses() {
        if (this.veloxPassesAt != this.passSetUpdateCount || this.veloxPasses.length != this.sectionRenderData.size()) {
            this.veloxPasses = this.findVeloxPasses();
            this.veloxPassesAt = this.passSetUpdateCount;
        }

        return this.veloxPasses;
    }

    private TerrainRenderPass[] findVeloxPasses() {
        search:
        for (TerrainRenderPass[] known : VELOX_PASS_SETS) {
            if (known.length != this.sectionRenderData.size()) {
                continue;
            }

            for (TerrainRenderPass pass : known) {
                if (!this.sectionRenderData.containsKey(pass)) { // by identity, like the map
                    continue search;
                }
            }

            return known;
        }

        if (VELOX_PASS_SETS.size() >= 64) {
            VELOX_PASS_SETS.clear(); // every reload makes new passes
        }

        TerrainRenderPass[] passes = this.sectionRenderData.keySet().toArray(new TerrainRenderPass[0]);
        VELOX_PASS_SETS.add(passes);
        return passes;
    }

    public Set<TerrainRenderPass> getPasses() {
        return this.sectionRenderData.keySet();
    }

    public void refresh(CommandList commandList) {
        if (this.resources != null) {
            this.resources.deleteTessellations(commandList);
        }

        for (var storage : this.sectionRenderData.values()) {
            storage.onBufferResized();
        }
    }

    private void invalidateCachedBatches() {
        for (var storage : this.sectionRenderData.values()) {
            storage.invalidateCachedBatches();
        }
    }

    public void addSection(RenderSection section) {
        var sectionIndex = section.getSectionIndex();
        var prev = this.sections[sectionIndex];

        if (prev != null) {
            throw new IllegalStateException("Section has already been added to the region");
        }

        this.sections[sectionIndex] = section;
        this.clearLoadTime(sectionIndex);
        this.sectionCount++;
        this.dataRevision++;
    }

    public void removeSection(RenderSection section) {
        var sectionIndex = section.getSectionIndex();
        var prev = this.sections[sectionIndex];

        if (prev == null) {
            throw new IllegalStateException("Section was not loaded within the region");
        } else if (prev != section) {
            throw new IllegalStateException("Tried to remove the wrong section");
        }

        for (var storage : this.sectionRenderData.values()) {
            storage.removeMeshes(sectionIndex);
        }

        this.sections[sectionIndex] = null;
        this.clearLoadTime(sectionIndex);
        this.sectionCount--;
        this.dataRevision++;
    }

    public void updateSectionLoadTime(RenderSection section) {
        long timestamp = System.nanoTime();
        this.sectionLoadTimes[section.getSectionIndex()] = timestamp;
        this.newestSectionLoadTime = timestamp;
        this.loadTimeRevision++;
    }

    private void clearLoadTime(int sectionIndex) {
        if (this.sectionLoadTimes[sectionIndex] != 0) {
            this.sectionLoadTimes[sectionIndex] = 0;
            this.loadTimeRevision++;
        }
    }

    @Nullable
    public RenderSection getSection(int id) {
        return this.sections[id];
    }

    @Nullable
    public DeviceResources getResources() {
        return this.resources;
    }

    public DeviceResources createResources(CommandList commandList) {
        if (this.resources == null) {
            this.resources = new DeviceResources(commandList, this.stagingBuffer, this.commonVertexStride, this.pageArena);
        }

        return this.resources;
    }

    public void update(CommandList commandList) {
        var resources = this.resources;

        if (resources == null) {
            return;
        }

        if (resources.shouldDelete()) {
            resources.delete(commandList);
            this.resources = null;
            this.invalidateCachedBatches();
        } else if (resources.deleteIndexArenaIfPossible(commandList)) {
            this.invalidateCachedBatches();
        }
    }

    public static class DeviceResources {
        private final GlBufferArena geometryArena;
        private final StagingBuffer stagingBuffer;
        private GlBufferArena indexArena;
        private GlBufferTexture vertexDataTexture;
        private final Map<Object, GlTessellation> tessellations = new Object2ReferenceOpenHashMap<>();

        public DeviceResources(CommandList commandList, StagingBuffer stagingBuffer, int commonVertexStride) {
            this(commandList, stagingBuffer, commonVertexStride, null);
        }

        public DeviceResources(CommandList commandList, StagingBuffer stagingBuffer, int commonVertexStride,
                               @Nullable org.taumc.velox.terrain.page.VeloxPageArena pageArena) {
            this.geometryArena = stagingBuffer instanceof org.taumc.velox.vulkan.VkTerrainMemory vk
                    ? new org.embeddedt.embeddium.impl.gl.arena.VkBufferArena(vk, vk.vertices(), commonVertexStride)
                    : pageArena != null
                    ? new GlBufferArena(commandList, commonVertexStride, MINIMUM_GEOMETRY_ARENA_BYTES, stagingBuffer, pageArena)
                    : new GlBufferArena(commandList, commonVertexStride, MINIMUM_GEOMETRY_ARENA_BYTES, stagingBuffer);
            this.stagingBuffer = stagingBuffer;
        }

        public GlTessellation getTessellation(Object key) {
            return this.tessellations.get(key);
        }

        public void updateTessellation(CommandList commandList, Object key, GlTessellation tessellation) {
            var previous = this.tessellations.put(key, tessellation);

            if (previous != null) {
                previous.delete(commandList);
            }
        }

        public void deleteTessellations(CommandList commandList) {
            for (var tessellation : this.tessellations.values()) {
                tessellation.delete(commandList);
            }

            this.tessellations.clear();
        }

        public GlBuffer getVertexBuffer() {
            return this.geometryArena.getBufferObject();
        }

        /**
         * Binds a texture buffer over the geometry arena to the active texture unit, for passes that pull vertex data.
         */
        public void bindVertexDataTexture(DeviceFunctions functions) {
            // Velox: a paged arena's segments are addressed from the start of the page buffer
            long texels = this.geometryArena.getBufferObjectBytes() / 4;

            if (texels > functions.maxTextureBufferTexels()) {
                throw new IllegalStateException("Geometry arena of " + texels + " texels exceeds the device's texture buffer limit of "
                        + functions.maxTextureBufferTexels());
            }

            if (this.vertexDataTexture == null) {
                this.vertexDataTexture = new GlBufferTexture();
            }

            this.vertexDataTexture.bind(functions.textureBufferFunctions(), this.geometryArena.getBufferObject());
        }

        public GlBuffer getIndexBuffer() {
            if (this.indexArena == null) {
                throw new IllegalStateException("Attempted to retrieve index buffer for a non-indexed region");
            }
            return this.indexArena.getBufferObject();
        }

        public void delete(CommandList commandList) {
            this.deleteTessellations(commandList);
            if (this.vertexDataTexture != null) {
                this.vertexDataTexture.delete();
                this.vertexDataTexture = null;
            }
            this.geometryArena.delete(commandList);
            if (this.indexArena != null) {
                this.indexArena.delete(commandList);
            }
        }

        public GlBufferArena getGeometryArena() {
            return this.geometryArena;
        }

        public GlBufferArena getIndexArena() {
            return this.indexArena;
        }

        public GlBufferArena getOrCreateIndexArena(CommandList commandList) {
            if (this.indexArena == null) {
                this.indexArena = this.stagingBuffer instanceof org.taumc.velox.vulkan.VkTerrainMemory vk
                        ? new org.embeddedt.embeddium.impl.gl.arena.VkBufferArena(vk, vk.indices(), 4)
                        : new GlBufferArena(commandList, 4, MINIMUM_INDEX_ARENA_BYTES, this.stagingBuffer);
            }
            return this.indexArena;
        }

        public boolean shouldDelete() {
            return this.geometryArena.isEmpty();
        }

        public boolean deleteIndexArenaIfPossible(CommandList commandList) {
            if (this.indexArena == null || !this.indexArena.isEmpty()) {
                return false;
            }

            this.deleteTessellations(commandList);
            this.indexArena.delete(commandList);
            this.indexArena = null;

            return true;
        }
    }
}
