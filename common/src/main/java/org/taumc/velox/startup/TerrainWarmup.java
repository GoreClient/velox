package org.taumc.velox.startup;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.DirectMultiDrawBatch;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.tessellation.GlVertexArrayTessellation;
import org.embeddedt.embeddium.impl.gl.tessellation.TessellationBinding;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

/**
 * One invisible draw with a freshly precompiled terrain program, its pass's GL state and its vertex format (plan B9,
 * {@code velox.shaderWarmup}). Some drivers only finish compiling when a program is first drawn with a given state;
 * this makes that happen while precompiling, not on the frame the variant is first needed.
 *
 * <p>The draw is one primitive whose vertices are all zero bytes, so every vertex decodes to the same position: the
 * triangles have no area and produce no fragments. It goes through the same multidraw call the terrain uses.</p>
 *
 * <p>Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17. Untested on a GPU: off by default.</p>
 */
public final class TerrainWarmup {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static boolean failed;

    private TerrainWarmup() {
    }

    /**
     * @param configure the renderer's texture-slot setup for the program
     * @return whether the draw was issued
     */
    public static boolean draw(CommandList commandList, GlProgram<ChunkShaderInterface> program, TerrainRenderPass pass,
                               GlVertexFormat format, GlBuffer indexBuffer, ChunkPrimitiveType primitiveType,
                               Consumer<ChunkShaderInterface> configure) {
        if (failed) {
            return false;
        }

        GlMutableBuffer vertices = null;
        GlVertexArrayTessellation tessellation = null;
        DirectMultiDrawBatch batch = null;

        pass.startDrawing();
        program.bind();
        ChunkShaderInterface shader = program.getInterface();

        try {
            shader.setupState(pass);
            shader.setProjectionMatrix(IDENTITY);
            shader.setModelViewMatrix(IDENTITY);
            shader.setRegionOffset(0.0f, 0.0f, 0.0f);
            configure.accept(shader);

            vertices = commandList.createMutableBuffer();
            commandList.uploadData(vertices,
                    ByteBuffer.allocateDirect(format.getStride() * primitiveType.getVerticesPerPrimitive()), // zeros
                    GlBufferUsage.STATIC_DRAW);

            tessellation = new GlVertexArrayTessellation(new GlVertexArray(), new TessellationBinding[] {
                    TessellationBinding.forVertexBuffer(vertices, format),
                    TessellationBinding.forElementBuffer(indexBuffer)
            });
            tessellation.init(commandList);

            batch = new DirectMultiDrawBatch(1);
            batch.appendDrawCommand(0, primitiveType.getIndexBufferElementsPerPrimitive(), 0L);
            batch.execute(commandList, tessellation, shader.getPrimitiveType());
            return true;
        } catch (RuntimeException e) {
            failed = true;
            LOGGER.warn("Velox: shader warm-up draw failed; warm-up is off for this session", e);
            return false;
        } finally {
            if (batch != null) {
                batch.delete(commandList);
            }

            if (tessellation != null) {
                tessellation.delete(commandList);
            }

            if (vertices != null) {
                commandList.deleteBuffer(vertices);
            }

            shader.restoreState();
            program.unbind();
            pass.endDrawing();
        }
    }
}
