package org.embeddedt.embeddium.impl.gl.shader.uniform;

import org.taumc.celeritas.lwjgl.GL30;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;


public class GlUniformFloat4v extends GlUniform<float[]> {
    private final float[] last = new float[4];
    private boolean set;

    public GlUniformFloat4v(int index) {
        super(index);
    }

    @Override
    public void set(float[] value) {
        if (value.length != 4) {
            throw new IllegalArgumentException("value.length != 4");
        }

        // Velox: the value belongs to the program, so setting the same one again changes nothing
        if (this.set && java.util.Arrays.equals(this.last, value)) {
            return;
        }

        LWJGL.glUniform4fv(this.index, value);
        System.arraycopy(value, 0, this.last, 0, 4);
        this.set = true;
    }
}
