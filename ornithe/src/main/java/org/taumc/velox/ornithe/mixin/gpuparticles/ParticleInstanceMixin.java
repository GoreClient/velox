package org.taumc.velox.ornithe.mixin.gpuparticles;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: GPU particles (-Dvelox.gpuParticles, feature "gpuparticles"):
// the base Particle.render (MCP EntityFX.renderParticle) records an instance instead of writing four vertices
// while Velox's layer loop is calling it. Names: Feather 1.8.9 Particle fields red/green/blue/alpha/scale/sprite/
// miscTexRow/miscTexColumn (MCP particleRed.../particleScale/particleIcon/particleTextureIndexX/Y; miscTexRow is taken
// to be the X (u) index because incrMiscTexRow is MCP nextTextureIndexX; verify mode checks this in game).
// The cancellable inject costs one small CallbackInfo object per base-quad particle per frame (Mixin's).

//? if >=1.8 {
/*import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.particle.VeloxParticles;

@Mixin(Particle.class)
public abstract class ParticleInstanceMixin {
    @Shadow
    protected int miscTexRow;

    @Shadow
    protected int miscTexColumn;

    @Shadow
    protected float scale;

    @Shadow
    protected float red;

    @Shadow
    protected float green;

    @Shadow
    protected float blue;

    @Shadow
    protected float alpha;

    @Shadow
    protected TextureAtlasSprite sprite;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void velox$instance(BufferBuilder builder, Entity camera, float tickDelta, float p1, float p2, float p3, float p4,
                                float p5, CallbackInfo ci) {
        if (VeloxParticles.capturing() && VeloxParticles.capture((Entity) (Object) this, builder, tickDelta, p1, p2, p3, p4, p5,
                this.miscTexRow, this.miscTexColumn, this.scale, this.sprite, this.red, this.green, this.blue, this.alpha)) {
            ci.cancel();
        }
    }
}
*///?}
