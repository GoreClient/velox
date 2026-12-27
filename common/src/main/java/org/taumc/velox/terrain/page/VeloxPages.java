package org.taumc.velox.terrain.page;

import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.taumc.velox.VeloxTerrainTuning;

/**
 * Velox (a fork of Celeritas), 2026-12-17: which page features are in use ({@code -Dvelox.pageArena},
 * {@code -Dvelox.pageMultidraw}). The region manager decides once per renderer, from the render passes; the shader
 * options and the chunk renderer read the result.
 */
public final class VeloxPages {
    private VeloxPages() {
    }

    private static volatile int activeSlotBits;

    /**
     * {@return the region-slot bits every pass's vertices can carry, or 0 if some pass can't (pulled vertices), in
     * which case page multidraw is not used}
     */
    public static int slotBitsFor(RenderPassConfiguration<?> configuration) {
        return configuration.getAllKnownRenderPasses()
                .mapToInt(VeloxPages::slotBitsFor)
                .min()
                .orElse(0);
    }

    static int slotBitsFor(TerrainRenderPass pass) {
        if (pass.vertexFetchMode() != VertexFetchMode.ATTRIBUTES) {
            return 0;
        }

        return VertexSlotPatcher.slotBits(pass.vertexType());
    }

    /** Called by the region manager when it is created. */
    public static int configure(RenderPassConfiguration<?> configuration) {
        int bits = VeloxTerrainTuning.PAGE_MULTIDRAW ? slotBitsFor(configuration) : 0;
        activeSlotBits = bits;
        return bits;
    }

    /** {@return the slot bits in use, 0 when page multidraw is off} */
    public static int activeSlotBits() {
        return activeSlotBits;
    }

    /** {@return whether this pass's program decodes region slots (page multidraw on and the pass supports it)} */
    public static boolean usesSlots(TerrainRenderPass pass) {
        return activeSlotBits > 0 && slotBitsFor(pass) > 0;
    }
}
