package org.taumc.velox.terrain.hiz;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformInt;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.taumc.velox.lwjgl.VeloxTerrainGl;

import java.nio.ByteBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

/**
 * Velox (a fork of Celeritas), 2026-12-17: a max-depth pyramid of the terrain depth buffer on the GPU, for GPU-driven
 * culling ({@code -Dvelox.gpuCulling}) and CPU Hi-Z ({@code -Dvelox.cpuHiZ}).
 *
 * <p>Built after the solid terrain pass: the bound framebuffer's depth is blitted into a depth texture, then fragment
 * passes fill an {@code R32F} mip chain where level {@code k} has texels of {@code 2^(k+1)} pixels, each holding the
 * farthest depth under it. All GL state the build touches is read first and put back after, so vanilla's state caches
 * stay right. Any GL error while setting up turns the pyramid off for the session (logged once).</p>
 *
 * <p>Untested on a GPU.</p>
 */
public final class GpuDepthPyramid {
    private static final Logger LOGGER = LogManager.getLogger("Velox");

    /** The texture unit the pyramid passes and the culling shader sample from; the terrain shaders don't use it. */
    public static final int TEXTURE_UNIT = 15;

    // GL constants (core since 3.0/3.2), spelled out so this class needs no generated constant holders.
    static final int GL_TEXTURE_2D = 0x0DE1, GL_TEXTURE0 = 0x84C0, GL_ACTIVE_TEXTURE = 0x84E0, GL_TEXTURE_BINDING_2D = 0x8069;
    static final int GL_FRAMEBUFFER = 0x8D40, GL_READ_FRAMEBUFFER = 0x8CA8, GL_DRAW_FRAMEBUFFER = 0x8CA9;
    static final int GL_DRAW_FRAMEBUFFER_BINDING = 0x8CA6, GL_READ_FRAMEBUFFER_BINDING = 0x8CAA;
    static final int GL_DEPTH_ATTACHMENT = 0x8D00, GL_COLOR_ATTACHMENT0 = 0x8CE0, GL_FRAMEBUFFER_COMPLETE = 0x8CD5;
    static final int GL_NONE = 0, GL_NEAREST = 0x2600, GL_DEPTH_BUFFER_BIT = 0x100, GL_NO_ERROR = 0;
    static final int GL_TEXTURE_MIN_FILTER = 0x2801, GL_TEXTURE_MAG_FILTER = 0x2800, GL_TEXTURE_WRAP_S = 0x2802, GL_TEXTURE_WRAP_T = 0x2803;
    static final int GL_CLAMP_TO_EDGE = 0x812F, GL_TEXTURE_BASE_LEVEL = 0x813C, GL_TEXTURE_MAX_LEVEL = 0x813D, GL_TEXTURE_COMPARE_MODE = 0x884C;
    static final int GL_R32F = 0x822E, GL_RED = 0x1903, GL_FLOAT = 0x1406;
    static final int GL_VIEWPORT = 0x0BA2, GL_CURRENT_PROGRAM = 0x8B8D, GL_VERTEX_ARRAY_BINDING = 0x85B5;
    static final int GL_DEPTH_TEST = 0x0B71, GL_BLEND = 0x0BE2, GL_CULL_FACE = 0x0B44, GL_SCISSOR_TEST = 0x0C11, GL_STENCIL_TEST = 0x0B90;
    static final int GL_DEPTH_WRITEMASK = 0x0B72, GL_COLOR_WRITEMASK = 0x0C23, GL_TRIANGLES = 0x0004;

    /** Depth texture formats tried in turn: a depth blit needs the same format as the framebuffer it copies from. */
    private static final int[][] DEPTH_FORMATS = {
            {0x81A6 /* DEPTH_COMPONENT24 */, 0x1902 /* DEPTH_COMPONENT */, 0x1405 /* UNSIGNED_INT */},
            {0x88F0 /* DEPTH24_STENCIL8 */, 0x84F9 /* DEPTH_STENCIL */, 0x84FA /* UNSIGNED_INT_24_8 */},
            {0x8CAC /* DEPTH_COMPONENT32F */, 0x1902 /* DEPTH_COMPONENT */, GL_FLOAT},
            {0x8CAD /* DEPTH32F_STENCIL8 */, 0x84F9 /* DEPTH_STENCIL */, 0x8DAD /* FLOAT_32_UNSIGNED_INT_24_8_REV */},
    };

