// Velox hybrid, 2026-12-20. Adapted from the Gore 1.8.9 Celeritas Gen 2 patch (LGPL-3.0).
// Modified by Velox (a fork of Celeritas), 2026-12-17: fills raster occluder boxes when raster occlusion is on; session mesh cache.
package org.taumc.celeritas.impl.render.terrain.compile.task;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceMap;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.world.WorldRegion;
import net.minecraft.world.chunk.WorldChunk;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionVisibilityBuilder;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.util.task.CancellationToken;
import org.joml.Vector3d;
import org.joml.Vector3i;
import org.lwjgl.opengl.GL11C;
import org.taumc.celeritas.impl.extensions.TessellatorExtension;
import org.taumc.celeritas.impl.render.terrain.compile.PrimitiveBuiltRenderSectionData;
import org.taumc.celeritas.impl.render.terrain.compile.PrimitiveChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.occlusion.ChunkOcclusionDataBuilder;
import org.taumc.celeritas.impl.render.util.Direction;
import org.taumc.celeritas.impl.world.cloned.ChunkRenderContext;
import org.taumc.celeritas.mixin.core.TessellatorAccessor;

import java.nio.IntBuffer;

public class ChunkBuilderMeshingTask extends ChunkBuilderTask<ChunkBuildOutput> {
    private final RenderSection render;
    private final int buildTime;
    private final Vector3d camera;
    private final ChunkRenderContext renderContext;
    // Velox: also record occluder boxes for the CPU raster occluder (-Dvelox.rasterOcclusion=true)
    private final boolean rasterOcclusion;

    public ChunkBuilderMeshingTask(RenderSection render, ChunkRenderContext context, int time, Vector3d camera) {
        this(render, context, time, camera, false);
    }

    public ChunkBuilderMeshingTask(RenderSection render, ChunkRenderContext context, int time, Vector3d camera, boolean rasterOcclusion) {
        this.render = render;
        this.buildTime = time;
        this.camera = camera;
        this.renderContext = context;
        this.rasterOcclusion = rasterOcclusion;
    }

