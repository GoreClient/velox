package org.taumc.velox.terrain.greedy;

import org.apache.logging.log4j.LogManager;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.terrain.page.VeloxPages;

/**
 * Velox (a fork of Celeritas), 2026-12-17: when greedy merging with in-atlas tiling ({@code -Dvelox.greedyMeshing},
 * see TerrainTuning) is in effect.
 *
 * <p>The mesher and the terrain shaders must agree: merged quads are only readable by shaders built with
 * {@code VELOX_GREEDY}. The GL-dependent part of the decision (not on the GLSL 1.20 rewrite path) is made once, on the
 * render thread, the first time the terrain shader options are built ({@link #resolve()}); until then workers mesh
 * without merging, which every shader reads correctly.</p>
 */
public final class GreedyMeshing {
    private static volatile boolean enabled;
    private static boolean resolved;

    private GreedyMeshing() {
    }

    /** Decides, once, whether merging can be used in this GL context. Call on the render thread with GL current. */
    public static synchronized void resolve() {
        if (resolved) {
            return;
        }

        resolved = true;

        if (!VeloxTerrainTuning.GREEDY_MESHING) {
            return;
        }

        if (ShaderLoader.useLegacyGlsl()) {
            LogManager.getLogger("Velox").warn("Velox: -Dvelox.greedyMeshing needs GL 3.2 (the GLSL 1.20 rewrite has no gradient sampling); staying off");
            return;
        }

        enabled = true;
    }

    /**
     * {@return whether quads of this pass may be merged} Only unsorted passes in the VANILLA_LIKE attribute format
     * (whose per-quad color correction bytes are free on a merged quad), without page multidraw (which takes the spare
     * material bits).
     */
    public static boolean appliesTo(TerrainRenderPass pass) {
        return VeloxTerrainTuning.GREEDY_MESHING
                && !pass.isSorted()
                && pass.vertexType() == ChunkMeshFormats.VANILLA_LIKE
                && pass.vertexFetchMode() == VertexFetchMode.ATTRIBUTES
                && !VeloxPages.usesSlots(pass);
    }

    /** {@return whether {@link #resolve()} turned merging on} */
    public static boolean isEnabled() {
        return enabled;
    }
}
