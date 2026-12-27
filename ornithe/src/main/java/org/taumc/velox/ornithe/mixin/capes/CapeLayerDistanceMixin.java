package org.taumc.velox.ornithe.mixin.capes;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: capes skipped beyond -Dvelox.capeDistance blocks from the camera
// (feature "capes", R3-4; off unless the switch is above 0). Skipping a cape saves its texture bind (each cape is its
// own texture), the cape part's three rotations and render, and a matrix push and pop per player.
// Names: Feather 1.8.9 CapeLayer (MCP LayerCape). The hook is the layer's render(LivingEntity, 7 floats) method, which
// in CapeLayer is the bridge javac generates for the generic EntityRenderLayer.render and which LivingEntityRenderer
// calls for every layer; it is named in Feather, whereas the method it forwards to (ClientPlayerEntity, 7 floats) is
// m_6918000 and may be named differently in build 28. Parameter order (MCP doRenderLayer): entity, limb swing, limb
// swing amount, partial ticks, age, head yaw, head pitch, scale. Camera: Minecraft.getCamera() (MCP
// getRenderViewEntity); uninterpolated positions, so the edge moves by under a block per tick, which is invisible.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.entity.layer.CapeLayer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.entity.CapeDistance;

@Mixin(CapeLayer.class)
public abstract class CapeLayerDistanceMixin {
    @Inject(method = "render(Lnet/minecraft/entity/living/LivingEntity;FFFFFFF)V", at = @At("HEAD"), cancellable = true)
    private void velox$skipFarCape(LivingEntity player, float limbSwing, float limbSwingAmount, float partialTicks,
                                   float age, float headYaw, float headPitch, float scale, CallbackInfo ci) {
        Entity camera = Minecraft.getInstance().getCamera();

        if (camera == null || camera == player) {
            return;
        }

        if (!CapeDistance.global().draw(player.x - camera.x, player.y - camera.y, player.z - camera.z)) {
            ci.cancel();
        }
    }
}
*///?}
