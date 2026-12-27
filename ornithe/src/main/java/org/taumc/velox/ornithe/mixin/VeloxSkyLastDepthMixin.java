// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: sky-last, keeps the depth test on inside the late sky draw
// (-Dvelox.skyLast=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.fullscreen.SkyLast;

// The late sky relies on the depth test to stay behind terrain. If renderSky turns the test off for some part of the
// sky (not known without the game's code), that part keeps it on while the sky is drawn late. If renderSky never turns
// it off, this redirect simply matches nothing (require = 0).
@Mixin(WorldRenderer.class)
public abstract class VeloxSkyLastDepthMixin {
    @Redirect(method = "renderSky(FI)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;disableDepthTest()V"), require = 0)
    private void velox$keepDepthTest() {
        if (!SkyLast.drawing()) {
            GlStateManager.disableDepthTest();
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxSkyLastDepthMixin {
}
//?}
