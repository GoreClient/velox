// Modified by Velox (a fork of Celeritas), 2026-12-17: per-facing buffers of eligible passes may merge quads (-Dvelox.greedyMeshing).
package org.embeddedt.embeddium.impl.render.chunk.compile.buffers;

import lombok.Getter;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;

import java.util.Objects;

public class BakedChunkModelBuilder implements ChunkModelBuilder {
    private final ChunkMeshBufferBuilder[] vertexBuffers;
    private final boolean splitBySide;
    @Getter
    private final ChunkVertexEncoder encoder;

    private BuiltRenderSectionData renderData;

    public BakedChunkModelBuilder(ChunkVertexEncoder encoder, TerrainRenderPass pass) {
        var vertexBuffers = new ChunkMeshBufferBuilder[ModelQuadFacing.COUNT];
        var primitiveType = pass.primitiveType();
        int bytesPerPrimitive = pass.vertexType().getLayout().bytesPerPrimitive(primitiveType);

        for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
            vertexBuffers[facing] = new ChunkMeshBufferBuilder(encoder, bytesPerPrimitive, primitiveType.getVerticesPerPrimitive(),
                    64 * 1024, pass.isSorted() && facing == ModelQuadFacing.UNASSIGNED.ordinal());
            vertexBuffers[facing].veloxAllowGreedyMerging(facing != ModelQuadFacing.UNASSIGNED.ordinal()
                    && org.taumc.velox.terrain.greedy.GreedyMeshing.appliesTo(pass));
        }

        this.encoder = encoder;
        this.vertexBuffers = vertexBuffers;
        this.splitBySide = !pass.isSorted();
    }

    @Override
    public ChunkMeshBufferBuilder getVertexBuffer(ModelQuadFacing facing) {
        Objects.requireNonNull(this.renderData, "Builder has not been started");
        return splitBySide ? this.vertexBuffers[facing.ordinal()] : this.vertexBuffers[ModelQuadFacing.UNASSIGNED.ordinal()];
    }

    @Override
    public BuiltRenderSectionData getSectionContextBundle() {
        return this.renderData;
    }

    public void destroy() {
        for (ChunkMeshBufferBuilder builder : this.vertexBuffers) {
            if(builder != null) {
                builder.destroy();
            }
        }
    }

    public void begin(BuiltRenderSectionData renderData, int sectionIndex) {
        this.renderData = renderData;

        for (var vertexBuffer : this.vertexBuffers) {
            if(vertexBuffer != null) {
                vertexBuffer.start(sectionIndex);
            }
        }
    }

    public boolean isEmpty() {
        for (var vertexBuffer : this.vertexBuffers) {
            if (vertexBuffer != null && !vertexBuffer.isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
