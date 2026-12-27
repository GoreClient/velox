package org.taumc.velox.ornithe.mixin.poselod;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: a living entity's main model through pose LOD (-Dvelox.poseLod,
// feature "poselod"). Names: Feather 1.8.9 LivingEntityRenderer.renderHand(LivingEntity, 6 floats) (MCP
// RendererLivingEntity.renderModel), Model.render(Entity, 6 floats) (MCP ModelBase.render).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.model.Model;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.entity.VeloxPoseLod;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererPoseMixin {
    @WrapOperation(method = "renderHand(Lnet/minecraft/entity/living/LivingEntity;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/Model;render(Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private void velox$posedModel(Model model, Entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw,
                                  float headPitch, float scale, Operation<Void> original) {
        VeloxPoseLod.render(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale, original);
    }
}
*///?}
