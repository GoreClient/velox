package org.taumc.velox.terrain.page;

import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniform;
import org.taumc.celeritas.lwjgl.MemoryStack;

import java.nio.FloatBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: a {@code vec3[]} uniform, set from a FloatBuffer (the LWJGL 2 service's
 * {@code glUniform3fv(int, float[])} only handles a single vec3, so arrays go through the buffer overload).
 */
public final class GlUniformVec3Array extends GlUniform<float[]> {
    public GlUniformVec3Array(int index) {
        super(index);
    }

    @Override
    public void set(float[] value) {
        this.set(value, value.length / 3);
    }

    /** Sets the first {@code count} vec3 elements from {@code xyz} (x, y, z per element). */
    public void set(float[] xyz, int count) {
        if (count <= 0) {
            return;
        }

        try (MemoryStack stack = LWJGL.stackPush()) {
            FloatBuffer buf = stack.mallocFloat(count * 3);
            buf.put(xyz, 0, count * 3);
            buf.flip();
            LWJGL.glUniform3fv(this.index, buf);
        }
    }
}
