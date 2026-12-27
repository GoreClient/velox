package org.taumc.velox.ornithe.mixin.poselod;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: armor models (and their enchantment-glint passes) through pose LOD
// (-Dvelox.poseLod, feature "poselod"). Each armor piece shows different parts of the same model, so each gets
// its own pose slot; the glint passes reuse the piece's slot in the same frame. Names: Feather 1.8.9 AbstractArmorLayer
// (MCP LayerArmorBase) renderArmor(LivingEntity, 7 floats, int) (MCP renderLayer), renderEnchantmentGlint(LivingEntity,
// Model, 7 floats) (MCP renderGlint), Model.render(Entity, 6 floats).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import net.minecraft.client.render.model.Model;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.entity.VeloxPoseLod;

@Mixin(AbstractArmorLayer.class)
public abstract class ArmorLayerPoseMixin {
    @WrapOperation(method = {
            "renderArmor(Lnet/minecraft/entity/living/LivingEntity;FFFFFFFI)V",
            "renderEnchantmentGlint(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/client/render/model/Model;FFFFFFF)V"
    }, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/Model;render(Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private void velox$posedArmor(Model model, Entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw,
                                  float headPitch, float scale, Operation<Void> original) {
        VeloxPoseLod.render(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale, original);
    }
}
*///?}
