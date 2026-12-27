// Modified by Velox (a fork of Celeritas), 2026-12-16: logs the capability line; keeps the vertex array bound across regions; 2026-12-17: one multidraw per page per pass (-Dvelox.pageMultidraw); 2026-12-17: GPU-driven culling and the Hi-Z depth pyramid (-Dvelox.gpuCulling, -Dvelox.cpuHiZ); 2026-12-17: 16-bit shared index buffers (-Dvelox.u16Indices); 2026-12-18: field of view for the translucency re-sort trigger (-Dvelox.translucencyTrigger); 2026-12-17: precompile ticks and shader warm-up draws (off by default).
package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.taumc.velox.startup.TerrainWarmup;
import org.taumc.velox.startup.VeloxShaderStartup;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.debug.GLDebug;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.state.GlStateService;
import org.embeddedt.embeddium.impl.gl.tessellation.*;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataStorage;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderListIterable;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.BatchAssembler;
import org.taumc.velox.VeloxCapabilities;
import org.taumc.velox.VeloxTerrainTuning;
import org.embeddedt.embeddium.impl.render.chunk.multidraw.CachedBatch;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderOptions;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderTextureSlot;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexLayout;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.taumc.celeritas.lwjgl.GL11;
import org.taumc.celeritas.lwjgl.GL13;

import java.util.Iterator;

public abstract class DefaultChunkRenderer extends ShaderChunkRenderer {
    private final Reference2ReferenceMap<ChunkPrimitiveType, SharedQuadIndexBuffer.Handle> sharedIndexBuffers;

    private final BatchAssembler.TessellationProvider tessellationProvider = new BatchAssembler.TessellationProvider() {
        @Override
        public GlTessellation getTessellation(CommandList commandList, RenderRegion region, TerrainRenderPass pass) {
            return DefaultChunkRenderer.this.prepareTessellation(commandList, region, pass, false);
        }

        @Override
        public GlTessellation getTessellation(CommandList commandList, RenderRegion region, TerrainRenderPass pass, boolean shortIndices) {
            return DefaultChunkRenderer.this.prepareTessellation(commandList, region, pass, shortIndices);
        }
    };

    // Velox: the 16-bit shared index buffers (-Dvelox.u16Indices)
    private final Reference2ReferenceMap<ChunkPrimitiveType, SharedQuadIndexBuffer.Handle> veloxShortIndexBuffers = new Reference2ReferenceOpenHashMap<>();

    /**
     * The texture unit that pulled passes read vertex data from. Loaders bind their own textures to low units, so this
     * stays clear of them. Shader pack programs reserve it when they pull vertex data.
     */
    public static final int VERTEX_DATA_TEXTURE_UNIT = 15;

    public static final int SKY_TEXTURE_UNIT = 14;

    /**
     * Stands in for vertex attributes in pulled passes. Compatibility profiles leave a draw undefined when attribute
     * array 0 is disabled, and pulled shaders don't declare any attributes.
     */
    private static final GlVertexFormat PLACEHOLDER_ATTRIBUTE_FORMAT = GlVertexFormat.builder(4)
            .addElement("celeritas_Placeholder", 0, GlVertexAttributeFormat.UNSIGNED_BYTE, 4, true, false)
            .build();

    private final GlStateService glState;
    protected final BatchAssembler batchAssembler;

    private TerrainRenderPass currentRenderPass;

    // Velox: Hi-Z (null when off or unsupported)
    private final org.taumc.velox.terrain.hiz.GpuCuller veloxCuller;
    private final org.taumc.velox.terrain.hiz.GpuDepthPyramid veloxPyramid;
    private record CulledDraw(RenderRegion region, org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch batch,
                              GlTessellation tessellation) {
    }
    private final java.util.ArrayList<CulledDraw> veloxCulledDraws = new java.util.ArrayList<>();
    private GlVertexFormat currentVertexFormat;

