// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: vignette ring (-Dvelox.vignetteRing=true). Front end: not compiled
// here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tessellator;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.VeloxVignette;
import org.taumc.velox.fullscreen.VignetteMask;

import java.nio.ByteBuffer;

// Fancy graphics' vignette is one full-screen quad blended as dst * (1 - texel * colour). This skips it when the
// colour rounds to nothing (daylight), and otherwise draws only the rectangles where the texture can change a pixel
// (VignetteMask works them out once per resource reload from the bound texture).
// Assumes (well-known 1.8.9 behaviour, not checked against code): renderVignette sets the colour with
// GlStateManager.color4f, binds the vignette texture, builds one POSITION_TEX quad at z = -90 over the scaled window
// with u, v = x / width, y / height, and draws it with one Tessellator.end(). If the colour call is missed, the colour
// counts as full strength (still correct, smaller hole); if the end() call is missed, nothing changes.
@Mixin(GameGui.class)
public abstract class VeloxVignetteMixin {
    @Unique
    private static float velox$maxColour = 1.0F;

    @Unique
    private static float velox$red, velox$green, velox$blue;

    @Unique
    private static int velox$width;

    @Unique
    private static int velox$height;

    @Inject(method = "renderVignette(FLnet/minecraft/client/render/Window;)V", at = @At("HEAD"), require = 0)
    private void velox$size(float light, Window window, CallbackInfo ci) {
        velox$width = window.getWidth();
        velox$height = window.getHeight();
        velox$maxColour = 1.0F;
    }

