// Modified by Velox (a fork of Celeritas), 2026-12-16: indirect draws can start at a byte offset in the command buffer.
package org.embeddedt.embeddium.impl.gl.device;

import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.tessellation.GlIndexType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;

public interface DrawCommandList extends AutoCloseable {
    void multiDrawElementsBaseVertex(DirectMultiDrawBatch batch, GlPrimitiveType primitiveType, GlIndexType indexType);

    default void multiDrawElementsIndirect(GlBuffer indirectBuffer, int count, GlPrimitiveType primitiveType, GlIndexType indexType) {
        this.multiDrawElementsIndirect(indirectBuffer, 0L, count, primitiveType, indexType);
    }

    /**
     * Velox: issues {@code count} indirect draws whose commands start {@code offset} bytes into the bound
     * {@code GL_DRAW_INDIRECT_BUFFER}.
     */
    void multiDrawElementsIndirect(GlBuffer indirectBuffer, long offset, int count, GlPrimitiveType primitiveType, GlIndexType indexType);

    void endTessellating();

    void flush();

    @Override
    default void close() {
        this.flush();
    }
}
