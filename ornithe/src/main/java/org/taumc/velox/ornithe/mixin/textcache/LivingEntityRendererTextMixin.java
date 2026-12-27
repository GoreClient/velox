package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: nametags of living entities (players, armor-stand holograms)
// from the text cache (-Dvelox.textCache, feature "textcache"). Names: Feather 1.8.9 at 0e3815398
// LivingEntityRenderer.renderNameTag(LivingEntity, DDD) = m_9630009 (MCP RendererLivingEntity.renderName; unnamed in
// the feather head, so if build 28 leaves it unnamed this selector must become "m_9630009"). The call's owner is the
// erased type parameter, LivingEntity (assumed); the Entity-owner variant covers the other compiler choice. Whichever
// doesn't match is skipped (require = 0).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererTextMixin {
    @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/living/LivingEntity;getDisplayName()Lnet/minecraft/text/Text;"))
    private Text velox$cachedDisplayName(LivingEntity entity, Operation<Text> original) {
        return VeloxTextCache.displayName(entity, original);
    }

    @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getDisplayName()Lnet/minecraft/text/Text;"))
    private Text velox$cachedDisplayNameEntityOwner(Entity entity, Operation<Text> original) {
        return VeloxTextCache.displayName(entity, original);
    }

    @WrapOperation(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
    private String velox$cachedFormatted(Text text, Operation<String> original) {
        return VeloxTextCache.nameFormatted(text, original);
    }
}
*///?}
