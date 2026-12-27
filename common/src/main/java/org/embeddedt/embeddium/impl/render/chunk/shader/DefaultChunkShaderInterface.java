// Modified by Velox (a fork of Celeritas), 2026-12-17: region offsets by slot for page multidraw; matrices through the
// shared per-frame uniform block when the program has it (-Dvelox.frameUbo).
package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat3v;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloatArray;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformMatrix4f;
import org.embeddedt.embeddium.impl.gl.tessellation.GlPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchGenerator;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.joml.Matrix4fc;
import org.taumc.celeritas.lwjgl.MemoryStack;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

import java.nio.FloatBuffer;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A forward-rendering shader program for chunks.
 */
public class DefaultChunkShaderInterface implements ChunkShaderInterface {
    private final Map<ChunkShaderTextureSlot, GlUniformInt> uniformTextures;

    private final org.joml.Matrix4f lastModel = new org.joml.Matrix4f();
    private final org.joml.Matrix4f lastProjection = new org.joml.Matrix4f();
    private boolean modelSet, projectionSet;
    private final GlUniformMatrix4f uniformModelViewMatrix;
    private final GlUniformMatrix4f uniformProjectionMatrix;
    private final GlUniformFloat3v uniformRegionOffset;
    private final GlUniformFloatArray uniformChunkFade;
    private final org.taumc.velox.terrain.page.GlUniformVec3Array uniformVeloxRegionOffsets;
    private final long fadeDurationNanos;
    private final boolean veloxFrameBlock;

    // Whether the uniform currently holds 1.0 for every section, which every fully faded region can reuse.
    private boolean uploadedFullyFaded;

    // The additional shader components used by this program in order to setup the appropriate GL state
    private final List<? extends ChunkShaderComponent> components;

    private GlPrimitiveType primitiveType;

    private final org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat4v uniformVignette;
    private final org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat4v uniformVignetteScale;
    private final GlUniformInt uniformVignetteTexture;
    private int vignetteSerial = -1;

    public DefaultChunkShaderInterface(ShaderBindingContext context, ChunkShaderOptions options, ChunkShaderEnvironment environment) {
        // Velox: with the per-frame block the matrices are block members, not plain uniforms
        this.veloxFrameBlock = org.taumc.velox.terrain.frame.FrameUniforms.isEnabled()
                && context.bindUniformBlockIfPresent(org.taumc.velox.terrain.frame.FrameUniforms.BLOCK_NAME, org.taumc.velox.terrain.frame.FrameUniforms.BINDING) != null;
        this.uniformModelViewMatrix = this.veloxFrameBlock ? null : context.bindUniform("u_ModelViewMatrix", GlUniformMatrix4f::new);
        this.uniformProjectionMatrix = this.veloxFrameBlock ? null : context.bindUniform("u_ProjectionMatrix", GlUniformMatrix4f::new);
        this.uniformRegionOffset = context.bindUniform("u_RegionOffset", GlUniformFloat3v::new);
        this.uniformChunkFade = context.bindUniformIfPresent("celeritas_ChunkFade", GlUniformFloatArray::new);
        this.uniformVeloxRegionOffsets = context.bindUniformIfPresent("u_VeloxRegionOffsets",
                org.taumc.velox.terrain.page.GlUniformVec3Array::new);
        this.fadeDurationNanos = TimeUnit.MILLISECONDS.toNanos(options.pass().chunkFadeInDurationMs());

        this.uniformTextures = new EnumMap<>(ChunkShaderTextureSlot.class);
        this.uniformTextures.put(ChunkShaderTextureSlot.BLOCK, context.bindUniform("u_BlockTex", GlUniformInt::new));
        if (!options.pass().hasNoLightmap()) {
            this.uniformTextures.put(ChunkShaderTextureSlot.LIGHT, context.bindUniform("u_LightTex", GlUniformInt::new));
        }
        if (options.pass().vertexFetchMode() == VertexFetchMode.PULLED) {
            this.uniformTextures.put(ChunkShaderTextureSlot.VERTEX_DATA, context.bindUniform(VertexFetchGenerator.VERTEX_DATA_SAMPLER, GlUniformInt::new));
        }

        var edgeMaskUniform = context.bindUniformIfPresent("u_AtlasEdgeMask", GlUniformInt::new);
        if (edgeMaskUniform != null) {
            this.uniformTextures.put(ChunkShaderTextureSlot.ATLAS_EDGE_MASK, edgeMaskUniform);
        }

        this.uniformVignette = context.bindUniformIfPresent("u_VeloxVignette", org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat4v::new);
        this.uniformVignetteScale = context.bindUniformIfPresent("u_VeloxVignetteScale", org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloat4v::new);
        this.uniformVignetteTexture = context.bindUniformIfPresent("u_VeloxVignetteTex", GlUniformInt::new);

        this.components = options.components().stream().map(c -> c.create(context, environment)).toList();
    }

