// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: world-only render scale, world pass hooks (-Dvelox.renderScale,
// -Dvelox.dynamicResolution, -Dvelox.hidpiWorld1x). Front end: not compiled here; names checked against Feather 1.8.9
// with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxUpscaler;

// renderWorld(FJ)V (MCP renderWorld) draws the world and the hand, once or twice (anaglyph); the HUD and screens are
// drawn after it returns, so they stay at native resolution. Assumes (well-known 1.8.9 behaviour): GameRenderer.render
// calls renderWorld with the main framebuffer bound, and runs post shaders and the HUD after it.
@Mixin(GameRenderer.class)
public abstract class VeloxRenderScaleMixin {
    @Shadow
    private Minecraft minecraft;

    @Inject(method = "renderWorld(FJ)V", at = @At("HEAD"), require = 0)
    private void velox$beginScaledWorld(float tickDelta, long limitTime, CallbackInfo ci) {
        VeloxUpscaler.beginWorldPass(this.minecraft);
    }

    @Inject(method = "renderWorld(FJ)V", at = @At("RETURN"), require = 0)
    private void velox$upscaleWorld(float tickDelta, long limitTime, CallbackInfo ci) {
        VeloxUpscaler.endWorldPass(this.minecraft);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxRenderScaleMixin {
}
//?}
