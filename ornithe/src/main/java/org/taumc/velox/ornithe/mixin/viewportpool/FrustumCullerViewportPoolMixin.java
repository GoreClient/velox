package org.taumc.velox.ornithe.mixin.viewportpool;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: pooled terrain viewport (-Dvelox.viewportPool). Replaces
// the sodium$createViewport that Celeritas's core FrustumCullerMixin adds (priority 1100 > 1000: Mixin lets the
// higher-priority merge win). Applied only with the switch on. Names: Feather 1.7.10 and 1.8.9 FrustumCuller.frustum/x/y/z,
// FrustumData.projectionMatrix/modelMatrix.

//? if >=1.7 {
/*import net.minecraft.client.render.FrustumCuller;
import net.minecraft.client.render.FrustumData;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.ViewportProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.taumc.velox.ornithe.render.VeloxViewports;

@Mixin(value = FrustumCuller.class, priority = 1100)
public abstract class FrustumCullerViewportPoolMixin implements ViewportProvider {
    @Shadow
    @Final
    private FrustumData frustum;

    @Shadow
    private double x;

    @Shadow
    private double y;

    @Shadow
    private double z;

    @Override
    public Viewport sodium$createViewport() {
        return VeloxViewports.create(this.frustum.projectionMatrix, this.frustum.modelMatrix, this.x, this.y, this.z);
    }
}
*///?}