    @Deprecated // the shader interface should not modify pipeline state
    public void setupState(TerrainRenderPass pass) {
        if (pass.primitiveType() == QuadPrimitiveType.DIRECT) {
            primitiveType = GlPrimitiveType.QUADS;
        } else if (pass.primitiveType() == QuadPrimitiveType.TRIANGULATED) {
            primitiveType = GlPrimitiveType.TRIANGLES;
        } else {
            throw new IllegalArgumentException("Unknown primitive type");
        }

        for (var c : this.components) {
            c.setup();
        }

        if (this.uniformVignette != null && this.vignetteSerial != org.taumc.velox.fullscreen.ShadedVignette.serial()) {
            if (this.vignetteSerial < 0 && this.uniformVignetteTexture != null) {
                this.uniformVignetteTexture.setInt(org.taumc.velox.fullscreen.ShadedVignette.UNIT);
            }

            this.vignetteSerial = org.taumc.velox.fullscreen.ShadedVignette.serial();
            this.uniformVignette.set(org.taumc.velox.fullscreen.ShadedVignette.value());

            if (this.uniformVignetteScale != null) {
                this.uniformVignetteScale.set(org.taumc.velox.fullscreen.ShadedVignette.scale());
            }
        }
    }

    @Override
    public GlPrimitiveType getPrimitiveType() {
        return primitiveType;
    }

    public void setProjectionMatrix(Matrix4fc matrix) {
        // Cached values belong to this linked program. The shared UBO uses its own lifetime.
        if (this.veloxFrameBlock) {
            org.taumc.velox.terrain.frame.FrameUniforms.setProjection(matrix);
        } else {
            if (projectionSet && lastProjection.equals(matrix)) return;
            this.uniformProjectionMatrix.set(matrix);
            lastProjection.set(matrix);
            projectionSet = true;
        }
    }

    public void setModelViewMatrix(Matrix4fc matrix) {
        if (this.veloxFrameBlock) {
            org.taumc.velox.terrain.frame.FrameUniforms.setModelView(matrix);
        } else {
            if (modelSet && lastModel.equals(matrix)) return;
            this.uniformModelViewMatrix.set(matrix);
            lastModel.set(matrix);
            modelSet = true;
        }
    }

    public void setRegionOffset(float x, float y, float z) {
        this.uniformRegionOffset.set(x, y, z);
    }

    @Override
    public boolean setVeloxRegionOffsets(float[] xyz, int count) {
        if (this.uniformVeloxRegionOffsets == null) {
            return false;
        }

        this.uniformVeloxRegionOffsets.set(xyz, count);
        return true;
    }

    public void setTextureSlot(ChunkShaderTextureSlot slot, int val) {
        var uniform = this.uniformTextures.get(slot);

        if (uniform != null) {
            uniform.setInt(val);
        }
    }

    @Override
    public long fadeNanos() {
        return this.uniformChunkFade != null ? this.fadeDurationNanos : 0;
    }

    @Override
    public void setSectionFadeProgress(long timestamp, long[] loadTimes, long newestLoadTime) {
        var uniform = this.uniformChunkFade;

        if (uniform == null) {
            return;
        }

        boolean fullyFaded = timestamp - newestLoadTime >= this.fadeDurationNanos;

        if (fullyFaded && this.uploadedFullyFaded) {
            return;
        }

        try (MemoryStack stack = LWJGL.stackPush()) {
            FloatBuffer buf = stack.mallocFloat(loadTimes.length);
            long ptr = LWJGL.memAddress(buf);

            if (fullyFaded) {
                for (int i = 0; i < loadTimes.length; i++) {
                    LWJGL.memPutFloat(ptr + ((long) i << 2), 1.0f);
                }
            } else {
                float invDuration = 1.0f / this.fadeDurationNanos;

                for (int i = 0; i < loadTimes.length; i++) {
                    long loadTime = loadTimes[i];
                    float progress = loadTime == 0 ? 1.0f : Math.max(0.0f, Math.min(1.0f, (timestamp - loadTime) * invDuration));
                    LWJGL.memPutFloat(ptr + ((long) i << 2), progress);
                }
            }

            uniform.set(buf);
        }

        this.uploadedFullyFaded = fullyFaded;
    }
}
