package org.taumc.velox.ornithe.mixin.parallelentities;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: parallel entity records (-Dvelox.parallelEntities): starts
// the workers at the start of the entity pass and stops them at its end (Feather 1.8.9
// WorldRenderer.renderEntities(Entity,Culler,F)V, MCP RenderGlobal.renderEntities). A pass that throws leaves the
// workers running until the next pass starts; they only read entity and world state.

//? if >=1.8 {
/*import net.minecraft.client.render.Culler;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.entity.VeloxEntityRecords;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererRecordsMixin {
    @Unique
    private static final String PASS = "renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V";

    @Inject(method = PASS, at = @At("HEAD"))
    private void velox$startRecords(Entity camera, Culler culler, float tickDelta, CallbackInfo ci) {
        VeloxEntityRecords.begin(tickDelta);
    }

    @Inject(method = PASS, at = @At("RETURN"))
    private void velox$stopRecords(Entity camera, Culler culler, float tickDelta, CallbackInfo ci) {
        VeloxEntityRecords.end();
    }
}
*///?}
