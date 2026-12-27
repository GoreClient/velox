package org.taumc.velox.ornithe.mixin.coalescedlight;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: coalesced client light updates (-Dvelox.coalescedLight):
// drains the queued light checks at the start of the client world's tick (Feather 1.8.9 ClientWorld.tick()V, MCP
// WorldClient.tick), so a tick never runs on light more than one frame old.

//? if >=1.8 {
/*import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.light.VeloxLight;

@Mixin(ClientWorld.class)
public abstract class ClientWorldLightDrainMixin {
    @Inject(method = "tick()V", at = @At("HEAD"))
    private void velox$drainLight(CallbackInfo ci) {
        VeloxLight.drain();
    }
}
*///?}