    public DefaultChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration, FogService fogService, GlStateService glState) {
        super(device, renderPassConfiguration, fogService);

        this.glState = glState;
        this.batchAssembler = new BatchAssembler(device);

        VeloxCapabilities.report(device);

        // Velox: Hi-Z. GPU culling needs the culling shader and the pyramid; CPU Hi-Z needs the pyramid and fences.
        org.taumc.velox.terrain.hiz.GpuCuller culler = this.batchAssembler.usesGpuCulling() ? org.taumc.velox.terrain.hiz.GpuCuller.create() : null;
        boolean cpuHiZ = VeloxTerrainTuning.CPU_HIZ && org.taumc.velox.terrain.hiz.CpuHiZ.isSupported();

        if (VeloxTerrainTuning.CPU_HIZ && !cpuHiZ) {
            org.apache.logging.log4j.LogManager.getLogger("Velox").warn("Velox: -Dvelox.cpuHiZ needs GL 3.2 (or ARB_sync); staying off");
        }

        if (VeloxTerrainTuning.GPU_CULLING && culler == null) {
            org.apache.logging.log4j.LogManager.getLogger("Velox").warn("Velox: -Dvelox.gpuCulling needs GL 4.3 and indirect multidraw allowed on this driver, with page multidraw off; staying off");
        }

        this.veloxCuller = culler;
        this.veloxPyramid = culler != null || cpuHiZ ? new org.taumc.velox.terrain.hiz.GpuDepthPyramid(cpuHiZ ? new org.taumc.velox.terrain.hiz.CpuHiZ() : null) : null;

        this.sharedIndexBuffers = new Reference2ReferenceOpenHashMap<>();
    }

    /**
     * The view returned by {@link #getRenderView()} when only the player camera is being rendered.
     */
    public static final Object DEFAULT_VIEW = new Object();

    protected boolean useBlockFaceCulling() {
        return true;
    }

    /**
     * {@return the view being rendered} A view is a sentinel object that stands for one perspective the world is
     * rendered from, such as the player camera or a shader pack's shadow camera. Each view keeps its own cached
     * batches, so views that alternate within a frame don't rebuild each other's. Views are compared by identity and
     * must come from a small fixed set, since every distinct view adds an entry to every region's batch cache.
     */
    protected Object getRenderView() {
        return DEFAULT_VIEW;
    }

    /** Velox: the 16-bit shared index buffer for this primitive type ({@code -Dvelox.u16Indices}). */
    protected final SharedQuadIndexBuffer.Handle getShortIndexBuffer(ChunkPrimitiveType type, CommandList commandList) {
        var buffer = this.veloxShortIndexBuffers.get(type);
        if (buffer == null) {
            buffer = SharedQuadIndexBuffer.acquireShort(commandList, type);
            this.veloxShortIndexBuffers.put(type, buffer);
        }
        return buffer;
    }

    protected final SharedQuadIndexBuffer.Handle getSharedIndexBuffer(ChunkPrimitiveType type, CommandList commandList) {
        var buffer = this.sharedIndexBuffers.get(type);
        if (buffer == null) {
            buffer = SharedQuadIndexBuffer.acquire(commandList, type);
            this.sharedIndexBuffers.put(type, buffer);
        }
        return buffer;
    }

    protected void beginStable(ChunkRenderMatrices matrices, CameraTransform camera,
                               TerrainRenderPass pass, boolean compatible) {}

    protected boolean drawStable(CommandList list, org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch batch,
                                 GlTessellation vao, GlPrimitiveType type) { return false; }

    protected abstract void configureShaderInterface(ChunkShaderInterface shader);

    @Override
    public void render(ChunkRenderMatrices matrices,
                       CommandList commandList,
                       ChunkRenderListIterable renderLists,
                       TerrainRenderPass renderPass,
                       CameraTransform occlusionCamera,
                       CameraTransform camera) {
        this.veloxStartup(commandList);

        if (!renderLists.hasPass(renderPass)) {
            return;
        }

        if (org.taumc.velox.VeloxTerrainTuning.TRANSLUCENCY_TRIGGER && renderPass.isSorted() && this.getRenderView() == DEFAULT_VIEW) {
            // Velox: the re-sort trigger measures its tolerance in pixels of this field of view
            org.taumc.velox.terrain.sorting.TreeResortTrigger.onProjection(matrices.projection());
        }

        // Velox: find out what there is to draw first. Regions often hold a layer that no visible section has, and
        // setting up the program and its uniforms costs more than the lookup.
        if (!this.collectDraws(commandList, renderLists, renderPass, occlusionCamera)) {
            return;
        }

        this.veloxNewestSection = newestSection(renderLists);
        this.begin(renderPass);

        // If there is no active program, shader compilation probably failed, and we can't render anything.
        if (this.activeProgram != null) {
            boolean useBlockFaceCulling = this.useBlockFaceCulling();

            GLDebug.pushGroup(770, renderPass.debugLabel());

            ChunkShaderInterface shader = this.activeProgram.getInterface();
            shader.setProjectionMatrix(matrices.projection());
            shader.setModelViewMatrix(matrices.modelView());

            var primitiveType = shader.getPrimitiveType();

            Iterator<ChunkRenderList> iterator = renderLists.iterator(renderPass.isReverseOrder());

            this.currentRenderPass = renderPass;

            boolean pulled = renderPass.vertexFetchMode() == VertexFetchMode.PULLED;

            this.bindSkyTexture();

            int previousActiveTexture = 0;

            if (pulled) {
                this.currentVertexFormat = PLACEHOLDER_ATTRIBUTE_FORMAT;
                previousActiveTexture = this.glState.activateTextureUnit(GL13.GL_TEXTURE0 + VERTEX_DATA_TEXTURE_UNIT);
            } else {
                this.currentVertexFormat = ChunkVertexLayout.requireAttributes(renderPass.vertexType().getLayout());
            }

            this.configureShaderInterface(shader);

            if (pulled) {
                shader.setTextureSlot(ChunkShaderTextureSlot.VERTEX_DATA, VERTEX_DATA_TEXTURE_UNIT);
            }

            long timestamp = System.nanoTime();

            useBlockFaceCulling = useBlockFaceCulling && !renderPass.isSorted();
            var cacheParams = new SectionRenderDataStorage.BatchCacheParams(useBlockFaceCulling, this.getRenderView());

            // Velox: regions switch straight from one vertex array to the next; vertex array 0 is bound once, after
            // the loop, instead of after every region. If a draw throws, the device unbinds it when leaving managed code.
            boolean keepVertexArrayBound = VeloxTerrainTuning.KEEP_VAO_BOUND;

            if (keepVertexArrayBound) {
                commandList.setKeepVertexArrayBound(true);
            }

            // Velox: page multidraw. Unsorted passes draw each page once; other passes draw per region as below, with
            // the slot table zeroed (their offset comes from u_RegionOffset as upstream).
            boolean pageSlots = org.taumc.velox.terrain.page.VeloxPages.usesSlots(renderPass);
            boolean pagePath = pageSlots && !pulled && !renderPass.isSorted();

            if (pageSlots) {
                this.clearVeloxRegionOffsets(shader);
            }

            if (pagePath) {
                this.veloxPageEntries.clear();
            }

            // Velox: GPU culling. Unsorted regions with culling data are queued, culled together, then drawn.
            boolean gpuCull = this.veloxCuller != null && !renderPass.isSorted() && !pagePath && this.getRenderView() == DEFAULT_VIEW;
            this.veloxCulledDraws.clear();
            beginStable(matrices, camera, renderPass, !gpuCull && !pageSlots && !pulled && this.getRenderView() == DEFAULT_VIEW);

            // The capacity high-water mark is local to this pass and this command list.
            // Sorted passes own their indices. Keep u16 and u32 pools independent.
            SharedQuadIndexBuffer.Handle wide = null, narrow = null;
            int wideLimit = -1, narrowLimit = -1;
            while (iterator.hasNext()) {
                ChunkRenderList renderList = iterator.next();

                var region = renderList.getRegion();
                var storage = region.getStorage(renderPass);

                if (storage == null) {
                    continue;
                }

                if (pagePath && this.collectPageEntry(commandList, region, storage, renderList, occlusionCamera, renderPass,
                        useBlockFaceCulling, cacheParams, camera)) {
                    continue;
                }

                var cached = this.getRegionBatch(commandList, region, storage, renderList, occlusionCamera, renderPass,
                        useBlockFaceCulling, cacheParams);

                var batch = cached.getBatch();

                if (batch != null && !batch.isEmpty()) {
                    if (!renderPass.isSorted()) {
                        int needed = batch.getIndexBufferSize();
                        if (batch.veloxShortIndices()) {
                            if (needed > narrowLimit) {
                                if (narrow == null) narrow = getShortIndexBuffer(renderPassConfiguration.getPrimitiveTypeForPass(renderPass), commandList);
                                narrow.ensureCapacity(commandList, needed);
                                narrowLimit = needed;
                            }
                        } else if (needed > wideLimit) {
                            if (wide == null) wide = getSharedIndexBuffer(renderPassConfiguration.getPrimitiveTypeForPass(renderPass), commandList);
                            wide.ensureCapacity(commandList, needed);
                            wideLimit = needed;
                        }
                    }

                    if (gpuCull && batch instanceof org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch indirect
                            && indirect.veloxHasCullingData()) {
                        this.veloxCulledDraws.add(new CulledDraw(region, indirect, cached.getTessellation()));
                        continue;
                    }

                    if (pulled) {
                        region.getResources().bindVertexDataTexture(this.device.getDeviceFunctions());
                    }

                    setModelMatrixUniforms(shader, region, camera);
                    shader.setSectionFadeProgress(timestamp, region.getSectionLoadTimes(), region.getNewestSectionLoadTime());
                    if (!drawStable(commandList, batch, cached.getTessellation(), primitiveType)) {
                        batch.execute(commandList, cached.getTessellation(), primitiveType);
                    }
                }
            }

            if (pagePath) {
                this.drawPages(commandList, shader, renderPass, primitiveType);
            }

            // Velox: the depth pyramid is built after the solid pass, for the next passes, the next frame and CPU Hi-Z.
            boolean buildPyramid = this.veloxPyramid != null && this.getRenderView() == DEFAULT_VIEW && "solid".equals(renderPass.name());

            if (!this.veloxCulledDraws.isEmpty() || buildPyramid) {
                this.drawCulled(matrices, commandList, shader, primitiveType, pulled, camera, timestamp, buildPyramid);
            }

            if (keepVertexArrayBound) {
                commandList.setKeepVertexArrayBound(false);
            }

            if (pulled) {
                this.glState.activateTextureUnit(previousActiveTexture);
            }

            this.currentVertexFormat = null;
            this.currentRenderPass = null;

            GLDebug.popGroup();
        }

        this.end(renderPass);
    }

    /** Velox: the latest load time among the regions in view. Regions without one hold 0, which counts as long ago. */
    private static long newestSection(ChunkRenderListIterable renderLists) {
        long now = System.nanoTime(), age = Long.MAX_VALUE;

        for (Iterator<ChunkRenderList> lists = renderLists.iterator(); lists.hasNext(); ) {
            long loaded = lists.next().getRegion().getNewestSectionLoadTime();

            if (loaded != 0) {
                age = Math.min(age, now - loaded);
            }
        }

        return age == Long.MAX_VALUE ? now - (1L << 60) : now - age;
    }

    /** Velox: whether any region has something to draw in this pass. Stops at the first that does. */
    private boolean collectDraws(CommandList commandList, ChunkRenderListIterable renderLists, TerrainRenderPass renderPass,
                                 CameraTransform occlusionCamera) {
        if (this.veloxPyramid != null || org.taumc.velox.terrain.page.VeloxPages.usesSlots(renderPass)) {
            return true;
        }

        boolean useBlockFaceCulling = this.useBlockFaceCulling() && !renderPass.isSorted();
        var cacheParams = new SectionRenderDataStorage.BatchCacheParams(useBlockFaceCulling, this.getRenderView());
        this.currentRenderPass = renderPass;
        this.currentVertexFormat = renderPass.vertexFetchMode() == VertexFetchMode.PULLED ? PLACEHOLDER_ATTRIBUTE_FORMAT
                : ChunkVertexLayout.requireAttributes(renderPass.vertexType().getLayout());

        try {
            Iterator<ChunkRenderList> iterator = renderLists.iterator(renderPass.isReverseOrder());

            while (iterator.hasNext()) {
                ChunkRenderList renderList = iterator.next();
                var region = renderList.getRegion();
                var storage = region.getStorage(renderPass);

                if (storage != null) {
                    var batch = this.getRegionBatch(commandList, region, storage, renderList, occlusionCamera, renderPass,
                            useBlockFaceCulling, cacheParams).getBatch();

                    if (batch != null && !batch.isEmpty()) {
                        return true;
                    }
                }
            }

            return false;
        } finally {
            this.currentRenderPass = null;
            this.currentVertexFormat = null;
        }
    }

    /**
     * Velox: GPU-driven culling in two phases. Phase 1 culls the queued regions against the pyramid from the last
     * time it was built (last frame's, for the solid pass; this frame's, for later passes) and draws what passes. After
     * the solid pass the pyramid is rebuilt; phase 2 then draws what phase 1 dropped but the new pyramid shows. When
     * the pyramid is missing or the camera has moved too far from it, everything is drawn in phase 1 unculled.
     */
    private void drawCulled(ChunkRenderMatrices matrices, CommandList commandList, ChunkShaderInterface shader,
                            GlPrimitiveType primitiveType, boolean pulled, CameraTransform camera, long timestamp,
                            boolean buildPyramid) {
        var pyramid = this.veloxPyramid;
        var culler = this.veloxCuller;
        var draws = this.veloxCulledDraws;

        double moved = pyramid != null ? pyramid.distanceFrom(camera) : Double.POSITIVE_INFINITY;
        boolean culled = !draws.isEmpty() && culler != null && pyramid.isValid() && moved <= VeloxTerrainTuning.HIZ_MAX_MOVE_BLOCKS;

        if (culled) {
            this.cullAll(culler, pyramid, org.taumc.velox.terrain.hiz.GpuCuller.PHASE_ONE, (float) moved);
        }

        for (CulledDraw draw : draws) {
            this.prepareRegionDraw(shader, draw.region(), pulled, camera, timestamp);

            if (culled) {
                draw.batch().executeFrom(commandList, draw.tessellation(), primitiveType,
                        draw.batch().veloxCulledBuffer(org.taumc.velox.terrain.hiz.GpuCuller.PHASE_ONE));
            } else {
                draw.batch().execute(commandList, draw.tessellation(), primitiveType);
            }
        }

        if (buildPyramid && pyramid.build(matrices, camera) && culled) {
            this.cullAll(culler, pyramid, org.taumc.velox.terrain.hiz.GpuCuller.PHASE_TWO, 0.0f);

            for (CulledDraw draw : draws) {
                this.prepareRegionDraw(shader, draw.region(), pulled, camera, timestamp);
                draw.batch().executeFrom(commandList, draw.tessellation(), primitiveType,
                        draw.batch().veloxCulledBuffer(org.taumc.velox.terrain.hiz.GpuCuller.PHASE_TWO));
            }
        }

        draws.clear();
    }

    private void cullAll(org.taumc.velox.terrain.hiz.GpuCuller culler, org.taumc.velox.terrain.hiz.GpuDepthPyramid pyramid,
                         int phase, float grow) {
        culler.begin(pyramid, phase, grow);

        try {
            for (CulledDraw draw : this.veloxCulledDraws) {
                culler.dispatch(draw.batch(), draw.region(), pyramid, phase);
            }
        } finally {
            culler.end();
        }
    }

    private void prepareRegionDraw(ChunkShaderInterface shader, RenderRegion region, boolean pulled, CameraTransform camera,
                                   long timestamp) {
        if (pulled) {
            region.getResources().bindVertexDataTexture(this.device.getDeviceFunctions());
        }

        setModelMatrixUniforms(shader, region, camera);
        shader.setSectionFadeProgress(timestamp, region.getSectionLoadTimes(), region.getNewestSectionLoadTime());
    }

    // Velox: page multidraw state, reused across frames
    private record PageEntry(org.taumc.velox.terrain.page.VeloxPageArena.Page page, int slot,
                             org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch batch,
                             float x, float y, float z) {}

    private static final class PageDraw {
        org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch batch;
        float[] offsets;
        int commands;
    }

    private final java.util.ArrayList<PageEntry> veloxPageEntries = new java.util.ArrayList<>();
    private final java.util.Map<org.taumc.velox.terrain.page.VeloxPageArena.Page, PageDraw> veloxPageDraws = new java.util.IdentityHashMap<>();
    private float[] veloxZeroOffsets;

    private void clearVeloxRegionOffsets(ChunkShaderInterface shader) {
        int count = 1 << org.taumc.velox.terrain.page.VeloxPages.activeSlotBits();

        if (this.veloxZeroOffsets == null || this.veloxZeroOffsets.length != count * 3) {
            this.veloxZeroOffsets = new float[count * 3];
        }

        shader.setVeloxRegionOffsets(this.veloxZeroOffsets, count);
    }

    /**
     * Velox: queues one region's batch for its page's draw. {@return false if the region can't go through the page
     * path (not paged, or not a direct batch), so the caller draws it per region}
     */
    private boolean collectPageEntry(CommandList commandList, RenderRegion region, SectionRenderDataStorage storage,
                                     ChunkRenderList renderList, CameraTransform occlusionCamera, TerrainRenderPass renderPass,
                                     boolean useBlockFaceCulling, SectionRenderDataStorage.BatchCacheParams cacheParams,
                                     CameraTransform camera) {
        var resources = region.getResources();

        if (resources == null) {
            return false;
        }

        var arena = resources.getGeometryArena();
        var page = arena.getPage();
        int slot = arena.getPageSlot();

        if (page == null || slot < 0) {
            return false;
        }

        var cached = this.getRegionBatch(commandList, region, storage, renderList, occlusionCamera, renderPass,
                useBlockFaceCulling, cacheParams);
        var batch = cached.getBatch();

        if (batch == null || batch.isEmpty()) {
            return true;
        }

        if (!(batch instanceof org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch direct)) {
            return false;
        }

        this.veloxPageEntries.add(new PageEntry(page, slot, direct,
                getCameraTranslation(region.getOriginX(), camera.intX, camera.fracX),
                getCameraTranslation(region.getOriginY(), camera.intY, camera.fracY),
                getCameraTranslation(region.getOriginZ(), camera.intZ, camera.fracZ)));

        return true;
    }

    /** Velox: one multidraw per page for the queued regions. */
    private void drawPages(CommandList commandList, ChunkShaderInterface shader, TerrainRenderPass renderPass,
                           org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType primitiveType) {
        if (this.veloxPageEntries.isEmpty()) {
            return;
        }

        int slotCount = 1 << org.taumc.velox.terrain.page.VeloxPages.activeSlotBits();

        for (PageDraw draw : this.veloxPageDraws.values()) {
            draw.commands = 0;
        }

        // Size each page's batch, then fill it
        for (PageEntry entry : this.veloxPageEntries) {
            this.veloxPageDraws.computeIfAbsent(entry.page(), p -> new PageDraw()).commands += entry.batch().size();
        }

        for (var e : this.veloxPageDraws.entrySet()) {
            PageDraw draw = e.getValue();

            if (draw.commands > 0 && (draw.batch == null || draw.batch.capacity() <= draw.commands)) {
                if (draw.batch != null) {
                    draw.batch.delete(commandList);
                }

                draw.batch = new org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch(Math.max(256, draw.commands * 2));
            }

            if (draw.batch != null) {
                draw.batch.clear();
            }

            if (draw.offsets == null || draw.offsets.length != slotCount * 3) {
                draw.offsets = new float[slotCount * 3];
            }
        }

        for (PageEntry entry : this.veloxPageEntries) {
            PageDraw draw = this.veloxPageDraws.get(entry.page());
            draw.batch.appendAll(entry.batch());

            int base = entry.slot() * 3;
            draw.offsets[base] = entry.x();
            draw.offsets[base + 1] = entry.y();
            draw.offsets[base + 2] = entry.z();
        }

        this.veloxPageEntries.clear();

        // The page draws take every offset from the slot table
        shader.setRegionOffset(0.0f, 0.0f, 0.0f);

        var indexBuffer = this.getSharedIndexBuffer(this.renderPassConfiguration.getPrimitiveTypeForPass(renderPass), commandList);

        for (var e : this.veloxPageDraws.entrySet()) {
            PageDraw draw = e.getValue();

            if (draw.commands == 0 || draw.batch == null || draw.batch.isEmpty()) {
                continue;
            }

            indexBuffer.ensureCapacity(commandList, draw.batch.getIndexBufferSize());
            shader.setVeloxRegionOffsets(draw.offsets, slotCount);
            draw.batch.execute(commandList, this.getPageTessellation(commandList, e.getKey(), renderPass), primitiveType);
        }

        // Leave the table zeroed for any per-region draw that follows in this program
        this.clearVeloxRegionOffsets(shader);

        // Forget pages that were freed
        this.veloxPageDraws.entrySet().removeIf(e -> {
            if (e.getKey().isDeleted()) {
                if (e.getValue().batch != null) {
                    e.getValue().batch.delete(commandList);
                }
                return true;
            }
            return false;
        });
    }

    private GlTessellation getPageTessellation(CommandList commandList, org.taumc.velox.terrain.page.VeloxPageArena.Page page,
                                               TerrainRenderPass pass) {
        var key = pass.tessellationKey();
        var tessellation = page.getTessellation(key);

        if (tessellation == null) {
            var bindings = new TessellationBinding[] {
                    TessellationBinding.forVertexBuffer(page.buffer(), this.currentVertexFormat),
                    TessellationBinding.forElementBuffer(this.getSharedIndexBuffer(this.renderPassConfiguration.getPrimitiveTypeForPass(pass), commandList).getBufferObject())
            };
            var created = new GlVertexArrayTessellation(new GlVertexArray(), bindings);
            created.init(commandList);
            page.putTessellation(commandList, key, created);
            tessellation = created;
        }

        return tessellation;
    }

    /**
     * Velox: advances precompiling ({@code velox.precompileShaders}) and gives each newly precompiled program one
     * invisible draw ({@code velox.shaderWarmup}). Does nothing with both off.
     */
    private void veloxStartup(CommandList commandList) {
        this.veloxStartupTick();

        ChunkShaderOptions options;

        while ((options = this.veloxWarmupQueue.poll()) != null) {
            var program = this.veloxCachedProgram(options);
            var pass = options.pass();

            if (program == null || pass.vertexFetchMode() == VertexFetchMode.PULLED) {
                VeloxShaderStartup.countWarmup(false); // pulled passes need the region's vertex texture
                continue;
            }

            var primitiveType = this.renderPassConfiguration.getPrimitiveTypeForPass(pass);
            var indexBuffer = this.getSharedIndexBuffer(primitiveType, commandList);
            indexBuffer.ensureCapacity(commandList, primitiveType.getIndexBufferElementsPerPrimitive());

            VeloxShaderStartup.countWarmup(TerrainWarmup.draw(commandList, program, pass,
                    ChunkVertexLayout.requireAttributes(pass.vertexType().getLayout()), indexBuffer.getBufferObject(),
                    primitiveType, this::configureShaderInterface));
        }
    }

    private CachedBatch getRegionBatch(CommandList commandList,
                                       RenderRegion region,
                                       SectionRenderDataStorage storage,
                                       ChunkRenderList renderList,
                                       CameraTransform occlusionCamera,
                                       TerrainRenderPass renderPass,
                                       boolean useBlockFaceCulling,
                                       SectionRenderDataStorage.BatchCacheParams cacheParams) {
        var cached = storage.getCachedMultiDrawBatch(commandList, cacheParams);

        if (cached == null || !cached.isValidFor(renderList.getSectionsWithGeometry(), renderList.getSectionsWithGeometryCount(),
                occlusionCamera.intX, occlusionCamera.intY, occlusionCamera.intZ)) {
            cached = this.batchAssembler.createCachedBatch(region, storage, renderList, occlusionCamera, renderPass,
                    useBlockFaceCulling, commandList, this.tessellationProvider);

            storage.storeCachedMultiDrawBatch(commandList, cacheParams, cached);
        }

        return cached;
    }

    private void bindSkyTexture() {
        int skyTexture = this.environment.fogService().getSkyTexture();

        if (skyTexture != 0) {
            this.glState.bindTexture(SKY_TEXTURE_UNIT, GL11.GL_TEXTURE_2D, skyTexture);
        }
    }

    private static void setModelMatrixUniforms(ChunkShaderInterface shader, RenderRegion region, CameraTransform camera) {
        float x = getCameraTranslation(region.getOriginX(), camera.intX, camera.fracX);
        float y = getCameraTranslation(region.getOriginY(), camera.intY, camera.fracY);
        float z = getCameraTranslation(region.getOriginZ(), camera.intZ, camera.fracZ);

        shader.setRegionOffset(x, y, z);
    }

    private static float getCameraTranslation(int chunkBlockPos, int cameraBlockPos, float cameraPos) {
        return (chunkBlockPos - cameraBlockPos) - cameraPos;
    }

    private GlTessellation prepareTessellation(CommandList commandList, RenderRegion region, TerrainRenderPass pass, boolean shortIndices) {
        var resources = region.getResources();
        Object key = shortIndices ? new org.taumc.velox.terrain.index.ShortIndices.Key(pass.tessellationKey()) : pass.tessellationKey();

        var tessellation = resources.getTessellation(key);

        if (tessellation == null) {
            tessellation = shortIndices ? this.createShortIndexTessellation(commandList, resources, pass) : this.createRegionTessellation(commandList, resources);
            resources.updateTessellation(commandList, key, tessellation);
        }

        return tessellation;
    }

    /** Velox: a region tessellation bound to the 16-bit shared index buffer ({@code -Dvelox.u16Indices}). */
    private GlTessellation createShortIndexTessellation(CommandList commandList, RenderRegion.DeviceResources resources, TerrainRenderPass pass) {
        var bindings = new TessellationBinding[] {
                TessellationBinding.forVertexBuffer(resources.getVertexBuffer(), this.currentVertexFormat),
                TessellationBinding.forElementBuffer(this.getShortIndexBuffer(this.renderPassConfiguration.getPrimitiveTypeForPass(pass), commandList).getBufferObject())
        };
        GlVertexArrayTessellation tessellation = new GlVertexArrayTessellation(new GlVertexArray(), bindings);
        tessellation.init(commandList);

        return tessellation;
    }

    protected TessellationBinding[] makeTessellationBindingArray(CommandList commandList, RenderRegion.DeviceResources resources) {
        return new TessellationBinding[] {
                TessellationBinding.forVertexBuffer(resources.getVertexBuffer(), this.currentVertexFormat),
                TessellationBinding.forElementBuffer(this.currentRenderPass.isSorted() ? resources.getIndexBuffer() : this.getSharedIndexBuffer(this.renderPassConfiguration.getPrimitiveTypeForPass(this.currentRenderPass), commandList).getBufferObject())
        };
    }

    protected GlTessellation createRegionTessellation(CommandList commandList, RenderRegion.DeviceResources resources) {
        var bindings = makeTessellationBindingArray(commandList, resources);
        GlVertexArrayTessellation tessellation = new GlVertexArrayTessellation(new GlVertexArray(), bindings);
        tessellation.init(commandList);

        return tessellation;
    }

    @Override
    public void delete(CommandList commandList) {
        super.delete(commandList);

        this.sharedIndexBuffers.values().forEach(buffer -> buffer.release(commandList));
        this.sharedIndexBuffers.clear();

        this.veloxShortIndexBuffers.values().forEach(buffer -> buffer.release(commandList));
        this.veloxShortIndexBuffers.clear();

        for (PageDraw draw : this.veloxPageDraws.values()) {
            if (draw.batch != null) {
                draw.batch.delete(commandList);
            }
        }

        this.veloxPageDraws.clear();

        if (this.veloxCuller != null) {
            this.veloxCuller.delete();
        }

        if (this.veloxPyramid != null) {
            this.veloxPyramid.delete();
        }
    }
}