    private boolean disabled;
    private int depthFormat = -1; // index into DEPTH_FORMATS once a blit has worked
    private boolean announced;
    private int scratchTexture, scratchFramebuffer;
    private int depthTexture, depthFramebuffer, pyramidTexture, pyramidFramebuffer, vertexArray;
    private int screenWidth, screenHeight;
    private int[] levelWidths = new int[0], levelHeights = new int[0];
    private @Nullable GlProgram<Uniforms> program;

    private boolean valid;
    private final float[] viewProjection = new float[16];
    private double cameraX, cameraY, cameraZ;

    private final @Nullable CpuHiZ readback;

    public GpuDepthPyramid(@Nullable CpuHiZ readback) {
        this.readback = readback;
    }

    /** {@return whether this GL context can build the pyramid at all} */
    public static boolean isSupported() {
        return VeloxTerrainGl.INSTANCE.hasDepthPyramid();
    }

    /** {@return whether a pyramid has been built and can be sampled} */
    public boolean isValid() {
        return this.valid && !this.disabled;
    }

    public int texture() {
        return this.pyramidTexture;
    }

    public int levelCount() {
        return this.levelWidths.length;
    }

    public int levelWidth(int level) {
        return this.levelWidths[level];
    }

    public int levelHeight(int level) {
        return this.levelHeights[level];
    }

    public int screenWidth() {
        return this.screenWidth;
    }

    public int screenHeight() {
        return this.screenHeight;
    }

    /** {@return the view-projection matrix the pyramid was drawn with, column-major, camera-relative} */
    public float[] viewProjection() {
        return this.viewProjection;
    }

    public double cameraX() {
        return this.cameraX;
    }

    public double cameraY() {
        return this.cameraY;
    }

    public double cameraZ() {
        return this.cameraZ;
    }

    /** {@return how far the camera is from where the pyramid was drawn, in blocks} */
    public double distanceFrom(CameraTransform camera) {
        double dx = camera.x - this.cameraX, dy = camera.y - this.cameraY, dz = camera.z - this.cameraZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Builds the pyramid from the depth of the framebuffer currently bound for drawing. Call with the terrain program
     * bound, after the solid pass; every GL binding and switch it changes is put back.
     *
     * @return true if the pyramid now holds this frame's depth
     */
    public boolean build(ChunkRenderMatrices matrices, CameraTransform camera) {
        if (this.disabled) {
            return false;
        }

        if (this.readback != null) {
            this.readback.collect();
        }

        int[] viewport = new int[4];
        LWJGL.glGetIntegerv(GL_VIEWPORT, viewport);
        int width = viewport[2], height = viewport[3];

        if (width < 2 || height < 2) {
            return false;
        }

        SavedState saved = SavedState.capture();

        try {
            if (this.program == null) {
                this.program = createProgram();
                this.vertexArray = LWJGL.glGenVertexArrays();
            }

            if (width != this.screenWidth || height != this.screenHeight || this.pyramidTexture == 0) {
                this.resize(width, height);
            }

            if (!this.copyDepth(saved.drawFramebuffer, viewport)) {
                return false;
            }

            this.downsample();

            new Matrix4f(matrices.projection()).mul(matrices.modelView()).get(this.viewProjection);
            this.cameraX = camera.x;
            this.cameraY = camera.y;
            this.cameraZ = camera.z;
            this.valid = true;

            if (this.readback != null) {
                this.readback.issue(this);
            }

            return true;
        } catch (RuntimeException e) {
            this.disable("building the depth pyramid failed: " + e);
            return false;
        } finally {
            saved.restore();
        }
    }

    // OpenGL mip dimensions round down, but the visibility math rounds each odd dimension up.
    // Pad storage only. The viewport, readback and shader bounds stay in logical texels.
    static int storageSize(int logical) {
        if (logical < 1 || logical > (1 << 30)) throw new IllegalArgumentException("Invalid pyramid extent");
        return logical == 1 ? 1 : Integer.highestOneBit(logical - 1) << 1;
    }

    private void resize(int width, int height) {
        this.deleteTextures();

        this.screenWidth = width;
        this.screenHeight = height;

        int count = 0;

        for (int w = (width + 1) >> 1, h = (height + 1) >> 1; ; w = (w + 1) >> 1, h = (h + 1) >> 1) {
            count++;

            if (w == 1 && h == 1) {
                break;
            }
        }

        this.levelWidths = new int[count];
        this.levelHeights = new int[count];

        for (int k = 0, w = (width + 1) >> 1, h = (height + 1) >> 1; k < count; k++, w = (w + 1) >> 1, h = (h + 1) >> 1) {
            this.levelWidths[k] = w;
            this.levelHeights[k] = h;
        }

        LWJGL.glActiveTexture(GL_TEXTURE0 + TEXTURE_UNIT);

        this.pyramidTexture = LWJGL.glGenTextures();
        LWJGL.glBindTexture(GL_TEXTURE_2D, this.pyramidTexture);
        setSamplingParameters();

        for (int k = 0; k < count; k++) {
            LWJGL.glTexImage2D(GL_TEXTURE_2D, k, GL_R32F, Math.max(1, storageSize(this.levelWidths[0]) >> k),
                    Math.max(1, storageSize(this.levelHeights[0]) >> k), 0, GL_RED, GL_FLOAT, (ByteBuffer) null);
        }

        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, 0);
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, count - 1);

