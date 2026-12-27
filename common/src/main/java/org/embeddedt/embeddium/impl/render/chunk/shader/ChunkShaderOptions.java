// Modified by Velox (a fork of Celeritas), 2026-12-17: region-slot defines for page multidraw; VELOX_GREEDY for greedy merging; VELOX_FRAME_UBO.
package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.TerrainSampling;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;

import java.util.List;

public record ChunkShaderOptions(List<ChunkShaderComponent.Factory<?>> components, TerrainRenderPass pass, TerrainSampling sampling, boolean fading) {
    /** As upstream: with the fade-in, if the pass has one. */
    public ChunkShaderOptions(List<ChunkShaderComponent.Factory<?>> components, TerrainRenderPass pass, TerrainSampling sampling) {
        this(components, pass, sampling, true);
    }

    public ShaderConstants constants() {
        ShaderConstants.Builder constants = ShaderConstants.builder();
        for (var component : components) {
            constants.addAll(component.getDefines());
        }

        if (this.pass.supportsFragmentDiscard()) {
            constants.add("USE_FRAGMENT_DISCARD");
        }

        if (this.pass.hasNoLightmap()) {
            constants.add("CELERITAS_NO_LIGHTMAP");
        }

        if (this.pass.vertexFetchMode() == VertexFetchMode.PULLED) {
            constants.add("USE_VERTEX_PULLING");
        }

        // Velox: page multidraw draws many regions at once, so the per-region fade-in table can't be used with it
        boolean pageSlots = org.taumc.velox.terrain.page.VeloxPages.usesSlots(this.pass);

        if (this.pass.chunkFadeInDurationMs() > 0 && this.fading && !pageSlots) {
            constants.add("USE_CHUNK_FADE_IN");
        }

        if (pageSlots) {
            constants.add("VELOX_PAGE_SLOTS");
            constants.add("VELOX_PAGE_SLOT_COUNT", String.valueOf(1 << org.taumc.velox.terrain.page.VeloxPages.activeSlotBits()));
        }

        // Velox: greedy merging (-Dvelox.greedyMeshing). Decided here, on the render thread, before meshes use it.
        org.taumc.velox.terrain.greedy.GreedyMeshing.resolve();

        if (org.taumc.velox.terrain.greedy.GreedyMeshing.isEnabled() && org.taumc.velox.terrain.greedy.GreedyMeshing.appliesTo(this.pass)) {
            constants.add("VELOX_GREEDY");
        }

        // Velox: matrices in the shared per-frame uniform block (-Dvelox.frameUbo, GLSL 3.30 path only)
        if (org.taumc.velox.terrain.frame.FrameUniforms.isEnabled()) {
            constants.add("VELOX_FRAME_UBO");
        }

        if (org.taumc.velox.fullscreen.ShadedVignette.ENABLED) {
            constants.add("VELOX_VIGNETTE");
        }

        constants.addAll(pass.extraDefines());

        this.sampling.addDefines(constants);

        var vertexType = pass.vertexType();
        var primitiveType = pass.primitiveType();

        vertexType.getDefines().forEach(constants::add);
        constants.addAll(primitiveType.getDefines());

        return constants.build();
    }
}
