// Modified by Velox (a fork of Celeritas), 2026-12-17: skips terrain layers with no passes; drives the GL read-back caches and the allocation meter; optional compact vertex format.
package org.taumc.celeritas.impl.render.terrain;

import lombok.Getter;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.taumc.celeritas.impl.render.terrain.fog.GLStateManagerFogService;
import org.taumc.celeritas.impl.extensions.RenderGlobalExtension;
import org.taumc.celeritas.impl.render.terrain.matrix.PrimitiveChunkMatrixGetter;
import org.taumc.celeritas.mixin.core.MinecraftAccessor;
import org.taumc.velox.ornithe.HiddenThings;
import org.taumc.velox.ornithe.VeloxFrameStats;
import org.taumc.velox.ornithe.VeloxGlReadback;

import java.util.*;

/**
 * Provides an extension to vanilla's world renderer.
 */
public class CeleritasWorldRenderer extends SimpleWorldRenderer<World, PrimitiveRenderSectionManager, Object, BlockEntity, Float> {
    @Getter
    private SpriteTransparencyTracker transparencyTracker;

    /**
     * @return The CeleritasWorldRenderer based on the current dimension
     */
    public static CeleritasWorldRenderer instance() {
        var instance = instanceNullable();

        if (instance == null) {
            throw new IllegalStateException("No renderer attached to active world");
        }

        return instance;
    }

    /**
     * @return The CeleritasWorldRenderer based on the current dimension, or null if none is attached
     */
    public static CeleritasWorldRenderer instanceNullable() {
        var world = MinecraftAccessor.celeritas$getInstance().worldRenderer;

        if (world instanceof RenderGlobalExtension extension) {
            return extension.sodium$getWorldRenderer();
        }

        return null;
    }

    @Override
    protected void loadWorld(World world) {
        this.transparencyTracker = new SpriteTransparencyTracker();
        super.loadWorld(world);
    }

    public static CameraState captureCameraState(double ticks) {
        //? if <1.8 {
        Entity viewEntity = MinecraftAccessor.celeritas$getInstance().camera;
        //?} else
        //Entity viewEntity = MinecraftAccessor.celeritas$getInstance().getCamera();

        Objects.requireNonNull(viewEntity, "Client must have view entity");

        double x = viewEntity.prevTickX + (viewEntity.x - viewEntity.prevTickX) * ticks;
        double y = viewEntity.prevTickY + (viewEntity.y - viewEntity.prevTickY) * ticks + (double) viewEntity.getEyeHeight();
        double z = viewEntity.prevTickZ + (viewEntity.z - viewEntity.prevTickZ) * ticks;

        float pitch = viewEntity.pitch;
        float yaw = viewEntity.yaw;
        float fogDistance = GLStateManagerFogService.INSTANCE.getFogCutoff();

        return new CameraState(x, y, z, pitch, yaw, fogDistance);
    }

    @Override
    public int getEffectiveRenderDistance() {
        //? if <1.7 {
        int viewDist = MinecraftAccessor.celeritas$getInstance().options.viewDistance;
        if (viewDist > 4) {
            System.err.println("View distance cannot be zero, resetting");
            MinecraftAccessor.celeritas$getInstance().options.viewDistance = viewDist = 0;
        }
        return 16 >> viewDist;
        //?} else
        //return MinecraftAccessor.celeritas$getInstance().options.viewDistance;
    }

    @Override
    public int getMinimumBuildHeight() {
        return 0;
    }

    @Override
    public int getMaximumBuildHeight() {
        //? if >=1.2 {
        return this.world.getHeight();
        //?} else
        //return 128;
    }

    @Override
    public String getChunksDebugString() {
        return super.getChunksDebugString() + "S: " + this.renderSectionManager.getSectionsWithSkyLight().size();
    }

    /**
     * Velox: starts a frame for the GL read-back caches. Vanilla computed its frustum just before this (the
     * matrices it read are captured there), and the frame's terrain layers follow.
     */
    @Override
    public void setupTerrain(Viewport viewport, CameraState cameraState, int frame, boolean spectator, boolean updateChunksImmediately) {
        VeloxGlReadback.beginFrame();
        VeloxFrameStats.beginFrame();
        super.setupTerrain(viewport, cameraState, frame, spectator, updateChunksImmediately);
    }

    /**
     * Velox: returns before the matrices are read back from GL when the layer maps to no terrain pass. On 1.8.9 the
     * CUTOUT_MIPPED and CUTOUT layers are drawn by the SOLID layer's passes, so this saves two matrix read-backs and
     * their allocations for each of those two layers, every frame. The superclass draws nothing for such a layer.
     */
    public boolean hasVisibleLayer(Object layer) {
        var passes = this.renderSectionManager.getRenderPassConfiguration().vanillaRenderStages().get(layer);
        if (passes == null || passes.isEmpty()) return false;
        var visible = this.renderSectionManager.getRenderLists();
        for (var pass : passes) {
            if (visible.hasPass(pass)) return true;
        }
        return false;
    }

    @Override
    public void drawChunkLayer(Object renderLayer, double x, double y, double z) {
        var passes = this.renderSectionManager.getRenderPassConfiguration().vanillaRenderStages().get(renderLayer);

        if (passes == null || passes.isEmpty()) {
            return;
        }

        // Velox: fog values read back from GL are remembered until the layer's passes are done (nothing else runs
        // in between, and the chunk renderer never changes fixed-function fog)
        VeloxGlReadback.FOG.beginLayer();

        try {
            super.drawChunkLayer(renderLayer, x, y, z);
        } finally {
            VeloxGlReadback.FOG.endLayer();
        }
    }

    @Override
    protected ChunkRenderMatrices createChunkRenderMatrices() {
        return PrimitiveChunkMatrixGetter.getMatrices();
    }

    @Override
    protected PrimitiveRenderSectionManager createRenderSectionManager(CommandList commandList) {
        return PrimitiveRenderSectionManager.create(org.taumc.velox.terrain.TerrainVertexFormatChoice.forLegacyFrontEnd(), this.world, this.renderDistance, commandList);
    }

    @Override
    protected boolean isBlockEntityListHidden(org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData<?, BlockEntity> data) {
        if (!HiddenThings.enabled()) return false;
        if (data.globalBounds == null) data.globalBounds = HiddenThings.scan(data.globalBlockEntities);
        return HiddenThings.list(this, data.globalBounds);
    }

    @Override
    protected void renderBlockEntityList(List<BlockEntity> list, boolean global, Float partialTicksBoxed) {
        float partialTicks = partialTicksBoxed;
        if (org.taumc.velox.blockentity.BlockEntityLists.draw(list)) return;
        for (int i = 0, size = list.size(); i < size; i++) {
            var blockEntity = list.get(i);
            //? if >=1.8 {
            /*// Velox: the dispatcher's own distance check, before everything else that happens for each of them
            var dispatcher = BlockEntityRenderDispatcher.INSTANCE;
            if (blockEntity.squaredDistanceTo(dispatcher.cameraX, dispatcher.cameraY, dispatcher.cameraZ) >= blockEntity.getSquaredViewDistance()) continue;
            *///?}
            try {
                BlockEntityRenderDispatcher.INSTANCE.render(blockEntity, partialTicks /*? if >=1.8 {*//*, -1 *//*?}*/);
            } catch(RuntimeException e) {
                if(blockEntity.isRemoved()) {
                    System.err.println("Suppressing crash from invalid tile entity");
                } else {
                    throw e;
                }
            }
        }
    }
}
