// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-21: vignette in the world pass (-Dvelox.shadedVignette=true).
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.ShadedVignette;

@Mixin(GameRenderer.class)
public abstract class VeloxShadedVignetteMixin {
    @Shadow
    private Minecraft minecraft;

    @Inject(method = "render(IFJ)V", at = @At("HEAD"), require = 0)
    private void velox$begin(int anaglyphPass, float tickDelta, long limitTime, CallbackInfo ci) {
        Minecraft game = this.minecraft;
        boolean wanted = game.options.fancyGraphics && !game.options.anaglyph && !game.options.fboEnable
                && (!game.options.hideGui || game.screen != null)
                && !org.taumc.velox.ornithe.ShadedWorld.addedLight()
                // The world border is drawn as added light, which has to be darkened afterwards.
                && !(game.world != null && game.getCamera() != null
                && game.world.getWorldBorder().getDistanceFrom(game.getCamera()) < game.options.viewDistance * 16);
        org.taumc.velox.ornithe.ShadedWorld.watch();

        if (ShadedVignette.begin(wanted, game.width, game.height)) {
            org.taumc.velox.ornithe.ShadedWorld.begin();
        }
    }

    @Inject(method = "render(IFJ)V", at = @At("RETURN"), require = 0)
    private void velox$end(int anaglyphPass, float tickDelta, long limitTime, CallbackInfo ci) {
        org.taumc.velox.ornithe.ShadedWorld.unwatch();
        org.taumc.velox.ornithe.ShadedWorld.end();
        ShadedVignette.end();
    }
}
*///?} else if >=1.7 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.ShadedVignette;
import org.taumc.velox.ornithe.ShadedWorld;

// This version sets its state with GL11 directly, which the OpenGL program cannot follow. An engine sees every call.
@Mixin(GameRenderer.class)
public abstract class VeloxShadedVignetteMixin {
    @Shadow
    private Minecraft minecraft;

    @Inject(method = "renderWorld(FJ)V", at = @At("HEAD"), require = 0)
    private void velox$begin(float tickDelta, long limitTime, CallbackInfo ci) {
        Minecraft game = this.minecraft;
        boolean wanted = ShadedVignette.engine != null && game.options.fancyGraphics && !game.options.anaglyph && !game.options.fboEnable
                && (!game.options.hideGui || game.screen != null) && !ShadedWorld.addedLight();
        ShadedWorld.watch();

        if (ShadedVignette.begin(wanted, game.width, game.height)) {
            ShadedWorld.begin();
        }
    }

    @Inject(method = "renderWorld(FJ)V", at = @At("RETURN"), require = 0)
    private void velox$end(float tickDelta, long limitTime, CallbackInfo ci) {
        ShadedWorld.unwatch();
        ShadedWorld.end();
        ShadedVignette.end();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxShadedVignetteMixin {
}
//?}
