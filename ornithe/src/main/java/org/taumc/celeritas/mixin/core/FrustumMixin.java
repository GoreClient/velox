// Modified by Velox (a fork of Celeritas), 2026-12-17: reuses two matrices; hands vanilla's matrices to the read-back cache.
package org.taumc.celeritas.mixin.core;

import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.FrustumData;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.frustum.IFrustumData;
import org.taumc.velox.ornithe.VeloxGlReadback;

@Mixin(Frustum.class)
public abstract class FrustumMixin extends FrustumData implements IFrustumData {
    @Unique
    private final FrustumIntersection celeritas$frustum = new FrustumIntersection();

    // Velox: scratch matrices, reused each time the frustum is computed (vanilla keeps one instance of this class)
    @Unique
    private final Matrix4f velox$projection = new Matrix4f();
    @Unique
    private final Matrix4f velox$modelView = new Matrix4f();

    @Inject(method = "compute", at = @At("RETURN"))
    private void updateJoml(CallbackInfo ci) {
        // Velox: vanilla has just read both matrices from GL into these arrays; -Dvelox.noGlGet=on draws terrain with
        // them instead of reading them again (a no-op when the switch is off)
        VeloxGlReadback.MATRICES.capture(projectionMatrix, modelMatrix);

        Matrix4f jomlProjection = this.velox$projection.set(projectionMatrix);
        Matrix4f jomlModelview = this.velox$modelView.set(modelMatrix);
        this.celeritas$frustum.set(jomlProjection.mul(jomlModelview), true);
    }

    @Override
    public FrustumIntersection celeritas$getJomlFrustum() {
        return this.celeritas$frustum;
    }
}
