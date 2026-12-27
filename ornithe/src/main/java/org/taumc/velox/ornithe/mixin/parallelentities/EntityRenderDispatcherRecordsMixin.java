package org.taumc.velox.ornithe.mixin.parallelentities;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: parallel entity records (-Dvelox.parallelEntities): the
// brightness read in EntityRenderDispatcher.render(Entity,F,Z)Z (MCP RenderManager.renderEntityStatic) comes from the
// worker's record when one is ready for this frame. Names: Feather 1.8.9, Entity.getLightLevel(F)I.

//? if >=1.8 {
/*import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.ornithe.entity.VeloxEntityRecords;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherRecordsMixin {
    @Redirect(method = "render(Lnet/minecraft/entity/Entity;FZ)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getLightLevel(F)I"))
    private int velox$recordedBrightness(Entity entity, float tickDelta) {
        return VeloxEntityRecords.brightness(entity, tickDelta);
    }
}
*///?}
