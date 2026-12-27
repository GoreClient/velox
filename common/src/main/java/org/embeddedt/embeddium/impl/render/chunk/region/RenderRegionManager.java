// Modified by Velox (a fork of Celeritas), 2026-12-16: staging path override (-Dvelox.stagingPath); 2026-12-17: optional page arena and region slots (-Dvelox.pageArena, -Dvelox.pageMultidraw); staging self-calibration (-Dvelox.calibrateStaging).
// Modified by Velox (a fork of Celeritas), 2026-12-24: terrain memory of the Vulkan renderer in place of a staging buffer (-Dgore.vulkan=true).
package org.embeddedt.embeddium.impl.render.chunk.region;

import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.*;
import org.embeddedt.embeddium.impl.gl.arena.PendingUpload;
import org.embeddedt.embeddium.impl.gl.arena.staging.FallbackStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkSortOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkTaskOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.jetbrains.annotations.NotNull;
import org.taumc.velox.terrain.StagingPathChoice;

import java.util.*;

public class RenderRegionManager {
    private final Long2ReferenceOpenHashMap<RenderRegion> regions = new Long2ReferenceOpenHashMap<>();
    private final BitSet regionIds = new BitSet();
    private int nextFreeId = 0;

    private final StagingBuffer stagingBuffer;

    private final RenderPassConfiguration<?> renderPassConfiguration;

    private final int commonVertexStride;

    // Velox: shared geometry pages (null when -Dvelox.pageArena is off), and the region-slot bits written into
    // vertices (0 when -Dvelox.pageMultidraw is off or a pass can't carry them)
    @org.jetbrains.annotations.Nullable
    private final org.taumc.velox.terrain.page.VeloxPageArena pageArena;
    private final int pageSlotBits;

    public RenderRegionManager(CommandList commandList, RenderPassConfiguration<?> renderPassConfiguration) {
        this.renderPassConfiguration = renderPassConfiguration;
        this.commonVertexStride = computeCommonVertexStride(renderPassConfiguration);
        this.stagingBuffer = org.taumc.velox.vulkan.VkMode.ACTIVE
                ? new org.taumc.velox.vulkan.VkTerrainMemory(this.commonVertexStride) : createStagingBuffer(commandList);

        this.pageSlotBits = org.taumc.velox.terrain.page.VeloxPages.configure(renderPassConfiguration);
        this.pageArena = org.taumc.velox.VeloxTerrainTuning.PAGE_ARENA
                ? new org.taumc.velox.terrain.page.VeloxPageArena(this.commonVertexStride,
                        org.taumc.velox.VeloxTerrainTuning.PAGE_MIB * 1024L * 1024L, this.pageSlotBits)
                : null;
    }

    /** Velox: the page arena, or null when it is off. */
    public @org.jetbrains.annotations.Nullable org.taumc.velox.terrain.page.VeloxPageArena getPageArena() {
        return this.pageArena;
    }

    /**
     * Picks the element size of every region's geometry arena. It holds a whole number of primitives for every pass, so
     * each allocation starts on a primitive boundary. Shaders rely on this to find a vertex's corner from
     * {@code gl_VertexID}.
     */
    private static int computeCommonVertexStride(RenderPassConfiguration<?> renderPassConfiguration) {
        return renderPassConfiguration.getAllKnownRenderPasses()
                .mapToInt(pass -> pass.vertexType().getLayout().bytesPerPrimitive(pass.primitiveType()))
                .reduce(1, MathUtil::lcm);
    }

    private int veloxUpdates;

