package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: nametags of non-living entities from the text cache
// (-Dvelox.textCache, feature "textcache"). Names: Feather 1.8.9 EntityRenderer.renderNameTag(Entity, DDD)
// (MCP Render.renderName), Entity.getDisplayName (CommandSource family), Text.getFormattedString.

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererTextMixin {
    @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/Entity;DDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getDisplayName()Lnet/minecraft/text/Text;"))
    private Text velox$cachedDisplayName(Entity entity, Operation<Text> original) {
        return VeloxTextCache.displayName(entity, original);
    }

    @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/Entity;DDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
    private String velox$cachedFormatted(Text text, Operation<String> original) {
        return VeloxTextCache.nameFormatted(text, original);
    }
}
*///?}
