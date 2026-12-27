// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: world-only render scale, viewports (-Dvelox.renderScale,
// -Dvelox.dynamicResolution, -Dvelox.hidpiWorld1x). Front end: not compiled here; names checked against Feather 1.8.9
// with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.render.RenderScale;

// During a scaled world pass, a viewport over the whole window (the world pass sets one from Minecraft's display size)
// becomes the scaled render size. Any other viewport is left alone.
@Mixin(GlStateManager.class)
public abstract class VeloxRenderScaleViewportMixin {
    @Inject(method = "viewport(IIII)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void velox$scaleViewport(int x, int y, int width, int height, CallbackInfo ci) {
        if (RenderScale.inWorldPass() && x == 0 && y == 0 && width == RenderScale.windowWidth()
                && height == RenderScale.windowHeight()) {
            GL11.glViewport(0, 0, RenderScale.renderWidth(), RenderScale.renderHeight());
            ci.cancel();
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxRenderScaleViewportMixin {
}
//?}
