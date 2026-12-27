// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: GPU/CPU spans for particles, weather, hand, post shader, HUD and
// screens (-Dvelox.timings=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.timing.FramePasses;
import org.taumc.velox.timing.FramePasses.Pass;

// Weather and the hand have methods of their own (HEAD/RETURN). Particles are two calls in the world pass (lit, then
// the rest), timed as one span from before the first to after the second. The post shader, HUD and screen are timed
// around their calls in render(FJ)V. Assumes (well-known 1.8.9 behaviour, not checked against code) that the world
// pass, render(IFJ)V (MCP renderWorldPass), calls ParticleManager.renderLit then ParticleManager.render once each,
// and that render(FJ)V (MCP updateCameraAndRender) calls PostChain.process, GameGui.render and Screen.render.
@Mixin(GameRenderer.class)
public abstract class VeloxPassTimingGameRendererMixin {
    @Inject(method = "renderSnowAndRain(F)V", at = @At("HEAD"), require = 0)
    private void velox$weatherBegin(float tickDelta, CallbackInfo ci) {
        FramePasses.begin(Pass.WEATHER);
    }

    @Inject(method = "renderSnowAndRain(F)V", at = @At("RETURN"), require = 0)
    private void velox$weatherEnd(float tickDelta, CallbackInfo ci) {
        FramePasses.end(Pass.WEATHER);
    }

    @Inject(method = "renderItemInHand(FI)V", at = @At("HEAD"), require = 0)
    private void velox$handBegin(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.begin(Pass.HAND);
    }

    @Inject(method = "renderItemInHand(FI)V", at = @At("RETURN"), require = 0)
    private void velox$handEnd(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        FramePasses.end(Pass.HAND);
    }

    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/entity/particle/ParticleManager;renderLit(Lnet/minecraft/entity/Entity;F)V"), require = 0)
    private void velox$particlesBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.PARTICLES);
    }

    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/entity/particle/ParticleManager;render(Lnet/minecraft/entity/Entity;F)V",
            shift = At.Shift.AFTER), require = 0)
    private void velox$particlesEnd(CallbackInfo ci) {
        FramePasses.end(Pass.PARTICLES);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/PostChain;process(F)V"), require = 0)
    private void velox$postBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.POST);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/PostChain;process(F)V", shift = At.Shift.AFTER), require = 0)
    private void velox$postEnd(CallbackInfo ci) {
        FramePasses.end(Pass.POST);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GameGui;render(F)V"), require = 0)
    private void velox$hudBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.HUD);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GameGui;render(F)V", shift = At.Shift.AFTER), require = 0)
    private void velox$hudEnd(CallbackInfo ci) {
        FramePasses.end(Pass.HUD);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/Screen;render(IIF)V"), require = 0)
    private void velox$screenBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.SCREEN);
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/Screen;render(IIF)V", shift = At.Shift.AFTER), require = 0)
    private void velox$screenEnd(CallbackInfo ci) {
        FramePasses.end(Pass.SCREEN);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxPassTimingGameRendererMixin {
}
//?}
