// Modified by Velox (a fork of Celeritas), 2026-12-17: optional raster occlusion (velox.rasterOcclusion).
package org.taumc.celeritas.impl.render.terrain;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.embeddedt.embeddium.impl.gl.state.GlStateService;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.*;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderTextureSlot;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.util.position.SectionPos;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.impl.render.terrain.fog.GLStateManagerFogService;
import org.taumc.celeritas.impl.render.terrain.compile.PrimitiveBuiltRenderSectionData;
import org.taumc.celeritas.impl.render.terrain.compile.PrimitiveChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.compile.task.ChunkBuilderMeshingTask;
import org.taumc.celeritas.impl.world.cloned.ChunkRenderContext;

import java.util.Collection;

public class PrimitiveRenderSectionManager extends RenderSectionManager {
    private final World world;
    private final ReferenceOpenHashSet<RenderSection> sectionsWithSkyLight = new ReferenceOpenHashSet<>();

    public PrimitiveRenderSectionManager(RenderPassConfiguration<?> configuration, World world, int renderDistance, CommandList commandList, int minSection, int maxSection, int requestedThreads) {
        super(configuration, () -> new PrimitiveChunkBuildContext(world, configuration), ChunkRenderer::new, renderDistance, commandList, minSection, maxSection, requestedThreads);
        this.world = world;
    }

    public static PrimitiveRenderSectionManager create(ChunkVertexType vertexType, World world, int renderDistance, CommandList commandList) {
        // TODO support thread option
        //? if >=1.7 <1.8 {
        /*int idealThreadCount = org.taumc.velox.ornithe.BlockThreads.enabled() ? 0 : -1;
        *///?} else if <1.8 {
        int idealThreadCount = -1;
        //?} else
        //int idealThreadCount = 0;
        //? if <1.2 {
        //int maxSection = 8;
        //?} else
        int maxSection = world.getHeight() / 16;
        return new PrimitiveRenderSectionManager(PrimitiveRenderPassConfigurationBuilder.build(vertexType), world, renderDistance, commandList,
                0, maxSection,
                idealThreadCount);
    }

    @Override
    protected AsyncOcclusionMode getAsyncOcclusionMode() {
        return AsyncOcclusionMode.EVERYTHING;
    }

    @Override
    protected boolean shouldRespectUpdateTaskQueueSizeLimit() {
        return true;
    }

    @Override
    protected boolean useRasterOcclusionCulling() {
        // Velox: off unless -Dvelox.rasterOcclusion=true. Called from the superclass constructor, so it must not
        // read instance fields.
        return org.taumc.velox.VeloxTerrainTuning.RASTER_OCCLUSION;
    }

    @Override
    public FogService getFogService() {
        return GLStateManagerFogService.INSTANCE;
    }

    @Override
    protected boolean useFogOcclusion() {
        return true;
    }

    @Override
    protected boolean shouldUseOcclusionCulling(Viewport positionedViewport, boolean spectator) {
        final boolean useOcclusionCulling;
        var camBlockPos = positionedViewport.getBlockCoord();

        //? if <1.8 {
        var block = this.world.getBlock(camBlockPos.x(), camBlockPos.y(), camBlockPos.z());
        //?} else
        //var block = this.world.getBlockState(new net.minecraft.util.math.BlockPos(camBlockPos.x(), camBlockPos.y(), camBlockPos.z())).getBlock();

        //? if >=1.7 {
        //boolean opaque = block.isOpaqueCube();
        //?} else
        boolean opaque = Block.IS_OPAQUE[block];

        useOcclusionCulling = !spectator || !opaque;

        return useOcclusionCulling;
    }

    @Override
    protected boolean isSectionVisuallyEmpty(int x, int y, int z) {
        var chunk = this.world.getChunkAt(x, z);
        //? if >=1.7 {
        // Velox: air needs no build. A block placed later marks the section dirty, which asks again.
        if (!chunk.isEmpty()) {
            var sections = chunk.getSections();
            return y >= 0 && y < sections.length && (sections[y] == null || sections[y].isEmpty());
        }
        //?}
        return chunk.isEmpty();
    }

