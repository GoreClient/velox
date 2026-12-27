package org.taumc.velox.ornithe.mixin.glmirror;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: pauses the matrix mirror over the particle passes (some particles
// draw entities or items with their own transforms), as for entities (feature "glmirror").
// Names: Feather 1.8.9 ParticleManager.renderParticles / renderLitParticles (MCP EffectRenderer.renderParticles / renderLitParticles).

//? if >=1.8 {
/*import net.minecraft.client.entity.particle.ParticleManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxGlReadback;

@Mixin(ParticleManager.class)
public abstract class ParticleManagerMirrorMixin {
    @Inject(method = { "renderParticles", "renderLitParticles" }, at = @At("HEAD"))
    private void velox$pauseMirror(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().pause();
    }

    @Inject(method = { "renderParticles", "renderLitParticles" }, at = @At("RETURN"))
    private void velox$resumeMirror(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().resume();
    }
}
*///?}
