package org.taumc.celeritas.mixin.velox;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: frame pacing hooks in 1.8.9's game loop (Minecraft.runGame,
// MCP runGameLoop). Calls org.taumc.velox.pacing.VeloxFrameScheduler.
// Names checked against Ornithe Feather gen1 mappings for 1.8.9. Every injection is optional (require = 0), so a
// missed target only loses the feature.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.render.GameRenderer;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxWindowState;
import org.taumc.velox.pacing.VeloxFrameScheduler;

@Mixin(Minecraft.class)
public abstract class VeloxFrameLoopMixin {
    // Top of the loop: starts the frame for the timings.
    @Inject(method = "runGame", at = @At("HEAD"), require = 0)
    private void velox$beginFrame(CallbackInfo ci) {
        VeloxFrameScheduler.beginFrame();
    }

    // Skips the world and HUD while minimised, only with -Dvelox.skipRenderWhenMinimised=true. Ticking goes on.
    @Redirect(method = "runGame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;render(FJ)V"), require = 0)
    private void velox$maybeRender(GameRenderer renderer, float tickDelta, long nanoTime) {
        if (!VeloxFrameScheduler.skipRender()) {
            renderer.render(tickDelta, nanoTime);
        }
    }

    // Around the buffer swap (updateDisplay calls Display.update, which swaps and then polls input).
    @Inject(method = "runGame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateDisplay()V"), require = 0)
    private void velox$beforeSwap(CallbackInfo ci) {
        VeloxFrameScheduler.beforeSwap();
    }

    @Inject(method = "runGame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateDisplay()V", shift = At.Shift.AFTER), require = 0)
    private void velox$afterSwap(CallbackInfo ci) {
        VeloxFrameScheduler.afterSwap();
    }

    // Vanilla only calls Display.sync when its frame limit is below "unlimited"; Velox takes the number and waits
    // at the bottom of the loop instead (or lets vanilla sync with -Dvelox.limiter=false).
    @Redirect(method = "runGame", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;sync(I)V"), require = 0)
    private void velox$sync(int fps) {
        if (VeloxFrameScheduler.replacesVanillaSync()) {
            VeloxFrameScheduler.vanillaCap(fps);
        } else {
            Display.sync(fps);
        }
    }

    // Bottom of the loop: cap wait, frames-in-flight fence, then a fresh input poll for the next frame.
    @Inject(method = "runGame", at = @At("TAIL"), require = 0)
    private void velox$endFrame(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        boolean menuOrPaused = mc.world == null || mc.isPaused() || mc.screen instanceof GameMenuScreen;

        boolean poll = VeloxFrameScheduler.endFrame(VeloxWindowState.focused(), VeloxWindowState.minimised(),
                menuOrPaused, VeloxWindowState.refreshRate(), mc.options.vsync);

        if (poll) {
            VeloxWindowState.pollInput();
        }
    }
}
*///?}
