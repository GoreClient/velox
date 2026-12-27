// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: GPU/CPU spans for sky, clouds, entities and block entities
// (-Dvelox.timings=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.timing.FramePasses;
import org.taumc.velox.timing.FramePasses.Pass;

// Spans at the HEAD and RETURN of the world renderer's sky, cloud and entity methods. Sky drawn late by
// -Dvelox.skyLast and clouds drawn after it call the same methods, so they are counted too. Assumes (well-known
// 1.8.9 behaviour, not checked against code) that renderEntities swaps its profiler section to "blockentities"
// before drawing block entities; if it doesn't, the hook misses and "entities" covers block entities as well.
@Mixin(WorldRenderer.class)
public abstract class VeloxPassTimingWorldMixin {
    @Inject(method = "renderSky(FI)V", at = @At("HEAD"), require = 0)
    private void velox$skyBegin(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.begin(Pass.SKY);
    }

    @Inject(method = "renderSky(FI)V", at = @At("RETURN"), require = 0)
    private void velox$skyEnd(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.end(Pass.SKY);
    }

    @Inject(method = "renderClouds(FI)V", at = @At("HEAD"), require = 0)
    private void velox$cloudsBegin(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.begin(Pass.CLOUDS);
    }

    @Inject(method = "renderClouds(FI)V", at = @At("RETURN"), require = 0)
    private void velox$cloudsEnd(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.end(Pass.CLOUDS);
    }

    @Inject(method = "renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V",
            at = @At("HEAD"), require = 0)
    private void velox$entitiesBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.ENTITIES);
    }

    @Inject(method = "renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V",
            at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V",
                    args = "ldc=blockentities"), require = 0)
    private void velox$blockEntitiesBegin(CallbackInfo ci) {
        FramePasses.switchTo(Pass.ENTITIES, Pass.BLOCK_ENTITIES);
    }

    @Inject(method = "renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V",
            at = @At("RETURN"), require = 0)
    private void velox$entitiesEnd(CallbackInfo ci) {
        FramePasses.endEither(Pass.ENTITIES, Pass.BLOCK_ENTITIES);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxPassTimingWorldMixin {
}
//?}
