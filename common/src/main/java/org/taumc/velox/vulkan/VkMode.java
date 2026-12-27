package org.taumc.velox.vulkan;

import org.taumc.velox.VeloxTerrainTuning;

/**
 * The one switch between the OpenGL and the Vulkan renderer: {@code -Dgore.vulkan=true}, read once at start.
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), added 2026-12-24 for Gore Client.</p>
 */
public final class VkMode {
    public static final boolean ACTIVE = "true".equalsIgnoreCase(System.getProperty("gore.vulkan"));

    private VkMode() {
    }

    /** Terrain experiments that only exist for OpenGL stop the start instead of being quietly ignored. */
    static void refuseOpenGlExperiments() {
        refuse("velox.compactVertices", VeloxTerrainTuning.COMPACT_VERTICES);
        refuse("velox.quadRecords", VeloxTerrainTuning.QUAD_RECORDS);
        refuse("velox.greedyMeshing", VeloxTerrainTuning.GREEDY_MESHING);
        refuse("velox.pageArena or velox.pageMultidraw", VeloxTerrainTuning.PAGE_ARENA);
        refuse("velox.gpuCulling", VeloxTerrainTuning.GPU_CULLING);
        refuse("velox.cpuHiZ", VeloxTerrainTuning.CPU_HIZ);
        refuse("velox.u16Indices", VeloxTerrainTuning.U16_INDICES);
    }

    private static void refuse(String property, boolean on) {
        if (on) {
            throw new IllegalStateException("-D" + property + " only works with OpenGL terrain; remove it or -Dgore.vulkan");
        }
    }
}
