package org.taumc.velox.ornithe;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: the GL side of world-only render scale (-Dvelox.renderScale,
// -Dvelox.dynamicResolution, -Dvelox.hidpiWorld1x). Front end: not compiled here; Minecraft names checked against
// Feather 1.8.9 with tools/velox-platform-check. Decisions and sizes come from org.taumc.velox.render.RenderScale.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.taumc.velox.fullscreen.DirectRendering;
import org.taumc.velox.render.RenderScale;
import org.taumc.velox.render.UpscaleShaders;
import org.taumc.velox.timing.VeloxTimings;

import java.util.HashMap;
import java.util.Map;

public final class VeloxUpscaler {
    private static final int UPSCALE_LABEL = VeloxTimings.label(VeloxUpscaler.class, "upscale");

    private static RenderTarget world;
    private static RenderTarget intermediate;
    private static int worldFilter = -1;
    private static int vertexShader;
    private static final Map<String, int[]> PROGRAMS = new HashMap<>();
    private static boolean pixelScaleBroken;

    private VeloxUpscaler() {
    }

    // The scaled world framebuffer while a scaled world pass runs (VeloxRenderScaleTargetMixin sends binds of the main
    // framebuffer here), else null.
    public static RenderTarget worldTarget() {
        return RenderScale.inWorldPass() ? world : null;
    }

    // HEAD of GameRenderer.renderWorld: binds the scaled framebuffer if this pass is scaled.
    public static void beginWorldPass(Minecraft mc) {
        RenderScale.setPixelScale(pixelScale());
        boolean outlines = mc.worldRenderer != null && mc.player != null && ((org.taumc.velox.ornithe.mixin.VeloxOutlineAccess) (Object) mc.worldRenderer).velox$shouldRenderEntityOutlines();
        boolean fbo = GLX.useFbo() && !DirectRendering.direct();

        if (!RenderScale.beginWorldPass(mc.width, mc.height, fbo, outlines)) {
            return;
        }

        try {
            RenderScale.Filter filter = RenderScale.filter();
            int glFilter = UpscaleShaders.linearSource(filter, UpscaleShaders.passes(filter)[0]) ? GL11.GL_LINEAR : GL11.GL_NEAREST;
            world = ensure(world, RenderScale.targetWidth(), RenderScale.targetHeight(), true);

            if (worldFilter != glFilter || world.filterMode != glFilter) {
                world.setFilterMode(glFilter);
                worldFilter = glFilter;
            }

            world.bindWrite(false);
            GL11.glViewport(0, 0, RenderScale.renderWidth(), RenderScale.renderHeight());
        } catch (RuntimeException | LinkageError e) {
            RenderScale.fail("could not create the scaled framebuffer", e);
            mc.getRenderTarget().bindWrite(true);
        }
    }

    // RETURN of GameRenderer.renderWorld: upscales into the main framebuffer, which is bound again afterwards.
    public static void endWorldPass(Minecraft mc) {
        boolean scaled = RenderScale.inWorldPass();
        RenderScale.endWorldPass();

        if (!scaled) {
            return;
        }

        RenderTarget main = mc.getRenderTarget();
        int span = VeloxTimings.begin(UPSCALE_LABEL);

        try {
            upscale(main);
        } catch (RuntimeException | LinkageError e) {
            RenderScale.fail("the upscale pass failed", e);
        } finally {
            VeloxTimings.end(span);
            GL20.glUseProgram(0);
            GlStateManager.bindTexture(0);
            GlStateManager.depthMask(true);
            GlStateManager.enableDepthTest();
            main.bindWrite(true);
        }
    }

    private static void upscale(RenderTarget main) {
        RenderScale.Filter filter = RenderScale.filter();
        String[] passes = UpscaleShaders.passes(filter);
        int windowWidth = RenderScale.windowWidth();
        int windowHeight = RenderScale.windowHeight();

        int source = world.colorTextureId;
        float srcWidth = RenderScale.renderWidth();
        float srcHeight = RenderScale.renderHeight();
        float texWidth = world.width;
        float texHeight = world.height;

        GlStateManager.disableDepthTest();
        GlStateManager.depthMask(false);
        GlStateManager.disableBlend();
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        GlStateManager.enableTexture();

        for (int i = 0; i < passes.length; i++) {
            boolean last = i == passes.length - 1;

            if (last) {
                main.bindWrite(false);
            } else {
                intermediate = ensure(intermediate, windowWidth, windowHeight, false);

                if (intermediate.filterMode != GL11.GL_NEAREST) {
                    intermediate.setFilterMode(GL11.GL_NEAREST);
                }

                intermediate.bindWrite(false);
            }

            GL11.glViewport(0, 0, windowWidth, windowHeight);
            int[] program = program(passes[i]);
            GL20.glUseProgram(program[0]);
            GL20.glUniform1i(program[1], 0);
            GL20.glUniform2f(program[2], srcWidth, srcHeight);
            GL20.glUniform2f(program[3], texWidth, texHeight);
            GL20.glUniform2f(program[4], windowWidth, windowHeight);

            if (program[5] >= 0) {
                GL20.glUniform1f(program[5], RenderScale.rcasSharpness());
            }

            GlStateManager.bindTexture(source);

            // One triangle over the whole viewport; the shaders work from gl_FragCoord.
            GL11.glBegin(GL11.GL_TRIANGLES);
            GL11.glVertex2f(-1.0F, -1.0F);
            GL11.glVertex2f(3.0F, -1.0F);
            GL11.glVertex2f(-1.0F, 3.0F);
            GL11.glEnd();

            if (!last) {
                source = intermediate.colorTextureId;
                srcWidth = texWidth = windowWidth;
                srcHeight = texHeight = windowHeight;
            }
        }
    }

    private static RenderTarget ensure(RenderTarget target, int width, int height, boolean depth) {
        if (target == null) {
            return new RenderTarget(width, height, depth);
        }

        if (target.viewWidth != width || target.viewHeight != height) {
            target.resize(width, height);
        }

        return target;
    }

    // {program, uSource, uSrcSize, uTexSize, uDstSize, uSharpness}
    private static int[] program(String pass) {
        int[] cached = PROGRAMS.get(pass);

        if (cached != null) {
            return cached;
        }

        if (vertexShader == 0) {
            vertexShader = compile(GL20.GL_VERTEX_SHADER, UpscaleShaders.VERTEX);
        }

        int fragment = compile(GL20.GL_FRAGMENT_SHADER, pass);
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertexShader);
        GL20.glAttachShader(program, fragment);
        GL20.glLinkProgram(program);

        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(program, 4096);
            GL20.glDeleteProgram(program);
            throw new IllegalStateException("link of " + pass + " failed: " + log);
        }

        GL20.glDeleteShader(fragment);
        int[] entry = {program, GL20.glGetUniformLocation(program, UpscaleShaders.U_SOURCE),
                GL20.glGetUniformLocation(program, UpscaleShaders.U_SRC_SIZE),
                GL20.glGetUniformLocation(program, UpscaleShaders.U_TEX_SIZE),
                GL20.glGetUniformLocation(program, UpscaleShaders.U_DST_SIZE),
                GL20.glGetUniformLocation(program, UpscaleShaders.U_SHARPNESS)};
        PROGRAMS.put(pass, entry);
        return entry;
    }

    private static int compile(int type, String name) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, UpscaleShaders.source(name));
        GL20.glCompileShader(shader);

        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shader, 4096);
            GL20.glDeleteShader(shader);
            throw new IllegalStateException("compile of " + name + " failed: " + log);
        }

        return shader;
    }

    // Pixels per logical pixel of the window (LWJGL 2.9.1+); 1 when the backend doesn't have it.
    private static float pixelScale() {
        if (pixelScaleBroken) {
            return 1.0F;
        }

        try {
            return ((Number) Display.class.getMethod("getPixelScaleFactor").invoke(null)).floatValue();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            pixelScaleBroken = true;
            return 1.0F;
        }
    }
}
*///?}
