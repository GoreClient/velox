package org.taumc.velox.ornithe.mixin.glmirror;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: mirrors GlStateManager's matrix and fog calls on the CPU for
// -Dvelox.noGlGet (feature "glmirror"). Captured at HEAD, before
// GlStateManager's own state cache can skip a call. Names: Feather 1.8.9 (com.mojang.blaze3d.platform.GlStateManager, MCP GlStateManager).

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxGlReadback;

import java.nio.FloatBuffer;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMirrorMixin {
    @Unique
    private static final float[] VELOX$MATRIX = new float[16];

    @Inject(method = "matrixMode", at = @At("HEAD"))
    private static void velox$matrixMode(int mode, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().matrixMode(mode);
    }

    @Inject(method = "loadIdentity", at = @At("HEAD"))
    private static void velox$loadIdentity(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().loadIdentity();
    }

    @Inject(method = "pushMatrix", at = @At("HEAD"))
    private static void velox$pushMatrix(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().pushMatrix();
    }

    @Inject(method = "popMatrix", at = @At("HEAD"))
    private static void velox$popMatrix(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().popMatrix();
    }

    @Inject(method = "translatef", at = @At("HEAD"))
    private static void velox$translatef(float x, float y, float z, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().translate(x, y, z);
    }

    @Inject(method = "translated", at = @At("HEAD"))
    private static void velox$translated(double x, double y, double z, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().translate(x, y, z);
    }

    @Inject(method = "scalef", at = @At("HEAD"))
    private static void velox$scalef(float x, float y, float z, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().scale(x, y, z);
    }

    @Inject(method = "scaled", at = @At("HEAD"))
    private static void velox$scaled(double x, double y, double z, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().scale(x, y, z);
    }

    @Inject(method = "rotatef", at = @At("HEAD"))
    private static void velox$rotatef(float angle, float x, float y, float z, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().rotate(angle, x, y, z);
    }

    @Inject(method = "ortho", at = @At("HEAD"))
    private static void velox$ortho(double left, double right, double bottom, double top, double zNear, double zFar, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().ortho(left, right, bottom, top, zNear, zFar);
    }

    // glMultMatrixf reads 16 floats from the buffer's position on; absolute gets leave the position alone.
    @Inject(method = "multMatrix", at = @At("HEAD"))
    private static void velox$multMatrix(FloatBuffer matrix, CallbackInfo ci) {
        float[] values = VELOX$MATRIX;
        int base = matrix.position();

        for (int i = 0; i < 16; i++) {
            values[i] = matrix.get(base + i);
        }

        VeloxGlReadback.matrixMirror().multMatrix(values, 0);
    }

    @Inject(method = "enableFog", at = @At("HEAD"))
    private static void velox$enableFog(CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setEnabled(true);
    }

    @Inject(method = "disableFog", at = @At("HEAD"))
    private static void velox$disableFog(CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setEnabled(false);
    }

    @Inject(method = "fogMode", at = @At("HEAD"))
    private static void velox$fogMode(int mode, CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setMode(mode);
    }

    @Inject(method = "fogDensity", at = @At("HEAD"))
    private static void velox$fogDensity(float density, CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setDensity(density);
    }

    @Inject(method = "fogStart", at = @At("HEAD"))
    private static void velox$fogStart(float start, CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setStart(start);
    }

    @Inject(method = "fogEnd", at = @At("HEAD"))
    private static void velox$fogEnd(float end, CallbackInfo ci) {
        VeloxGlReadback.fogMirror().setEnd(end);
    }

    // MCP's pushAttrib: glPushAttrib(GL_ENABLE_BIT | GL_LIGHTING_BIT) (assumed mask 0x2040); popAttrib restores the
    // fog flag behind GlStateManager's back, so the mirror follows it.
    @Inject(method = "pushLightingAttributes", at = @At("HEAD"))
    private static void velox$pushAttrib(CallbackInfo ci) {
        VeloxGlReadback.fogMirror().pushAttrib(0x2040);
    }

    @Inject(method = "popAttributes", at = @At("HEAD"))
    private static void velox$popAttrib(CallbackInfo ci) {
        VeloxGlReadback.fogMirror().popAttrib();
    }
}
*///?}
