package org.taumc.velox.ornithe.mixin.gpuparticles;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: GPU particles (-Dvelox.gpuParticles, feature "gpuparticles"):
// the layer loop of ParticleManager.renderParticles (MCP EffectRenderer.renderParticles) calls each particle
// through Velox (which records instances) and draws pending instances before each layer's tessellator draw.
// renderLitParticles is not touched. Names: Feather 1.8.9.

//? if >=1.8 {
/*import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.entity.particle.ParticleManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.particle.VeloxParticles;

@Mixin(ParticleManager.class)
public abstract class ParticleManagerInstancingMixin {
    @Unique
    private static final String RENDER = "renderParticles(Lnet/minecraft/entity/Entity;F)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void velox$beginPass(Entity camera, float tickDelta, CallbackInfo ci) {
        VeloxParticles.beginPass();
    }

    @Inject(method = RENDER, at = @At("RETURN"))
    private void velox$endPass(Entity camera, float tickDelta, CallbackInfo ci) {
        VeloxParticles.endPass();
    }

    @Redirect(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/entity/particle/Particle;render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private void velox$renderParticle(Particle particle, BufferBuilder builder, Entity camera, float tickDelta, float p1, float p2,
                                      float p3, float p4, float p5) {
        VeloxParticles.render(particle, builder, camera, tickDelta, p1, p2, p3, p4, p5);
    }

    @Redirect(method = RENDER, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V"))
    private void velox$endLayer(Tessellator tessellator) {
        VeloxParticles.endLayer(tessellator);
    }
}
*///?}
