// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: re-applies raw mouse motion and adaptive vsync after a
// full-screen toggle (-Dvelox.rawMouse / -Dvelox.adaptiveVsync). Front end: not compiled here; names checked against
// Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.platform.WindowTuning;

// Assumes (well-known 1.8.9 behaviour, not checked against code) that toggleFullscreen sets vsync again through
// Display.setVSyncEnabled, which puts the swap interval back to 1. The settings are applied again at the bottom of the
// next loop iteration (WindowTuning, from the frame scheduler), after the swap.
@Mixin(Minecraft.class)
public abstract class VeloxWindowChangeMixin {
    @Inject(method = "toggleFullscreen()V", at = @At("RETURN"), require = 0)
    private void velox$windowChanged(CallbackInfo ci) {
        WindowTuning.windowChanged();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxWindowChangeMixin {
}
//?}
