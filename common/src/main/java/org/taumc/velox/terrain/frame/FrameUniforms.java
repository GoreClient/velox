package org.taumc.velox.terrain.frame;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.joml.Matrix4fc;
import org.taumc.celeritas.lwjgl.GL15;
import org.taumc.celeritas.lwjgl.GL31;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.lwjgl.VeloxTerrainGl;

import java.util.Arrays;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: the per-frame uniform block of the chunk shaders ({@code -Dvelox.frameUbo}).
 *
 * <p>Under {@code VELOX_FRAME_UBO}, {@code chunk_matrices.glsl} declares the projection and model-view matrices in the
 * std140 block {@code VeloxFrame} (two {@code mat4}, 128 bytes) at binding point {@link #BINDING}. Every terrain
 * program shares one buffer: a matrix is written with {@code glBufferSubData} only when it differs from what the
 * buffer holds, instead of {@code glUniformMatrix4fv} on each program for each pass. Only on the GLSL 3.30 path
 * (GL 3.2+, where uniform blocks are core); never on GL 2.1. Render thread only.</p>
 */
public final class FrameUniforms {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** Uniform buffer binding point of the {@code VeloxFrame} block (one vanilla 1.8.9 and Celeritas don't use). */
    public static final int BINDING = 7;

    /** Name of the block in the shaders. */
    public static final String BLOCK_NAME = "VeloxFrame";

    static final int PROJECTION_OFFSET = 0, MODEL_VIEW_OFFSET = 64, SIZE = 128;

    private static Boolean enabled;

    private static int buffer;
    private static long scratch;
    private static final float[] uploaded = new float[32];
    private static final boolean[] uploadedValid = new boolean[2];
    private static final float[] matrix = new float[16];

    private FrameUniforms() {
    }

    /** {@return whether the chunk shaders use the block} Decided once, on the render thread, at first use. */
    public static synchronized boolean isEnabled() {
        if (enabled == null) {
            enabled = VeloxTerrainTuning.FRAME_UBO && !ShaderLoader.useLegacyGlsl();

            if (VeloxTerrainTuning.FRAME_UBO && !enabled) {
                LOGGER.info("Velox: per-frame uniform block needs GL 3.2 (GLSL 3.30); terrain keeps plain uniforms");
            }
        }

        return enabled;
    }

    /** Called once per pass, first: also binds the buffer to {@link #BINDING} (another mod could have taken it). */
    public static void setProjection(Matrix4fc projection) {
        write(PROJECTION_OFFSET, projection);
        LWJGL.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, BINDING, buffer);
    }

    public static void setModelView(Matrix4fc modelView) {
        write(MODEL_VIEW_OFFSET, modelView);
    }

    private static void write(int offset, Matrix4fc value) {
        if (buffer == 0) {
            create();
        }

        value.get(matrix);
        int base = offset / 4;
        int slot = offset / 64;

        if (!uploadedValid[slot] || !Arrays.equals(uploaded, base, base + 16, matrix, 0, 16)) {
            System.arraycopy(matrix, 0, uploaded, base, 16);
            uploadedValid[slot] = true;

            for (int i = 0; i < 16; i++) {
                LWJGL.memPutFloat(scratch + i * 4L, matrix[i]);
            }

            LWJGL.glBindBuffer(GL31.GL_UNIFORM_BUFFER, buffer);
            VeloxTerrainGl.INSTANCE.bufferSubData(GL31.GL_UNIFORM_BUFFER, offset, 64, scratch);
        }
    }

    private static void create() {
        buffer = LWJGL.glGenBuffers();
        LWJGL.glBindBuffer(GL31.GL_UNIFORM_BUFFER, buffer);
        LWJGL.glBufferData(GL31.GL_UNIFORM_BUFFER, SIZE, GL15.GL_DYNAMIC_DRAW);
        LWJGL.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, BINDING, buffer);
        scratch = LWJGL.nmemAlloc(64);
        uploadedValid[0] = uploadedValid[1] = false;
    }
}
