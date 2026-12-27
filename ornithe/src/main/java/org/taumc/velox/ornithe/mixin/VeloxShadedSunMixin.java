// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-22: is the sun in view (-Dvelox.shadedVignette=true).
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.ShadedWorld;

@Mixin(WorldRenderer.class)
public abstract class VeloxShadedSunMixin {
    @Inject(method = "renderSky(FI)V", at = @At("RETURN"), require = 0)
    private void velox$skyDone(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        ShadedWorld.skyDone(Minecraft.getInstance().world.getSunAngle(tickDelta));
    }
}
*///?} else if >=1.7 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.ShadedWorld;

@Mixin(WorldRenderer.class)
public abstract class VeloxShadedSunMixin {
    @Inject(method = "renderSky(F)V", at = @At("RETURN"), require = 0)
    private void velox$skyDone(float tickDelta, CallbackInfo ci) {
        ShadedWorld.skyDone(Minecraft.getInstance().world.getSunAngle(tickDelta));
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxShadedSunMixin {
}
//?}
