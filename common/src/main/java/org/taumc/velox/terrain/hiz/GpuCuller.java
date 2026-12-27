package org.taumc.velox.terrain.hiz;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.device.IndirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat3v;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformMatrix4f;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.joml.Matrix4f;
import org.taumc.velox.VeloxTerrainTuning;
import org.taumc.velox.lwjgl.VeloxTerrainGl;
import org.taumc.velox.terrain.MultiDrawDriverGate;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: GPU-driven occlusion culling ({@code -Dvelox.gpuCulling}).
 * Runs {@code shaders/velox/gpu_cull.csh} over a region's indirect draw commands, writing a copy where hidden commands
 * have {@code instanceCount} 0; the region is then drawn from that copy. The renderer drives the two phases (see
 * {@code DefaultChunkRenderer}); this class only dispatches.
 *
 * <p>Untested on a GPU.</p>
 */
public final class GpuCuller {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    private static final int GL_SHADER_STORAGE_BUFFER = 0x90D2;
    private static final int GL_COMMAND_BARRIER_BIT = 0x40, GL_SHADER_STORAGE_BARRIER_BIT = 0x2000;
    private static final int GL_TEXTURE_2D = 0x0DE1, GL_TEXTURE0 = 0x84C0, GL_ACTIVE_TEXTURE = 0x84E0, GL_TEXTURE_BINDING_2D = 0x8069;
    private static final int GL_CURRENT_PROGRAM = 0x8B8D;
    private static final int WORKGROUP_SIZE = 64;

    public static final int PHASE_ONE = 1, PHASE_TWO = 2;

    private final GlProgram<Uniforms> program;
    private final Matrix4f scratch = new Matrix4f();

    private boolean reportedDispatch;
    private int previousProgram, previousActiveTexture, previousUnitTexture;

    private GpuCuller(GlProgram<Uniforms> program) {
        this.program = program;
    }

    /**
     * {@return whether GPU culling is on and this device can run it} Needs the switch, GL 4.3, indirect multidraw that
     * the driver gate allows, and page multidraw off (its batches are direct).
     */
    public static boolean isUsable(RenderDevice device) {
        return VeloxTerrainTuning.GPU_CULLING
                && !VeloxTerrainTuning.PAGE_MULTIDRAW
                && GpuDepthPyramid.isSupported()
                && VeloxTerrainGl.INSTANCE.hasComputeCulling()
                && device.getDeviceFunctions().multiDrawIndirectFunctions().isSupported()
                && MultiDrawDriverGate.allowsIndirect(device.getDriverInfo());
    }

    /** {@return a culler, or null (logged) if the compute shader doesn't build} */
    public static GpuCuller create() {
        try {
            GlShader shader = ShaderLoader.loadShader(ShaderType.COMPUTE, "sodium:velox/gpu_cull.csh", ShaderConstants.builder().build());

            try {
                return new GpuCuller(GlProgram.builder("velox:gpu_cull").attachShader(shader).link(Uniforms::new));
            } finally {
                shader.delete();
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Velox: GPU culling turned off, its compute shader failed to build", e);
            return null;
        }
    }

    /**
     * Binds the culling program and the pyramid for a series of {@link #dispatch} calls.
     *
     * @param grow blocks to grow each box by (how far the camera moved since the pyramid was drawn)
     */
    public void begin(GpuDepthPyramid pyramid, int phase, float grow) {
        this.previousProgram = LWJGL.glGetInteger(GL_CURRENT_PROGRAM);
        this.previousActiveTexture = LWJGL.glGetInteger(GL_ACTIVE_TEXTURE);
        LWJGL.glActiveTexture(GL_TEXTURE0 + GpuDepthPyramid.TEXTURE_UNIT);
        this.previousUnitTexture = LWJGL.glGetInteger(GL_TEXTURE_BINDING_2D);
        LWJGL.glBindTexture(GL_TEXTURE_2D, pyramid.texture());

        this.program.bind();
        Uniforms u = this.program.getInterface();
        u.phase.setInt(phase);
        u.viewProjection.set(this.scratch.set(pyramid.viewProjection()));
        u.depthPyramid.setInt(GpuDepthPyramid.TEXTURE_UNIT);
        u.screenWidth.setFloat(pyramid.screenWidth());
        u.screenHeight.setFloat(pyramid.screenHeight());
        u.pyramidLevels.setInt(pyramid.levelCount());
        u.grow.setFloat(grow);
    }

    /** Culls one region's commands into the batch's output for {@code phase}, relative to the pyramid's camera. */
    public void dispatch(IndirectMultiDrawBatch batch, RenderRegion region, GpuDepthPyramid pyramid, int phase) {
        int count = batch.size();

        if (count == 0) {
            return;
        }

        Uniforms u = this.program.getInterface();
        u.commandCount.setInt(count);
        u.regionOffset.set((float) (region.getOriginX() - pyramid.cameraX()),
                (float) (region.getOriginY() - pyramid.cameraY()),
                (float) (region.getOriginZ() - pyramid.cameraZ()));

        LWJGL.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, batch.veloxCommandBuffer().handle());
        LWJGL.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, batch.veloxSectionBuffer().handle());
        LWJGL.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, batch.veloxCulledBuffer(phase).handle());
        LWJGL.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, batch.veloxCulledBuffer(PHASE_ONE).handle());

        VeloxTerrainGl.INSTANCE.dispatchCompute((count + WORKGROUP_SIZE - 1) / WORKGROUP_SIZE, 1, 1);
        if (!this.reportedDispatch) {
            LOGGER.info("Velox: GPU culling dispatched for {} commands", count);
            this.reportedDispatch = true;
        }
    }

    /** Makes the outputs visible to indirect draws and puts back the program and texture binding. */
    public void end() {
        VeloxTerrainGl.INSTANCE.memoryBarrier(GL_COMMAND_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);

        for (int i = 0; i < 4; i++) {
            LWJGL.glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, 0);
        }

        LWJGL.glBindTexture(GL_TEXTURE_2D, this.previousUnitTexture);
        LWJGL.glActiveTexture(this.previousActiveTexture);
        LWJGL.glUseProgram(this.previousProgram);
    }

    public void delete() {
        this.program.delete();
    }

    private static final class Uniforms {
        final GlUniformInt commandCount, phase, depthPyramid, pyramidLevels;
        final GlUniformFloat3v regionOffset;
        final GlUniformMatrix4f viewProjection;
        final GlUniformFloat screenWidth, screenHeight, grow;

        Uniforms(ShaderBindingContext context) {
            this.commandCount = context.bindUniform("u_CommandCount", GlUniformInt::new);
            this.phase = context.bindUniform("u_Phase", GlUniformInt::new);
            this.regionOffset = context.bindUniform("u_RegionOffset", GlUniformFloat3v::new);
            this.viewProjection = context.bindUniform("u_ViewProj", GlUniformMatrix4f::new);
            this.depthPyramid = context.bindUniform("u_DepthPyramid", GlUniformInt::new);
            this.screenWidth = context.bindUniform("u_ScreenWidth", GlUniformFloat::new);
            this.screenHeight = context.bindUniform("u_ScreenHeight", GlUniformFloat::new);
            this.pyramidLevels = context.bindUniform("u_PyramidLevels", GlUniformInt::new);
            this.grow = context.bindUniform("u_Grow", GlUniformFloat::new);
        }
    }
}
