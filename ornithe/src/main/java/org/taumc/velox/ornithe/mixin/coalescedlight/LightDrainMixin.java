package org.taumc.velox.ornithe.mixin.coalescedlight;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: coalesced client light updates (-Dvelox.coalescedLight):
// drains the queued light checks before the world is rendered (Feather 1.8.9 GameRenderer.renderWorld(FJ)V, MCP
// EntityRenderer.renderWorld, before setupTerrain and any chunk rebuild is scheduled). See also ClientWorldLightDrainMixin.

//? if >=1.8 {
/*import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.light.VeloxLight;

@Mixin(GameRenderer.class)
public abstract class LightDrainMixin {
    @Inject(method = "renderWorld(FJ)V", at = @At("HEAD"))
    private void velox$drainLight(CallbackInfo ci) {
        VeloxLight.drain();
    }
}
*///?}
