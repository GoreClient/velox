package org.taumc.velox.ornithe.particle;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: GPU particles (-Dvelox.gpuParticles, feature "gpuparticles").
// Experimental.

//? if >=1.8 {
/*import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tessellator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLContext;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.gl.FogReadbackCache;
import org.taumc.velox.ornithe.VeloxGlReadback;
import org.taumc.velox.particle.ParticleDrawOrder;
import org.taumc.velox.particle.ParticleInstanceBuffer;
import org.taumc.velox.particle.ParticleQuad;
import org.taumc.velox.particle.ParticleShaders;
import org.taumc.velox.text.TextCacheStats;

import java.nio.ByteBuffer;

// * Instanced drawing of particles that use the base particle quad ({@code Particle.render}, MCP
//  * {@code EntityFX.renderParticle}), called from the hooks in {@code ParticleManager.renderParticles} and the base
//  * {@code Particle.render}. Subclasses that adjust scale or colour and then call the base method are instanced too (the
//  * values are read when the base method starts); subclasses with their own vertex code keep writing into vanilla's buffer.
//  * Draw order within a layer is kept by {@link ParticleDrawOrder}. Render thread only.
public final class VeloxParticles {
    private static final Logger LOGGER = LogManager.getLogger("Velox");
    private static final boolean VERIFY = VeloxFrontendTuning.GPU_PARTICLES == VeloxFrontendTuning.CheckedMode.VERIFY;

    private static final ParticleInstanceBuffer INSTANCES = new ParticleInstanceBuffer(4096);
    private static final ParticleDrawOrder ORDER = new ParticleDrawOrder();
    private static final TextCacheStats CHECKS = TextCacheStats.create("gpuParticles");

    private static long instancedCount;
    private static long vanillaCount;
    private static long instancedDraws;
    private static long splitDraws;
    private static long checksPassed;

    static {
        VeloxDebugLines.register(VeloxParticles::debugLine);
    }

    // GL objects: 0 = not tried, 1 = ready, -1 = unavailable (no GL 3.3, or the shader didn't build).
    private static int glState;
    private static int program;
    private static int vao;
    private static int vbo;
    private static int uAxisA;
    private static int uAxisB;
    private static int uFogMode;

    // This renderParticles call.
    private static boolean passActive;
    private static int fogMode;
    private static boolean capturing;
    private static BufferBuilder callBuilder;
    private static float r1, r2, r3, r4, r5;

    // Verify mode: what the base render would have instanced during the current particle's call.
    private static int references;
    private static float refX, refY, refZ, refSize, refMinU, refMaxU, refMinV, refMaxV;
    private static int refColor, refLight;
    private static final float[] CORNER = new float[3];

    private static final ParticleDrawOrder.Target TARGET = new ParticleDrawOrder.Target() {
        @Override
        public void drawCaptured() {
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder builder = tessellator.getBuilder();
            int mode = builder.getDrawMode();
            VertexFormat format = builder.getFormat();
            tessellator.end();
            builder.begin(mode, format);
            splitDraws++;
        }

        @Override
        public void drawInstances(int from, int to) {
            drawInstanced(from, to);
        }
    };

    private VeloxParticles() {
    }

    // At the start of {@code renderParticles}.
    public static void beginPass() {
        passActive = false;
        capturing = false;
        INSTANCES.clear();
        ORDER.beginLayer();

        if (VERIFY || !ensureGl()) {
            return;
        }

        // Through the shared fog read-back: no glGet when -Dvelox.noGlGet's fog capture is installed, else two per frame.
        fogMode = ParticleShaders.fogMode(VeloxGlReadback.FOG.get(FogReadbackCache.ENABLED) != 0.0F,
                (int) VeloxGlReadback.FOG.get(FogReadbackCache.MODE));
        passActive = true;
    }

    // At the end of {@code renderParticles}.
    public static void endPass() {
        passActive = false;
        capturing = false;
        callBuilder = null;
        INSTANCES.clear();
    }

    // Replaces the layer loop's {@code particle.render(...)} call.
    public static void render(Particle particle, BufferBuilder builder, Entity camera, float tickDelta, float p1, float p2,
                              float p3, float p4, float p5) {
        if (!passActive && !VERIFY) {
            particle.render(builder, camera, tickDelta, p1, p2, p3, p4, p5);
            return;
        }

        int verticesBefore = builder.getVertexCount();
        int instancesBefore = INSTANCES.count();
        callBuilder = builder;
        r1 = p1;
        r2 = p2;
        r3 = p3;
        r4 = p4;
        r5 = p5;
        references = 0;
        capturing = true;

        try {
            particle.render(builder, camera, tickDelta, p1, p2, p3, p4, p5);
        } finally {
            capturing = false;
        }

        int written = builder.getVertexCount() - verticesBefore;

        if (VERIFY) {
            verify(particle, builder, verticesBefore, written);
            return;
        }

        int instancesAfter = INSTANCES.count();

        if (instancesAfter > instancesBefore) {
            instancedCount++;
        }

        if (written > 0) {
            vanillaCount++;
        }

        ORDER.afterParticle(written > 0, instancesBefore, instancesAfter, TARGET);
    }

    // Whether the base render is being called from the layer loop with Velox's state set up.
    public static boolean capturing() {
        return capturing;
    }

    // * At the start of the base {@code Particle.render}: records the instance (and returns true, so the caller cancels
    //      * vanilla's four vertices), or in verify mode remembers the reference and returns false.
    public static boolean capture(Entity self, BufferBuilder builder, float tickDelta, float p1, float p2, float p3, float p4,
                                  float p5, int texRow, int texColumn, float scale, TextureAtlasSprite sprite, float red,
                                  float green, float blue, float alpha) {
        if (builder != callBuilder || p1 != r1 || p2 != r2 || p3 != r3 || p4 != r4 || p5 != r5) {
            return false; // a subclass passed its own builder or rotation: leave it to vanilla
        }

        // Vanilla's values, in vanilla's order: the sheet cell (or the sprite), the half-size, the interpolated centre
        // relative to the camera, the light.
        float minU = (float) texRow / 16.0F;
        float maxU = minU + ParticleQuad.CELL_SPAN;
        float minV = (float) texColumn / 16.0F;
        float maxV = minV + ParticleQuad.CELL_SPAN;

        if (sprite != null) {
            minU = sprite.getUMin();
            maxU = sprite.getUMax();
            minV = sprite.getVMin();
            maxV = sprite.getVMax();
        }

        float size = 0.1F * scale;
        float x = (float) (self.prevX + (self.x - self.prevX) * (double) tickDelta - Particle.currentX);
        float y = (float) (self.prevY + (self.y - self.prevY) * (double) tickDelta - Particle.currentY);
        float z = (float) (self.prevZ + (self.z - self.prevZ) * (double) tickDelta - Particle.currentZ);
        int color = ParticleQuad.packColor(red, green, blue, alpha);
        int light = ParticleQuad.packLight(self.getLightLevel(tickDelta));

        if (VERIFY) {
            references++;
            refX = x;
            refY = y;
            refZ = z;
            refSize = size;
            refMinU = minU;
            refMaxU = maxU;
            refMinV = minV;
            refMaxV = maxV;
            refColor = color;
            refLight = light;
            return false;
        }

        INSTANCES.add(x, y, z, size, minU, maxU, minV, maxV, color, light);
        return true;
    }

    // Replaces the layer's {@code tessellator.end()}: pending instances first, then vanilla's draw.
    public static void endLayer(Tessellator tessellator) {
        if (passActive) {
            ORDER.endLayer(INSTANCES.count(), TARGET);
        }

        tessellator.end();
        INSTANCES.clear();
        ORDER.beginLayer();
    }

    // ---- verify: compare the reference with the four vertices vanilla wrote

    private static void verify(Particle particle, BufferBuilder builder, int verticesBefore, int written) {
        if (references != 1 || written != 4) {
            return; // not a plain base-quad particle (or wrote more): nothing to compare
        }

        VertexFormat format = builder.getFormat();
        int stride = format.getVertexSize();
        int uv = format.getUvOffset(0);
        int lightmap = format.getUvOffset(1);
        int color = format.getColorOffset();
        ByteBuffer buffer = builder.getBuffer();

        for (int k = 0; k < 4; k++) {
            int base = (verticesBefore + k) * stride;
            ParticleQuad.vanillaCorner(k, refX, refY, refZ, refSize, r1, r2, r3, r4, r5, CORNER);
            float x = buffer.getFloat(base), y = buffer.getFloat(base + 4), z = buffer.getFloat(base + 8);
            float u = buffer.getFloat(base + uv), v = buffer.getFloat(base + uv + 4);
            int c = buffer.getInt(base + color), l = buffer.getInt(base + lightmap);
            float eu = ParticleQuad.u(k, refMinU, refMaxU), ev = ParticleQuad.v(k, refMinV, refMaxV);

            if (x != CORNER[0] || y != CORNER[1] || z != CORNER[2] || u != eu || v != ev || c != refColor || l != refLight) {
                CHECKS.check(particle.getClass().getName() + " corner " + k,
                        "pos " + CORNER[0] + "," + CORNER[1] + "," + CORNER[2] + " uv " + eu + "," + ev + " color "
                                + Integer.toHexString(refColor) + " light " + Integer.toHexString(refLight),
                        "pos " + x + "," + y + "," + z + " uv " + u + "," + v + " color " + Integer.toHexString(c) + " light "
                                + Integer.toHexString(l));
                return;
            }
        }

        checksPassed++;
    }

    // ---- GL

    private static boolean ensureGl() {
        if (glState != 0) {
            return glState > 0;
        }

        glState = -1;
        ContextCapabilities caps = GLContext.getCapabilities();

        if (!caps.OpenGL33) {
            LOGGER.warn("Velox gpuParticles: the GL context has no OpenGL 3.3; particles stay on vanilla's path");
            return false;
        }

        int vertex = compile(GL20.GL_VERTEX_SHADER, ParticleShaders.VERTEX);
        int fragment = compile(GL20.GL_FRAGMENT_SHADER, ParticleShaders.FRAGMENT);

        if (vertex == 0 || fragment == 0) {
            return false;
        }

        int linked = GL20.glCreateProgram();
        GL20.glAttachShader(linked, vertex);
        GL20.glAttachShader(linked, fragment);
        GL20.glLinkProgram(linked);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);

        if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            LOGGER.warn("Velox gpuParticles: particle program didn't link; particles stay on vanilla's path: {}",
                    GL20.glGetProgramInfoLog(linked, 4096));
            GL20.glDeleteProgram(linked);
            return false;
        }

        program = linked;
        uAxisA = GL20.glGetUniformLocation(program, "u_AxisA");
        uAxisB = GL20.glGetUniformLocation(program, "u_AxisB");
        uFogMode = GL20.glGetUniformLocation(program, "u_FogMode");
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_Texture"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_Lightmap"), 1); // 1.8.9's lightmap unit (GL_TEXTURE1)
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_FogRadial"), caps.GL_NV_fog_distance ? 1 : 0);
        GL20.glUseProgram(0);

        int stride = ParticleInstanceBuffer.RECORD_BYTES;
        vao = GL30.glGenVertexArrays();
        vbo = GL15.glGenBuffers();
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        attribute(ParticleShaders.ATTRIB_CENTER_SIZE, 4, GL11.GL_FLOAT, false, stride, ParticleInstanceBuffer.OFFSET_CENTER);
        attribute(ParticleShaders.ATTRIB_UV, 4, GL11.GL_FLOAT, false, stride, ParticleInstanceBuffer.OFFSET_UV);
        attribute(ParticleShaders.ATTRIB_COLOR, 4, GL11.GL_UNSIGNED_BYTE, true, stride, ParticleInstanceBuffer.OFFSET_COLOR);
        attribute(ParticleShaders.ATTRIB_LIGHT, 2, GL11.GL_SHORT, false, stride, ParticleInstanceBuffer.OFFSET_LIGHT);
        GL30.glBindVertexArray(0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        glState = 1;
        LOGGER.info("Velox gpuParticles: instanced particle path ready (fog distance {})", caps.GL_NV_fog_distance ? "radial" : "|z|");
        return true;
    }

    private static void attribute(int index, int size, int type, boolean normalized, int stride, int offset) {
        GL20.glEnableVertexAttribArray(index);
        GL20.glVertexAttribPointer(index, size, type, normalized, stride, offset);
        GL33.glVertexAttribDivisor(index, 1);
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);

        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            LOGGER.warn("Velox gpuParticles: particle shader didn't compile; particles stay on vanilla's path: {}",
                    GL20.glGetShaderInfoLog(shader, 4096));
            GL20.glDeleteShader(shader);
            return 0;
        }

        return shader;
    }

    // Draws records [from, to) with the layer's GL state (texture, blending, depth mask, alpha test) as vanilla set it.
    // Changes only the program, the vertex array and the array-buffer binding, and puts them back to 0 (1.8.9 draws
    // particles from client memory with no program, no VAO and no buffer bound; assumed).
    private static void drawInstanced(int from, int to) {
        if (to <= from) {
            return;
        }

        ByteBuffer data = INSTANCES.range(from, to);
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STREAM_DRAW);
        GL20.glUseProgram(program);
        GL20.glUniform3f(uAxisA, r1, 0.0F, r3);
        GL20.glUniform3f(uAxisB, r4, r2, r5);
        GL20.glUniform1i(uFogMode, fogMode);
        GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, to - from);
        GL20.glUseProgram(0);
        GL30.glBindVertexArray(0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        instancedDraws++;
    }

    private static String debugLine() {
        String line = "Velox gpuParticles: " + instancedCount + " instanced, " + vanillaCount + " on vanilla's path, "
                + instancedDraws + " instanced draws, " + splitDraws + " split draws" + (glState < 0 ? " (unavailable)" : "");

        if (VERIFY) {
            line += ", verify " + (checksPassed + CHECKS.mismatches()) + " checks, " + CHECKS.mismatches() + " mismatches";
        }

        return line;
    }
}
*///?}
