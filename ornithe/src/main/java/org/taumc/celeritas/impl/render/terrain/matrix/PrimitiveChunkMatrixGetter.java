// Modified by Velox (a fork of Celeritas), 2026-12-17: reuses its matrices; reads them through Velox's read-back cache (-Dvelox.noGlGet).
package org.taumc.celeritas.impl.render.terrain.matrix;

import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.joml.Matrix4f;
import org.taumc.velox.ornithe.VeloxGlReadback;

public class PrimitiveChunkMatrixGetter {
    // Velox: the chunk renderer uploads the matrices as uniforms straight away and keeps no reference to them, so one
    // instance of each is reused. Render thread only.
    private static final Matrix4f PROJECTION_MATRIX = new Matrix4f();
    private static final Matrix4f MODELVIEW_MATRIX = new Matrix4f();
    private static final ChunkRenderMatrices MATRICES = new ChunkRenderMatrices(PROJECTION_MATRIX, MODELVIEW_MATRIX);

    public static ChunkRenderMatrices getMatrices() {
        // Velox: by default the same two glGetFloat calls as upstream (now in VeloxGlReadback); with
        // -Dvelox.noGlGet=on, the matrices vanilla read for its frustum this frame
        VeloxGlReadback.MATRICES.get(PROJECTION_MATRIX, MODELVIEW_MATRIX);
        return MATRICES;
    }
}
