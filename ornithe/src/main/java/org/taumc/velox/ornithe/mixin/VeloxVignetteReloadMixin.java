// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: vignette ring, resource reload hook (-Dvelox.vignetteRing=true).
// Front end: not compiled here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.7 {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.VeloxVignette;

// A resource reload (F3+T, a pack change) may change the vignette texture: its mask is read again on the next draw.
@Mixin(Minecraft.class)
public abstract class VeloxVignetteReloadMixin {
    @Inject(method = "reloadResources()V", at = @At("RETURN"), require = 0)
    private void velox$vignetteReloaded(CallbackInfo ci) {
        VeloxVignette.invalidate();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxVignetteReloadMixin {
}
//?}
