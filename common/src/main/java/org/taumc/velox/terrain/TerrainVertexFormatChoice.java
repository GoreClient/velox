package org.taumc.velox.terrain;

import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.terrain.quad.QuadRecordChunkVertex;

/**
 * Which chunk vertex format a legacy front end (1.8.9 and the other ornithe versions) meshes into.
 *
 * <p>Upstream's ornithe front end hard-codes {@link ChunkMeshFormats#VANILLA_LIKE} (32 bytes per vertex: float
 * positions and texture coordinates). Upstream's own reason for that default, from the option text on the modern
 * front end: the compact format "can cause z-fighting with some resource packs due to how it reduces the precision of
 * position and texture coordinate attributes", so every Celeritas front end keeps the vanilla-like format unless the
 * user opts in. {@link ChunkMeshFormats#COMPACT} is 24 bytes per vertex (25% less mesh memory and upload), with
 * positions on a 1/65,536-block grid over [-8, 24) blocks and texture coordinates on a 1/131,072 grid.</p>
 *
 * <p>Velox, 2026-12-17. Off by default: {@code -Dvelox.compactVertices=true} opts in. {@code -Dvelox.quadRecords=true}
 * opts in to {@link QuadRecordChunkVertex} (48 bytes per quad, pulled through a texture buffer) where the device has
 * texture buffers; elsewhere it falls back to the format the other switches pick. The first call decides, and every
 * later call returns the same type, so the passes and the section manager always agree.</p>
 */
public final class TerrainVertexFormatChoice {
    private TerrainVertexFormatChoice() {
    }

    /**
     * {@return the vertex format for the legacy front end's terrain passes}
     */
    public static synchronized ChunkVertexType forLegacyFrontEnd() {
        if (chosen == null) {
            chosen = choose(VeloxTerrainTuning.COMPACT_VERTICES, VeloxTerrainTuning.QUAD_RECORDS && textureBuffersSupported());
        }

        return chosen;
    }

    public static final QuadRecordChunkVertex QUAD_RECORD = new QuadRecordChunkVertex();

    private static ChunkVertexType chosen;

    static ChunkVertexType choose(boolean compact) {
        return choose(compact, false);
    }

    static ChunkVertexType choose(boolean compact, boolean quadRecords) {
        if (quadRecords) {
            return QUAD_RECORD;
        }

        return compact ? ChunkMeshFormats.COMPACT : ChunkMeshFormats.VANILLA_LIKE;
    }

    /** Tier T1+: quad records are read through a texture buffer. Any failure (no context yet) means no. */
    private static boolean textureBuffersSupported() {
        try {
            boolean supported = RenderDevice.INSTANCE.getDeviceFunctions().textureBufferFunctions().isSupported();

            if (!supported) {
                org.apache.logging.log4j.LogManager.getLogger("Velox").warn(
                        "Velox: -Dvelox.quadRecords needs texture buffers, which this device lacks; using the attribute format");
            }

            return supported;
        } catch (Throwable t) {
            return false;
        }
    }
}