    //? if >=1.7 <1.8 {
    /*// Velox: a worker reads the world while the game thread changes it. A section that fails is built again before that counts.
    @Override
    public ChunkBuildOutput execute(ChunkBuildContext context, CancellationToken cancellationToken) {
        for (int tries = 0; ; tries++) {
            try {
                return build(context, cancellationToken);
            } catch (RuntimeException e) {
                ((TessellatorExtension) ((PrimitiveChunkBuildContext) context).tesselator).celeritas$reset();
                if (tries == 3 || org.taumc.velox.ornithe.BlockThreads.here() == null) {
                    throw e;
                }
                org.apache.logging.log4j.LogManager.getLogger("Velox").warn("Building a chunk section again", e);
            }
        }
    }

    private ChunkBuildOutput build(ChunkBuildContext context, CancellationToken cancellationToken) {
    *///?} else {
    @Override
    public ChunkBuildOutput execute(ChunkBuildContext context, CancellationToken cancellationToken) {
    //?}
        PrimitiveChunkBuildContext buildContext = (PrimitiveChunkBuildContext)context;
        var renderData = new PrimitiveBuiltRenderSectionData();
        ChunkOcclusionDataBuilder occluder = new ChunkOcclusionDataBuilder();
        // Velox: vanilla's builder above still decides visibilityData (unchanged); this one only produces the raster
        // occluder's boxes, from the same opaque blocks, plus the bounds of everything renderable in the section.
        SectionVisibilityBuilder rasterOccluder = this.rasterOcclusion ? new SectionVisibilityBuilder() : null;

        ChunkBuildBuffers buffers = buildContext.buffers;
        buffers.init(renderData, this.render.getSectionIndex());

        int minX = this.render.getOriginX();
        int minY = this.render.getOriginY();
        int minZ = this.render.getOriginZ();

        int maxX = minX + 16;
        int maxY = minY + 16;
        int maxZ = minZ + 16;

        // Initialise with minX/minY/minZ so initial getBlockState crash context is correct

        var world = buildContext.world;

        // Velox: session mesh cache (-Dvelox.meshCacheMiB, off by default; 1.8.9 only, null elsewhere)
        var veloxCacheKey = org.taumc.velox.ornithe.VeloxMeshInputs.key(world, this.render);

        if (veloxCacheKey != null) {
            var hit = org.taumc.velox.terrain.meshcache.SessionMeshCache.lookup(veloxCacheKey);

            if (hit != null) {
                var cached = (org.taumc.velox.ornithe.VeloxMeshInputs.CachedData) hit.frontEndData();
                renderData.hasBlockGeometry = !hit.meshes().isEmpty();
                renderData.visibilityData = cached.visibilityData();
                renderData.occluderBoxes = cached.occluderBoxes() == null ? null : cached.occluderBoxes().clone();
                renderData.hasSkyLight = cached.hasSkyLight();
                return new ChunkBuildOutput(this.render, renderData, hit.meshes(), this.buildTime);
            }
        }

        var chunk = world.getChunkAt(this.render.getChunkX(), this.render.getChunkZ());
        var tesselator = buildContext.tesselator;

        //? if <1.8 {
        Vector3i blockPos = new Vector3i(minX, minY, minZ);
        var region = new WorldRegion(world, minX - 1, minY - 1, minZ - 1, maxX + 1, maxY + 1, maxZ + 1 /*? if >=1.7.10 {*//*, 1*//*?}*/);
        var renderBlocks = new net.minecraft.client.render.block.BlockRenderer(region);
        var extTesselator = (TessellatorExtension)tesselator;
        //? if >=1.7 {
        /*if (org.taumc.velox.ornithe.BlockThreads.active) {
            ((org.taumc.celeritas.impl.extensions.BlockRendererExtension) renderBlocks).velox$drawInto(tesselator);
        }
        *///?}
        //? if <1.7
        TessellatorAccessor.celeritas$setTriangleMode(false);
        WorldChunk.hasSkyLight = false;
        //?} else {
        /*var blockPos = new net.minecraft.util.math.BlockPos.Mutable(minX, minY, minZ);
        var region = new WorldRegion(world, new net.minecraft.util.math.BlockPos(minX, minY, minZ), new net.minecraft.util.math.BlockPos(maxX, maxY, maxZ), 1);
        var renderBlocks = net.minecraft.client.Minecraft.getInstance().getBlockRenderDispatcher();
        *///?}

        tesselator.offset(-this.render.getOriginX(), -this.render.getOriginY(), -this.render.getOriginZ());


        //? if >=1.7
        //boolean thinGrass = org.taumc.velox.ornithe.ThinGrass.active();
        //? if >=1.7
        //int clearGlass = org.taumc.velox.ornithe.ClearGlass.kinds();

        // Beta is insane and updates the matrix inside the tessellation logic
        try {
            for (int y = minY; y < maxY; y++) {
                if (cancellationToken.isCancelled()) {
                    return null;
                }

                for (int z = minZ; z < maxZ; z++) {
                    for (int x = minX; x < maxX; x++) {
                        blockPos.set(x, y, z);

                        //? if <1.7 {
                        var blockId = chunk.getBlockAt(x & 15, y, z & 15);

                        if (blockId == 0) {
                            continue;
                        }

                        Block block = Block.BY_ID[blockId];
                        //?} else if <1.8 {
                        /*Block block = chunk.getBlockAt(x & 15, y, z & 15);

                        if (block == net.minecraft.block.Blocks.AIR) {
                            continue;
                        }

                        if (thinGrass && (block == net.minecraft.block.Blocks.TALLGRASS && chunk.getBlockMetadataAt(x & 15, y, z & 15) != 0
                                || block == net.minecraft.block.Blocks.DOUBLE_PLANT && (net.minecraft.block.Blocks.DOUBLE_PLANT.getVariant(region, x, y, z) & 6) == 2)
                                && org.taumc.velox.ornithe.ThinGrass.leavesOut(x, z)) {
                            continue;
                        }

                        if (clearGlass != 0 && org.taumc.velox.ornithe.ClearGlass.leavesOut(clearGlass, block == net.minecraft.block.Blocks.GLASS,
                                block == net.minecraft.block.Blocks.GLASS_PANE, block == net.minecraft.block.Blocks.STAINED_GLASS,
                                block == net.minecraft.block.Blocks.STAINED_GLASS_PANE)) {
                            continue;
                        }
                        *///?} else {
                        /*var blockState = chunk.getBlockState(blockPos);
                        var block = blockState.getBlock();

                        if (block == net.minecraft.block.Blocks.AIR) {
                            continue;
                        }

                        if (thinGrass && (block == net.minecraft.block.Blocks.TALLGRASS && block.getMetadataFromState(blockState) != 0
                                || block == net.minecraft.block.Blocks.DOUBLE_PLANT && velox$isGrass(region, blockPos))
                                && org.taumc.velox.ornithe.ThinGrass.leavesOut(x, z)) {
                            continue;
                        }

                        if (clearGlass != 0 && org.taumc.velox.ornithe.ClearGlass.leavesOut(clearGlass, block == net.minecraft.block.Blocks.GLASS,
                                block == net.minecraft.block.Blocks.GLASS_PANE, block == net.minecraft.block.Blocks.STAINED_GLASS,
                                block == net.minecraft.block.Blocks.STAINED_GLASS_PANE)) {
                            continue;
                        }
                        *///?}

                        if (rasterOccluder != null) {
                            rasterOccluder.markRenderable(x, y, z);
                        }

                        //? if <1.2.5 {
                        //boolean hasBlockEntity = Block.HAS_BLOCK_ENTITY[blockId];
                        //?} else
                        boolean hasBlockEntity = block.hasBlockEntity();

                        if (hasBlockEntity) {
                            //? if >=1.7 <1.8 {
                            /*BlockEntity tileEntity = org.taumc.velox.ornithe.BlockThreads.here() != null
                                    ? org.taumc.velox.ornithe.BlockThreads.blockEntity(chunk, x & 15, y, z & 15) : chunk.getBlockEntity(x & 15, y, z & 15);
                            *///?} else if <1.8 {
                            BlockEntity tileEntity = chunk.getBlockEntity(x & 15, y, z & 15);
                            //?} else
                            //BlockEntity tileEntity = chunk.getBlockEntity(blockPos, WorldChunk.BlockEntityCreationType.CHECK);
                            if (BlockEntityRenderDispatcher.INSTANCE.getRenderer(tileEntity) != null) {
                                renderData.globalBlockEntities.add(tileEntity);
                            }
                        }

                        var pass = block.getRenderLayer();

                        //? if <1.8 {
                        tesselator.begin();
                        renderBlocks.render(block, x, y, z);
                        buildContext.copyRawBuffer(IntBuffer.wrap(extTesselator.celeritas$getRawBuffer()), extTesselator.celeritas$getVertexCount(), buffers, buffers.getRenderPassConfiguration().getMaterialForRenderType(pass));
                        extTesselator.celeritas$reset();
                        //?} else {
                        /*tesselator.begin(GL11C.GL_QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK);
                        renderBlocks.tessellate(blockState, blockPos, region, tesselator);
                        tesselator.end();
                        buildContext.copyBlockVertices(buffers, buffers.getRenderPassConfiguration().getMaterialForRenderType(pass));
                        tesselator.clear();
                        *///?}

                        //? if <1.7 {
                        boolean opaque = Block.IS_OPAQUE[blockId];
                        //?} else
                        //boolean opaque = block.isOpaqueCube();

                        if (opaque) {
                            //? if >=1.8 {
                            //occluder.markClosed(blockPos.getX(), blockPos.getY(), blockPos.getZ());
                            //?} else
                            occluder.markClosed(blockPos);

                            if (rasterOccluder != null) {
                                rasterOccluder.markOpaque(x, y, z);
                            }
                        }
                    }
                }
            }
        } finally {
            tesselator.offset(0, 0, 0);
            //? if <1.7
            TessellatorAccessor.celeritas$setTriangleMode(true);
        }


        Reference2ReferenceMap<TerrainRenderPass, BuiltSectionMeshParts> meshes = BuiltSectionMeshParts.groupFromBuildBuffers(buffers, (float) (camera.x - minX), (float) (camera.y - minY), (float) (camera.z - minZ));

        if (!meshes.isEmpty()) {
            renderData.hasBlockGeometry = true;
        }

        //? if <1.8
        renderData.hasSkyLight = WorldChunk.hasSkyLight;

        encodeVisibilityData(occluder, renderData);

        if (rasterOccluder != null) {
            renderData.occluderBoxes = rasterOccluder.computeOccluderBoxes();
        }

        // Velox: keep a copy for the session mesh cache, only if the inputs didn't change while meshing (the world is
        // read live from this worker) and the section has no block entities or sorted geometry
        if (veloxCacheKey != null && renderData.globalBlockEntities.isEmpty() && renderData.culledBlockEntities.isEmpty()
                && renderData.animatedSprites.isEmpty()
                && org.taumc.velox.terrain.meshcache.SessionMeshCache.isCacheable(meshes)
                && veloxCacheKey.equals(org.taumc.velox.ornithe.VeloxMeshInputs.key(world, this.render))) {
            org.taumc.velox.terrain.meshcache.SessionMeshCache.store(veloxCacheKey, meshes,
                    new org.taumc.velox.ornithe.VeloxMeshInputs.CachedData(renderData.visibilityData,
                            renderData.occluderBoxes == null ? null : renderData.occluderBoxes.clone(),
                            renderData.hasSkyLight));
        }

        return new ChunkBuildOutput(this.render, renderData, meshes, this.buildTime);
    }