        // Render into a separate surface. No mip is attached for drawing while the shader samples that texture.
        this.scratchTexture = LWJGL.glGenTextures();
        LWJGL.glBindTexture(GL_TEXTURE_2D, this.scratchTexture);
        setSamplingParameters();
        LWJGL.glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, this.levelWidths[0], this.levelHeights[0], 0, GL_RED, GL_FLOAT, (ByteBuffer) null);
        this.scratchFramebuffer = LWJGL.glGenFramebuffers();
        LWJGL.glBindFramebuffer(GL_FRAMEBUFFER, this.scratchFramebuffer);
        LWJGL.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, this.scratchTexture, 0);
        if (LWJGL.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Incomplete depth reduction scratch framebuffer");
        this.pyramidFramebuffer = LWJGL.glGenFramebuffers();
        this.depthFramebuffer = LWJGL.glGenFramebuffers();
        this.depthTexture = 0;
        this.valid = false;
    }

    private static void setSamplingParameters() {
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    }

    /** (Re)creates the depth copy texture in one of {@link #DEPTH_FORMATS} and attaches it to the depth framebuffer. */
    private void createDepthTexture(int formatIndex) {
        if (this.depthTexture != 0) {
            LWJGL.glDeleteTextures(this.depthTexture);
        }

        int[] format = DEPTH_FORMATS[formatIndex];

        LWJGL.glActiveTexture(GL_TEXTURE0 + TEXTURE_UNIT);
        this.depthTexture = LWJGL.glGenTextures();
        LWJGL.glBindTexture(GL_TEXTURE_2D, this.depthTexture);
        setSamplingParameters();
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_NONE);
        LWJGL.glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
        LWJGL.glTexImage2D(GL_TEXTURE_2D, 0, format[0], this.screenWidth, this.screenHeight, 0, format[1], format[2], (ByteBuffer) null);

        LWJGL.glBindFramebuffer(GL_FRAMEBUFFER, this.depthFramebuffer);
        LWJGL.glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, this.depthTexture, 0);
        LWJGL.glDrawBuffers(new int[] { GL_NONE });
        VeloxTerrainGl.INSTANCE.readBuffer(GL_NONE);
    }

    /** Blits the depth of {@code source}; on the first build, finds a depth format the blit accepts. */
    private boolean copyDepth(int source, int[] viewport) {
        if (this.depthFormat < 0) {
            int stale = LWJGL.glGetError();

            if (stale != GL_NO_ERROR) {
                LOGGER.debug("Velox: GL error 0x{} was pending before the depth pyramid's first build", Integer.toHexString(stale));
            }

            for (int i = 0; i < DEPTH_FORMATS.length; i++) {
                this.createDepthTexture(i);

                if (LWJGL.glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
                    drainErrors();
                    continue;
                }

                this.blitDepth(source, viewport);

                if (drainErrors() == GL_NO_ERROR) {
                    this.depthFormat = i;
                    LOGGER.info("Velox: depth pyramid copies depth as format 0x{}", Integer.toHexString(DEPTH_FORMATS[i][0]));
                    return true;
                }
            }

            this.disable("no depth texture format accepts a blit from the terrain framebuffer");
            return false;
        }

        if (this.depthTexture == 0) {
            this.createDepthTexture(this.depthFormat);
        }

        this.blitDepth(source, viewport);
        return true;
    }

    private void blitDepth(int source, int[] viewport) {
        LWJGL.glBindFramebuffer(GL_READ_FRAMEBUFFER, source);
        LWJGL.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.depthFramebuffer);
        LWJGL.glBlitFramebuffer(viewport[0], viewport[1], viewport[0] + viewport[2], viewport[1] + viewport[3],
                0, 0, this.screenWidth, this.screenHeight, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
    }

    private static int drainErrors() {
        int first = GL_NO_ERROR;

        for (int i = 0; i < 16; i++) {
            int error = LWJGL.glGetError();

            if (error == GL_NO_ERROR) {
                break;
            }

            if (first == GL_NO_ERROR) {
                first = error;
            }
        }

        return first;
    }

    private void downsample() {
        GlProgram<Uniforms> program = this.program;
        program.bind();
        program.getInterface().source.setInt(TEXTURE_UNIT);

        LWJGL.glBindVertexArray(this.vertexArray);
        LWJGL.glDisable(GL_DEPTH_TEST);
        LWJGL.glDisable(GL_BLEND);
        LWJGL.glDisable(GL_CULL_FACE);
        LWJGL.glDisable(GL_SCISSOR_TEST);
        LWJGL.glDisable(GL_STENCIL_TEST);
        LWJGL.glDepthMask(false);
        LWJGL.glColorMask(true, true, true, true);
        LWJGL.glActiveTexture(GL_TEXTURE0 + TEXTURE_UNIT);
        LWJGL.glBindFramebuffer(GL_READ_FRAMEBUFFER, this.scratchFramebuffer);
        VeloxTerrainGl.INSTANCE.readBuffer(GL_COLOR_ATTACHMENT0);

        int count = this.levelWidths.length;

        for (int k = 0; k < count; k++) {
            if (k == 0) {
                LWJGL.glBindTexture(GL_TEXTURE_2D, this.depthTexture);
                program.getInterface().sourceWidth.setInt(this.screenWidth);
                program.getInterface().sourceHeight.setInt(this.screenHeight);
            } else {
                LWJGL.glBindTexture(GL_TEXTURE_2D, this.pyramidTexture);
                program.getInterface().sourceWidth.setInt(this.levelWidths[k - 1]);
                program.getInterface().sourceHeight.setInt(this.levelHeights[k - 1]);
            }

            program.getInterface().sourceLevel.setInt(Math.max(0, k - 1));
            int width = this.levelWidths[k], height = this.levelHeights[k];
            LWJGL.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.scratchFramebuffer);
            LWJGL.glViewport(0, 0, width, height);
            LWJGL.glDrawArrays(GL_TRIANGLES, 0, 3);
            LWJGL.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.pyramidFramebuffer);
            LWJGL.glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, this.pyramidTexture, k);
            if (!this.announced && LWJGL.glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete depth pyramid level " + k);
            LWJGL.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, 0x4000, GL_NEAREST);
        }
        if (!this.announced) {
            LOGGER.info("Velox: depth pyramid built, {} levels at {}x{}", count, this.screenWidth, this.screenHeight);
            this.announced = true;
        }
    }

    /** Attaches one level to the pyramid framebuffer and binds it for reading (for {@link CpuHiZ}). */
    void bindLevelForReading(int level) {
        LWJGL.glBindFramebuffer(GL_READ_FRAMEBUFFER, this.pyramidFramebuffer);
        LWJGL.glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, this.pyramidTexture, level);
        VeloxTerrainGl.INSTANCE.readBuffer(GL_COLOR_ATTACHMENT0);
    }

    private void disable(String reason) {
        if (!this.disabled) {
            LOGGER.warn("Velox: Hi-Z depth pyramid turned off: {}", reason);
        }

        this.disabled = true;
        this.valid = false;
    }

    private void deleteTextures() {
        this.announced = false;
        if (this.scratchFramebuffer != 0) {
            LWJGL.glDeleteFramebuffers(this.scratchFramebuffer);
            this.scratchFramebuffer = 0;
        }
        if (this.scratchTexture != 0) {
            LWJGL.glDeleteTextures(this.scratchTexture);
            this.scratchTexture = 0;
        }
        if (this.pyramidTexture != 0) {
            LWJGL.glDeleteTextures(this.pyramidTexture);
            this.pyramidTexture = 0;
        }

        if (this.depthTexture != 0) {
            LWJGL.glDeleteTextures(this.depthTexture);
            this.depthTexture = 0;
        }

        if (this.pyramidFramebuffer != 0) {
            LWJGL.glDeleteFramebuffers(this.pyramidFramebuffer);
            this.pyramidFramebuffer = 0;
        }

        if (this.depthFramebuffer != 0) {
            LWJGL.glDeleteFramebuffers(this.depthFramebuffer);
            this.depthFramebuffer = 0;
        }
    }

    public void delete() {
        this.deleteTextures();

        if (this.program != null) {
            this.program.delete();
            this.program = null;
        }

        if (this.vertexArray != 0) {
            LWJGL.glDeleteVertexArrays(this.vertexArray);
            this.vertexArray = 0;
        }

        if (this.readback != null) {
            this.readback.delete();
        }

        this.valid = false;
    }

    private static GlProgram<Uniforms> createProgram() {
        ShaderConstants constants = ShaderConstants.builder().build();
        GlShader vertex = ShaderLoader.loadShader(ShaderType.VERTEX, "sodium:velox/hiz_downsample.vsh", constants);
        GlShader fragment = ShaderLoader.loadShader(ShaderType.FRAGMENT, "sodium:velox/hiz_downsample.fsh", constants);

        try {
            return GlProgram.builder("velox:hiz_downsample")
                    .attachShader(vertex)
                    .attachShader(fragment)
                    .bindFragmentData("fragColor", 0)
                    .link(Uniforms::new);
        } finally {
            vertex.delete();
            fragment.delete();
        }
    }

    private static final class Uniforms {
        final GlUniformInt source, sourceWidth, sourceHeight, sourceLevel;

        Uniforms(ShaderBindingContext context) {
            this.sourceLevel = context.bindUniform("u_SourceLevel", GlUniformInt::new);
            this.source = context.bindUniform("u_Source", GlUniformInt::new);
            this.sourceWidth = context.bindUniform("u_SourceWidth", GlUniformInt::new);
            this.sourceHeight = context.bindUniform("u_SourceHeight", GlUniformInt::new);
        }
    }

    /** The GL state the build changes, read before and put back after. */
    record SavedState(int drawFramebuffer, int readFramebuffer, int[] viewport, int program, int vertexArray,
                      int activeTexture, int unitTexture, boolean depthTest, boolean blend, boolean cullFace,
                      boolean scissorTest, boolean stencilTest, boolean depthMask, int[] colorMask) {
        static SavedState capture() {
            int[] viewport = new int[4];
            LWJGL.glGetIntegerv(GL_VIEWPORT, viewport);
            int[] colorMask = new int[4];
            LWJGL.glGetIntegerv(GL_COLOR_WRITEMASK, colorMask);
            int activeTexture = LWJGL.glGetInteger(GL_ACTIVE_TEXTURE);
            LWJGL.glActiveTexture(GL_TEXTURE0 + TEXTURE_UNIT);
            int unitTexture = LWJGL.glGetInteger(GL_TEXTURE_BINDING_2D);
            LWJGL.glActiveTexture(activeTexture);

            return new SavedState(LWJGL.glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), LWJGL.glGetInteger(GL_READ_FRAMEBUFFER_BINDING),
                    viewport, LWJGL.glGetInteger(GL_CURRENT_PROGRAM), LWJGL.glGetInteger(GL_VERTEX_ARRAY_BINDING),
                    activeTexture, unitTexture, LWJGL.glGetBoolean(GL_DEPTH_TEST), LWJGL.glGetBoolean(GL_BLEND),
                    LWJGL.glGetBoolean(GL_CULL_FACE), LWJGL.glGetBoolean(GL_SCISSOR_TEST), LWJGL.glGetBoolean(GL_STENCIL_TEST),
                    LWJGL.glGetBoolean(GL_DEPTH_WRITEMASK), colorMask);
        }

        void restore() {
            LWJGL.glBindFramebuffer(GL_DRAW_FRAMEBUFFER, this.drawFramebuffer);
            LWJGL.glBindFramebuffer(GL_READ_FRAMEBUFFER, this.readFramebuffer);
            LWJGL.glViewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);
            LWJGL.glUseProgram(this.program);
            LWJGL.glBindVertexArray(this.vertexArray);
            LWJGL.glActiveTexture(GL_TEXTURE0 + TEXTURE_UNIT);
            LWJGL.glBindTexture(GL_TEXTURE_2D, this.unitTexture);
            LWJGL.glActiveTexture(this.activeTexture);
            set(GL_DEPTH_TEST, this.depthTest);
            set(GL_BLEND, this.blend);
            set(GL_CULL_FACE, this.cullFace);
            set(GL_SCISSOR_TEST, this.scissorTest);
            set(GL_STENCIL_TEST, this.stencilTest);
            LWJGL.glDepthMask(this.depthMask);
            LWJGL.glColorMask(this.colorMask[0] != 0, this.colorMask[1] != 0, this.colorMask[2] != 0, this.colorMask[3] != 0);
        }

        private static void set(int cap, boolean enabled) {
            if (enabled) {
                LWJGL.glEnable(cap);
            } else {
                LWJGL.glDisable(cap);
            }
        }
    }
}
