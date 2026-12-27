// The region walk and the batch cache follow DefaultChunkRenderer of Celeritas.
package org.taumc.velox.vulkan;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderer;
import org.embeddedt.embeddium.impl.render.chunk.DefaultChunkRenderer;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataStorage;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderListIterable;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.BatchAssembler;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.CachedBatch;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.TerrainSampling;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Iterator;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Draws terrain with the Gore Vulkan engine: every layer is one indirect draw over all visible regions. The command
 * list is only sent again when a region's part of it changed. Which sections are visible, their order and which faces
 * are skipped is decided by the same code as with OpenGL.
 *
 * <p>Matrices, fog range, textures, blending, depth and alpha test come from the state the game has set, which the
 * engine tracks.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkChunkRenderer implements ChunkRenderer {
    private static final int MAX_LAYERS = 8;
    /** Where the clouds start; regions are 64 blocks high and none reaches across. */
    private static final int CLOUDS = 128;

    private final RenderPassConfiguration<?> configuration;
    private final FogService fog;
    private final BatchAssembler assembler;
    private final VkRegionTable table = new VkRegionTable();
    private final Reference2ReferenceOpenHashMap<TerrainRenderPass, Layer> layers = new Reference2ReferenceOpenHashMap<>();

    private CachedBatch[] found = new CachedBatch[256];
    private IntBuffer commands = ints(4096);
    private final IntBuffer row = ints(VkRegionTable.INTS);

    /** What the engine was last told to draw for a pass. */
    private static final class Layer {
        final int index;
        CachedBatch[] batches = new CachedBatch[256];
        int batchCount;

        Layer(int index) {
            this.index = index;
        }
    }

    public VkChunkRenderer(RenderDevice device, RenderPassConfiguration<?> configuration, FogService fog) {
        VkMode.refuseOpenGlExperiments();

        configuration.getAllKnownRenderPasses().forEach(pass -> {
            if (pass.vertexType() != ChunkMeshFormats.VANILLA_LIKE || pass.primitiveType() != QuadPrimitiveType.TRIANGULATED
                    || pass.hasNoLightmap() || !pass.extraDefines().isEmpty()) {
                throw new IllegalStateException("The Vulkan terrain shader cannot draw the pass " + pass);
            }
        });

        if (configuration.terrainSampling() != TerrainSampling.NATIVE) {
            throw new IllegalStateException("The Vulkan terrain shader has no " + configuration.terrainSampling() + " filtering");
        }

        this.configuration = configuration;
        this.fog = fog;
        this.assembler = new BatchAssembler(device);
    }

    private static IntBuffer ints(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
    }

    @Override
    public void render(ChunkRenderMatrices matrices, CommandList commandList, ChunkRenderListIterable renderLists,
                       TerrainRenderPass pass, CameraTransform occlusionCamera, CameraTransform camera) {
        if (!renderLists.hasPass(pass)) {
            return;
        }

        if (org.taumc.velox.VeloxTerrainTuning.TRANSLUCENCY_TRIGGER && pass.isSorted()) {
            org.taumc.velox.terrain.sorting.TreeResortTrigger.onProjection(matrices.projection());
        }

        long terrain = VkTerrainMemory.current().handle();
        long now = System.nanoTime(), youngest = Long.MAX_VALUE;
        boolean faceCulling = !pass.isSorted();
        var cacheKey = new SectionRenderDataStorage.BatchCacheParams(faceCulling, DefaultChunkRenderer.DEFAULT_VIEW);
        int count = 0, size = 0;
        boolean high = false; // over all regions in view, so that every pass of a frame gets the same answer

        for (Iterator<ChunkRenderList> lists = renderLists.iterator(pass.isReverseOrder()); lists.hasNext(); ) {
            ChunkRenderList list = lists.next();
            RenderRegion region = list.getRegion();
            high |= region.getOriginY() >= CLOUDS && list.getSectionsWithGeometryCount() > 0;
            long loaded = region.getNewestSectionLoadTime();

            if (loaded != 0) {
                youngest = Math.min(youngest, now - loaded);
            }

            var storage = region.getStorage(pass);

            if (storage == null) {
                continue;
            }

            var cached = this.regionBatch(commandList, region, storage, list, occlusionCamera, pass, faceCulling, cacheKey);
            var batch = cached.getBatch();

            if (batch == null || batch.isEmpty()) {
                continue;
            }

            if (this.table.needs(region)) {
                VkRegionTable.write(this.row, region.getOriginX(), region.getOriginY(), region.getOriginZ(), region.getSectionLoadTimes());
                VkTerrain.region(terrain, region.getId(), LWJGL.memAddress(this.row.clear()));
            }

            if (count == this.found.length) {
                this.found = Arrays.copyOf(this.found, count * 2);
            }

            this.found[count++] = cached;
            size += batch.size();
        }

        if (count == 0) {
            return;
        }

        Layer layer = this.layers.computeIfAbsent(pass, p -> {
            if (this.layers.size() == MAX_LAYERS) {
                throw new IllegalStateException("More than " + MAX_LAYERS + " terrain passes");
            }

            return new Layer(this.layers.size());
        });

        if (!same(layer.batches, layer.batchCount, this.found, count)) {
            this.send(terrain, layer, count, size);
        }

        int fadeMillis = VkChunkFade.millis(pass);
        int fade = fadeMillis > 0 && youngest < fadeMillis * 1_000_000L ? fadeMillis * 10 : 0;
        float[] color = this.fog.getFogColor();

        // Sets and clears the game's alpha test like the OpenGL path; the engine takes it from there.
        pass.startDrawing();
        VkTerrain.draw(terrain, layer.index, VkTerrain.TEST_ALPHA | (high && camera.intY <= CLOUDS ? VkTerrain.HIGH : 0) | (pass.supportsFragmentDiscard() ? VkTerrain.CUTOUT : 0),
                camera.intX, camera.intY, camera.intZ, camera.fracX, camera.fracY, camera.fracZ,
                color[0], color[1], color[2], VkRegionTable.time(now), fade);
        pass.endDrawing();
    }

    private void send(long terrain, Layer layer, int count, int size) {
        int needed = size * VkCommandBatch.INTS;

        if (this.commands.capacity() < needed) {
            this.commands = ints(Math.max(needed, this.commands.capacity() * 2));
        }

        this.commands.clear();

        for (int i = 0; i < count; i++) {
            ((VkCommandBatch) this.found[i].getBatch()).copyTo(this.commands);
        }

        this.commands.clear();
        VkTerrain.commands(terrain, layer.index, LWJGL.memAddress(this.commands), size);

        // Swap the two lists and forget the rest of the old one, so that it does not keep batches alive.
        CachedBatch[] old = layer.batches;
        Arrays.fill(old, 0, layer.batchCount, null);
        layer.batches = this.found;
        layer.batchCount = count;
        this.found = old;
    }

    static boolean same(Object[] a, int countA, Object[] b, int countB) {
        if (countA != countB) {
            return false;
        }

        for (int i = 0; i < countA; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }

        return true;
    }

    private CachedBatch regionBatch(CommandList commandList, RenderRegion region, SectionRenderDataStorage storage,
                                    ChunkRenderList list, CameraTransform camera, TerrainRenderPass pass, boolean faceCulling,
                                    SectionRenderDataStorage.BatchCacheParams key) {
        var cached = storage.getCachedMultiDrawBatch(commandList, key);

        if (cached == null || !cached.isValidFor(list.getSectionsWithGeometry(), list.getSectionsWithGeometryCount(),
                camera.intX, camera.intY, camera.intZ)) {
            cached = this.assembler.createCachedBatch(region, storage, list, camera, pass, faceCulling, commandList, (c, r, p) -> null);
            storage.storeCachedMultiDrawBatch(commandList, key, cached);
        }

        return cached;
    }

    @Override
    public void delete(CommandList commandList) {
        this.layers.clear();
        this.configuration.terrainSampling().delete();
    }

    @Override
    public RenderPassConfiguration<?> getRenderPassConfiguration() {
        return this.configuration;
    }
}