    @Redirect(method = "renderVignette(FLnet/minecraft/client/render/Window;)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;color4f(FFFF)V"), require = 0)
    private void velox$colour(float r, float g, float b, float a) {
        velox$red = r;
        velox$green = g;
        velox$blue = b;
        velox$maxColour = Math.max(r, Math.max(g, b));
        GlStateManager.color4f(r, g, b, a);
    }

    @Redirect(method = "renderVignette(FLnet/minecraft/client/render/Window;)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V"), require = 0)
    private void velox$draw(Tessellator tesselator) {
        float colour = velox$maxColour;

        if (org.taumc.velox.fullscreen.ShadedVignette.ENABLED) {
            boolean applied = org.taumc.velox.fullscreen.ShadedVignette.consumeApplied();
            org.taumc.velox.fullscreen.ShadedVignette.observe(velox$red, velox$green, velox$blue,
                    velox$vignetteTexture());

            if (applied) {
                BufferBuilder unused = tesselator.getBuilder();
                unused.end();
                unused.clear();
                return;
            }
        }

        VeloxVignette.Action action = VeloxVignette.decide(colour, () -> velox$readBoundTexture());

        if (action == VeloxVignette.Action.FULL || velox$width <= 0 || velox$height <= 0) {
            tesselator.end();
            return;
        }

        // Drop the game's quad without drawing it.
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.end();
        buffer.clear();

        if (action == VeloxVignette.Action.SKIP) {
            return;
        }

        float[] r = VeloxVignette.rects(colour);
        double w = velox$width;
        double h = velox$height;
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);

        for (int i = 0; i + 3 < r.length; i += 4) {
            double x0 = r[i] * w, y0 = r[i + 1] * h, x1 = r[i + 2] * w, y1 = r[i + 3] * h;
            // Same winding as the game's quad: bottom-left, bottom-right, top-right, top-left.
            buffer.vertex(x0, y1, -90.0D).texture(r[i], r[i + 3]).nextVertex();
            buffer.vertex(x1, y1, -90.0D).texture(r[i + 2], r[i + 3]).nextVertex();
            buffer.vertex(x1, y0, -90.0D).texture(r[i + 2], r[i + 1]).nextVertex();
            buffer.vertex(x0, y0, -90.0D).texture(r[i], r[i + 1]).nextVertex();
        }

        tesselator.end();
    }

    @Unique
    private static int velox$vignetteTexture() {
        net.minecraft.client.render.texture.Texture texture = net.minecraft.client.Minecraft.getInstance().getTextureManager()
                .get(new net.minecraft.resource.Identifier("textures/misc/vignette.png"));
        return texture == null ? 0 : texture.getGlId();
    }

    // Reads level 0 of the bound texture (the vignette) once after each resource reload; one GPU sync per reload.
    @Unique
    private static VignetteMask velox$readBoundTexture() {
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);

        if (width <= 0 || height <= 0 || (long) width * height > 4096L * 4096L) {
            return null;
        }

        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);

        byte[] rgba = new byte[width * height * 4];
        pixels.get(rgba);
        return VignetteMask.compute(width, height, rgba);
    }
}
*///?} else if >=1.7 {
/*import net.minecraft.client.gui.GameGui;
import com.mojang.blaze3d.vertex.Tessellator;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.extensions.TessellatorExtension;
import org.taumc.velox.fullscreen.VeloxVignette;
import org.taumc.velox.fullscreen.VignetteMask;

import java.nio.ByteBuffer;

// Fancy graphics' vignette is one full-screen quad blended as dst * (1 - texel * colour). This skips it when the
// colour rounds to nothing (daylight), and otherwise draws only the rectangles where the texture can change a pixel
// (VignetteMask works them out once per resource reload from the bound texture).
// Assumes (checked against the 1.7.10 bytecode): renderVignette sets the colour with
// GL11.glColor4f, binds the vignette texture, builds one POSITION_TEX quad at z = -90 over the scaled window
// with u, v = x / width, y / height, and draws it with one Tessellator.end(). If the colour call is missed, the colour
// counts as full strength (still correct, smaller hole); if the end() call is missed, nothing changes.
@Mixin(GameGui.class)
public abstract class VeloxVignetteMixin {
    @Unique
    private static float velox$maxColour = 1.0F;

    @Unique
    private static float velox$red, velox$green, velox$blue;

    @Unique
    private static int velox$width;

    @Unique
    private static int velox$height;

    @Inject(method = "renderVignette(FII)V", at = @At("HEAD"), require = 0)
    private void velox$size(float light, int width, int height, CallbackInfo ci) {
        velox$width = width;
        velox$height = height;
        velox$maxColour = 1.0F;
    }

    @Redirect(method = "renderVignette(FII)V", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V"), require = 0)
    private void velox$colour(float r, float g, float b, float a) {
        velox$red = r;
        velox$green = g;
        velox$blue = b;
        velox$maxColour = Math.max(r, Math.max(g, b));
        GL11.glColor4f(r, g, b, a);
    }

    @Redirect(method = "renderVignette(FII)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()I"), require = 0)
    private int velox$draw(Tessellator tesselator) {
        float colour = velox$maxColour;

        if (org.taumc.velox.fullscreen.ShadedVignette.ENABLED && org.taumc.velox.fullscreen.ShadedVignette.engine != null) {
            boolean applied = org.taumc.velox.fullscreen.ShadedVignette.consumeApplied();
            org.taumc.velox.fullscreen.ShadedVignette.observe(velox$red, velox$green, velox$blue, velox$vignetteTexture());

            if (applied) {
                ((TessellatorExtension) tesselator).celeritas$reset();
                return 0;
            }
        }

        VeloxVignette.Action action = VeloxVignette.decide(colour, () -> velox$readBoundTexture());

        if (action == VeloxVignette.Action.FULL || velox$width <= 0 || velox$height <= 0) {
            return tesselator.end();
        }

        // Drop the game's quad without drawing it.
        ((TessellatorExtension) tesselator).celeritas$reset();

        if (action == VeloxVignette.Action.SKIP) {
            return 0;
        }

        float[] r = VeloxVignette.rects(colour);
        double w = velox$width;
        double h = velox$height;
        tesselator.begin();

        for (int i = 0; i + 3 < r.length; i += 4) {
            double x0 = r[i] * w, y0 = r[i + 1] * h, x1 = r[i + 2] * w, y1 = r[i + 3] * h;
            // Same winding as the game's quad: bottom-left, bottom-right, top-right, top-left.
            tesselator.vertex(x0, y1, -90.0D, r[i], r[i + 3]);
            tesselator.vertex(x1, y1, -90.0D, r[i + 2], r[i + 3]);
            tesselator.vertex(x1, y0, -90.0D, r[i + 2], r[i + 1]);
            tesselator.vertex(x0, y0, -90.0D, r[i], r[i + 1]);
        }

        return tesselator.end();
    }

    @Unique
    private static int velox$vignetteTexture() {
        net.minecraft.client.render.texture.Texture texture = net.minecraft.client.Minecraft.getInstance().getTextureManager()
                .get(new net.minecraft.resource.Identifier("textures/misc/vignette.png"));
        return texture == null ? 0 : texture.getGlId();
    }

    // Reads level 0 of the bound texture (the vignette) once after each resource reload; one GPU sync per reload.
    @Unique
    private static VignetteMask velox$readBoundTexture() {
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);

        if (width <= 0 || height <= 0 || (long) width * height > 4096L * 4096L) {
            return null;
        }

        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);

        byte[] rgba = new byte[width * height * 4];
        pixels.get(rgba);
        return VignetteMask.compute(width, height, rgba);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxVignetteMixin {
}
//?}
