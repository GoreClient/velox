// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-22: the view for the sun check (-Dvelox.shadedVignette=true).
package org.taumc.velox.ornithe.mixin;

//? if >=1.7 {
/*import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.FrustumData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.ShadedWorld;

@Mixin(Frustum.class)
public abstract class VeloxShadedViewMixin extends FrustumData {
    @Inject(method = "compute()V", at = @At("RETURN"), require = 0)
    private void velox$view(CallbackInfo ci) {
        ShadedWorld.view(this.frustum);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxShadedViewMixin {
}
//?}
