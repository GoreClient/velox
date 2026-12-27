// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: world-only render scale, framebuffer binds (-Dvelox.renderScale,
// -Dvelox.dynamicResolution, -Dvelox.hidpiWorld1x). Front end: not compiled here; names checked against Feather 1.8.9
// with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxUpscaler;
import org.taumc.velox.render.RenderScale;

// During a scaled world pass, anything that binds the main framebuffer gets the scaled one, with the scaled viewport.
@Mixin(RenderTarget.class)
public abstract class VeloxRenderScaleTargetMixin {
    @Inject(method = "bindWrite(Z)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void velox$bindScaled(boolean setViewport, CallbackInfo ci) {
        if (!RenderScale.inWorldPass()) {
            return;
        }

        RenderTarget scaled = VeloxUpscaler.worldTarget();
        Minecraft mc = Minecraft.getInstance();

        if (scaled != null && mc != null && (Object) this == mc.getRenderTarget() && (Object) this != scaled) {
            scaled.bindWrite(false);

            if (setViewport) {
                GL11.glViewport(0, 0, RenderScale.renderWidth(), RenderScale.renderHeight());
            }

            ci.cancel();
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxRenderScaleTargetMixin {
}
//?}