    //? if >=1.8 {
    /*private void populateTileEntities(WorldChunk chunk, int sectionY) {
        if (chunk.isEmpty()) {
            return;
        }
        var sections = chunk.getSections();
        if (sectionY < 0 || sectionY >= sections.length) {
            return;
        }

        var section = sections[sectionY];

        if (section == null || section.isEmpty()) {
            return;
        }

        int sectionBlockY = sectionY * 16;
        int chunkBlockX = chunk.chunkX * 16;
        int chunkBlockZ = chunk.chunkZ * 16;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    var block = section.getBlock(x, y, z);
                    if (block.hasBlockEntity()) {
                        var pos = new BlockPos(chunkBlockX + x, sectionBlockY + y, chunkBlockZ + z);
                        chunk.getBlockEntity(pos, WorldChunk.BlockEntityCreationType.IMMEDIATE);
                    }
                }
            }
        }
    }
    *///?}

    @Override
    protected @Nullable ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection render, int buildId) {
        if (isSectionVisuallyEmpty(render.getChunkX(), render.getChunkY(), render.getChunkZ())) {
            return null;
        }

        ChunkRenderContext context = new ChunkRenderContext(new SectionPos(render.getChunkX(), render.getChunkY(), render.getChunkZ()));

        // TODO: This is a workaround until we properly snapshot chunk sections as is done in 1.12
        //? if >=1.8
        //populateTileEntities(this.world.getChunkAt(render.getChunkX(), render.getChunkZ()), render.getChunkY());
        //? if >=1.7 <1.8 {
        /*if (org.taumc.velox.ornithe.BlockThreads.active) {
            org.taumc.velox.ornithe.BlockThreads.prepare(this.world.getChunkAt(render.getChunkX(), render.getChunkZ()), render.getChunkY());
        }
        *///?}

        return new ChunkBuilderMeshingTask(render, context, buildId, this.cameraPosition, this.useRasterOcclusionCulling());
    }

    @Override
    protected boolean allowImportantRebuilds() {
        return false;
    }

    @Override
    protected boolean updateSectionInfo(RenderSection render, @Nullable BuiltRenderSectionData info) {
        boolean changed = super.updateSectionInfo(render, info);

        if (changed) {
            if (!(info instanceof PrimitiveBuiltRenderSectionData data)) {
                this.sectionsWithSkyLight.remove(render);
            } else if (data.hasSkyLight) {
                this.sectionsWithSkyLight.add(render);
            }
        }

        return changed;
    }

    public Collection<RenderSection> getSectionsWithSkyLight() {
        return this.sectionsWithSkyLight;
    }

    private static class ChunkRenderer extends DefaultChunkRenderer {

        // The primitive backend has a single fog component. Publish a fresh
        // immutable key only on a transition so cached shader keys stay valid.
        private java.util.List<org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent.Factory<?>> fogKey;

        @Override
        protected java.util.List<org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent.Factory<?>> getShaderComponents() {
            var mode = this.environment.fogService().getFogMode();
            if (fogKey == null || fogKey.get(0) != mode) fogKey = java.util.List.of(mode);
            return fogKey;
        }

        private final StableSolids solids = new StableSolids();
        private boolean stablePass;
        private static final boolean STABLE = !"false".equalsIgnoreCase(System.getProperty("velox.stableSolids"));

        @Override
        protected void beginStable(ChunkRenderMatrices matrices, org.embeddedt.embeddium.impl.render.viewport.CameraTransform camera,
                                   org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass pass, boolean compatible) {
            stablePass = false;
            if (!STABLE || pass != PrimitiveRenderPassConfigurationBuilder.SOLID_PASS) return;
            //? if >=1.8 {
            /*net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            stablePass = compatible && mc.world != null && mc.screen == null
                    && mc.options.perspective == 0 && !mc.options.anaglyph && !mc.options.fboEnable
                    && mc.options.getCloudRenderMode() == 0 && mc.world.dimension.getId() == 0
                    && mc.gameRenderer.getShader() == null;
            solids.begin(matrices, camera, mc.width, mc.height, stablePass);
            *///?}
        }

        @Override
        protected boolean drawStable(CommandList list, org.embeddedt.embeddium.impl.gl.device.MultiDrawBatch batch,
                                     org.embeddedt.embeddium.impl.gl.tessellation.GlTessellation vao,
                                     org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType type) {
            return stablePass && solids.draw(list, batch, vao, type);
        }

        @Override
        public void delete(CommandList list) {
            solids.release(list);
            super.delete(list);
        }

        public ChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration) {
            super(device, renderPassConfiguration, GLStateManagerFogService.INSTANCE, GlStateService.UNCACHED);
        }

        @Override
        protected void configureShaderInterface(ChunkShaderInterface shader) {
            shader.setTextureSlot(ChunkShaderTextureSlot.BLOCK, 0);
            shader.setTextureSlot(ChunkShaderTextureSlot.LIGHT, 1);
        }
    }
}