    public void update() {
        this.stagingBuffer.flip();

        // Velox: this only frees what emptied regions still hold, so a few frames later is as good
        if (this.pageArena == null && (++this.veloxUpdates & 15) != 0) {
            return;
        }

        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            Iterator<RenderRegion> it = this.regions.values()
                    .iterator();

            while (it.hasNext()) {
                RenderRegion region = it.next();
                region.update(commandList);

                if (region.isEmpty()) {
                    region.delete(commandList);

                    it.remove();

                    this.regionIds.clear(region.getId());
                    this.nextFreeId = Math.min(this.nextFreeId, region.getId());
                }
            }

            if (this.pageArena != null) {
                this.compactPages(commandList);
            }
        }
    }

    /**
     * Velox: empties the least-used page a few regions per frame (moving each region's span to another page,
     * compacted), then frees pages that hold nothing.
     */
    private void compactPages(CommandList commandList) {
        var page = this.pageArena.pickPageToEmpty();

        if (page != null) {
            long budget = org.taumc.velox.VeloxTerrainTuning.PAGE_MOVE_KIB_PER_FRAME * 1024L;

            for (RenderRegion region : this.regions.values()) {
                var resources = region.getResources();

                if (resources == null) {
                    continue;
                }

                long moved = resources.getGeometryArena().relocateOutOf(commandList, page);

                if (moved >= 0) {
                    region.refresh(commandList);
                    budget -= moved;

                    if (budget <= 0) {
                        break;
                    }
                }
            }
        }

        this.pageArena.deleteEmptyPages(commandList);
    }

    public void uploadMeshes(CommandList commandList, Collection<ChunkJobResult.Success<? extends ChunkTaskOutput>> results, Runnable graphUpdateTrigger) {
        for (var entry : this.createMeshUploadQueues(results)) {
            new MeshUploader(commandList, entry.getKey(), graphUpdateTrigger).processResults(entry.getValue());
        }
    }

    /* Copied from fastutil 8 as we don't have access to it when limited to fastutil 7 */
    private static <K, V> ObjectIterable<Reference2ReferenceMap.Entry<K, V>> fastIterable(Reference2ReferenceMap<K, V> map) {
        final ObjectSet<Reference2ReferenceMap.Entry<K, V>> entries = map.reference2ReferenceEntrySet();
        return entries instanceof Reference2ReferenceMap.FastEntrySet ? () -> ((Reference2ReferenceMap.FastEntrySet<K, V>)entries).fastIterator() : entries;
    }

    private class MeshUploader {
        private final ArrayList<PendingSectionUpload> uploads = new ArrayList<>();
        private final CommandList commandList;
        private final RenderRegion region;
        private final Runnable graphUpdateTrigger;

        private boolean needIndexBuffer;

        private MeshUploader(CommandList commandList, RenderRegion region, Runnable graphUpdateTrigger) {
            this.commandList = commandList;
            this.region = region;
            this.graphUpdateTrigger = graphUpdateTrigger;
        }

        private void processBuildResult(ChunkBuildOutput result) {
            // Delete all existing data for the section in the region
            region.removeMeshes(result.render.getSectionIndex());

            // Add uploads for any new data
            for (var entry : fastIterable(result.meshes)) {
                BuiltSectionMeshParts mesh = Objects.requireNonNull(entry.getValue());

                needIndexBuffer |= mesh.indexBuffer() != null;

                uploads.add(new PendingMeshRebuildUpload(result.render, mesh, entry.getKey(),
                        PendingUpload.of(mesh.vertexBuffer()), PendingUpload.of(mesh.indexBuffer())));
            }
        }

        private void processSortResult(ChunkSortOutput result) {
            needIndexBuffer = true;

            for (var entry : fastIterable(result.meshes)) {
                var pass = entry.getKey();
                var mesh = entry.getValue();

                var storage = region.getStorage(pass);

                if (storage != null) {
                    storage.removeIndexBuffer(result.render.getSectionIndex());
                }

                uploads.add(new PendingMeshSortUpload(result.render, pass, PendingUpload.of(mesh.indexData())));
            }
        }

        public void processResults(Collection<? extends ChunkTaskOutput> results) {
            for (ChunkTaskOutput output : results) {
                if (output instanceof ChunkBuildOutput result) {
                    processBuildResult(result);
                } else if (output instanceof ChunkSortOutput result) {
                    processSortResult(result);
                } else {
                    throw new IllegalStateException("Unexpected result type: " + output.getClass().getName());
                }
            }

            // If we have nothing to upload, abort!
            if (uploads.isEmpty()) {
                return;
            }

            var resources = region.createResources(commandList);

            // Velox: page multidraw names each vertex's region by its slot in the page; the region keeps that slot
            // number wherever its span moves, so it can be written now
            if (pageSlotBits > 0) {
                int slot = resources.getGeometryArena().getPageSlot();

                for (PendingSectionUpload upload : uploads) {
                    if (upload instanceof PendingMeshRebuildUpload meshUpload && meshUpload.vertexUpload() != null) {
                        org.taumc.velox.terrain.page.VertexSlotPatcher.patch(
                                meshUpload.vertexUpload().getDataBuffer().getDirectBuffer(),
                                meshUpload.pass().vertexType(), slot);
                    }
                }
            }

            boolean bufferChanged = resources.getGeometryArena().upload(commandList, uploads.stream()
                    .map(PendingSectionUpload::vertexUpload).filter(Objects::nonNull));

            if (needIndexBuffer) {
                bufferChanged |= resources.getOrCreateIndexArena(commandList).upload(commandList, uploads.stream()
                        .map(PendingSectionUpload::indexUpload).filter(Objects::nonNull));
            }


            // If any of the buffers changed, the tessellation will need to be updated
            // Once invalidated the tessellation will be re-created on the next attempted use
            if (bufferChanged) {
                region.refresh(commandList);
            }

            int previousPassCookie = region.getPassSetUpdateCount();

            // Collect the upload results
            for (PendingSectionUpload upload : uploads) {
                var storage = region.createStorage(upload.pass(), renderPassConfiguration);
                if (upload instanceof PendingMeshRebuildUpload meshUpload) {
                    // Replace meshes
                    var indexResult = upload.indexUpload() != null ? upload.indexUpload().getResult() : null;
                    storage.setMeshes(upload.section().getSectionIndex(),
                            upload.vertexUpload().getResult(), indexResult, meshUpload.meshData().ranges());
                } else if (upload instanceof PendingMeshSortUpload) {
                    // Replace index buffer
                    storage.replaceIndexBuffer(upload.section().getSectionIndex(), upload.indexUpload().getResult());
                } else {
                    throw new IllegalStateException();
                }
            }

            region.removeEmptyStorages(commandList);

            if (region.getPassSetUpdateCount() != previousPassCookie) {
                graphUpdateTrigger.run();
            }
        }
    }

    private Reference2ReferenceMap.FastEntrySet<RenderRegion, List<ChunkTaskOutput>> createMeshUploadQueues(Collection<ChunkJobResult.Success<? extends ChunkTaskOutput>> results) {
        var map = new Reference2ReferenceOpenHashMap<RenderRegion, List<ChunkTaskOutput>>();

        for (var holder : results) {
            var result = holder.output();
            var queue = map.computeIfAbsent(result.render.getRegion(), k -> new ArrayList<>());
            queue.add(result);
        }

        return map.reference2ReferenceEntrySet();
    }

    public void delete(CommandList commandList) {
        for (RenderRegion region : this.regions.values()) {
            region.delete(commandList);
        }

        this.regions.clear();
        this.stagingBuffer.delete(commandList);

        if (this.pageArena != null) {
            this.pageArena.delete(commandList);
        }
    }

    public Collection<RenderRegion> getLoadedRegions() {
        return this.regions.values();
    }

    public StagingBuffer getStagingBuffer() {
        return this.stagingBuffer;
    }

    public RenderRegion createForChunk(int chunkX, int chunkY, int chunkZ) {
        return this.create(chunkX >> RenderRegion.REGION_WIDTH_SH,
                chunkY >> RenderRegion.REGION_HEIGHT_SH,
                chunkZ >> RenderRegion.REGION_LENGTH_SH);
    }

    private int getNextId() {
        int id = this.nextFreeId;
        this.nextFreeId = this.regionIds.nextClearBit(id + 1);
        this.regionIds.set(id);
        return id;
    }

    @NotNull
    private RenderRegion create(int x, int y, int z) {
        var key = RenderRegion.key(x, y, z);
        var instance = this.regions.get(key);

        if (instance == null) {
            this.regions.put(key, instance = new RenderRegion(x, y, z, this.getNextId(), this.stagingBuffer, this.commonVertexStride, this.pageArena));
        }

        return instance;
    }

    public int getRegionIdsLength() {
        return this.regionIds.length();
    }

    private interface PendingSectionUpload {
        RenderSection section();
        TerrainRenderPass pass();
        PendingUpload vertexUpload();
        PendingUpload indexUpload();
    }

    private record PendingMeshRebuildUpload(RenderSection section, BuiltSectionMeshParts meshData, TerrainRenderPass pass,
                                            PendingUpload vertexUpload, PendingUpload indexUpload) implements PendingSectionUpload {}

    private record PendingMeshSortUpload(RenderSection section, TerrainRenderPass pass, PendingUpload indexUpload) implements PendingSectionUpload {
        @Override
        public PendingUpload vertexUpload() {
            return null;
        }
    }


    private static StagingBuffer createStagingBuffer(CommandList commandList) {
        if (StagingPathChoice.useMapped(MappedStagingBuffer.isSupported(RenderDevice.INSTANCE))
                && !org.taumc.velox.terrain.staging.StagingCalibrator.prefersFallback(commandList)) {
            return new MappedStagingBuffer(commandList);
        }

        return new FallbackStagingBuffer(commandList);
    }
}