    private static final Direction[] FACINGS = new Direction[GraphDirection.COUNT];

    static {
        FACINGS[GraphDirection.UP] = Direction.UP;
        FACINGS[GraphDirection.DOWN] = Direction.DOWN;
        FACINGS[GraphDirection.WEST] = Direction.WEST;
        FACINGS[GraphDirection.EAST] = Direction.EAST;
        FACINGS[GraphDirection.NORTH] = Direction.NORTH;
        FACINGS[GraphDirection.SOUTH] = Direction.SOUTH;
    }

    private static void encodeVisibilityData(ChunkOcclusionDataBuilder occluder, BuiltRenderSectionData renderData) {
        var data = occluder.build();
        renderData.visibilityData = VisibilityEncoding.encode((from, to) -> data.isVisibleThrough(FACINGS[from], FACINGS[to]));
    }


    //? if >=1.8 {
    /*private static boolean velox$isGrass(net.minecraft.world.WorldView region, net.minecraft.util.math.BlockPos pos) {
        var variant = net.minecraft.block.Blocks.DOUBLE_PLANT.getVariant(region, pos);
        return variant == net.minecraft.block.DoublePlantBlock.Variant.GRASS || variant == net.minecraft.block.DoublePlantBlock.Variant.FERN;
    }
    *///?}
}
