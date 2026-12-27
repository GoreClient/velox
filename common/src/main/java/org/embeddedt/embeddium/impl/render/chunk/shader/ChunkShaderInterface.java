// Modified by Velox (a fork of Celeritas), 2026-12-17: region offsets by slot for page multidraw.
package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.joml.Matrix4fc;

public interface ChunkShaderInterface {
    void setupState(TerrainRenderPass pass);
    default void restoreState() {}
    GlPrimitiveType getPrimitiveType();
    void setProjectionMatrix(Matrix4fc matrix);
    void setModelViewMatrix(Matrix4fc matrix);
    void setRegionOffset(float x, float y, float z);
    void setTextureSlot(ChunkShaderTextureSlot slot, int val);

    /** Velox: how long a section takes to fade in, in nanoseconds; 0 if this program has no fade-in. */
    default long fadeNanos() {
        return 0;
    }

    /**
     * @param loadTimes      {@link System#nanoTime()} at which each section of the region was first built, or 0 if
     *                       the section should not fade in
     * @param newestLoadTime the largest value in {@code loadTimes}, or any later time
     */
    default void setSectionFadeProgress(long timestamp, long[] loadTimes, long newestLoadTime) {

    }

    /**
     * Velox: sets the camera-relative offsets of the regions in the page about to be drawn, by region slot
     * ({@code -Dvelox.pageMultidraw}); {@code xyz} holds x, y, z for each of the first {@code count} slots.
     * {@return false if this program has no such table}
     */
    default boolean setVeloxRegionOffsets(float[] xyz, int count) {
        return false;
    }
}
