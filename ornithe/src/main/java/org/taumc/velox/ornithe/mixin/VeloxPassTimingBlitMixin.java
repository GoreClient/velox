// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: a GPU/CPU span for the copy of the main framebuffer to the
// window (-Dvelox.timings=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.timing.FramePasses;
import org.taumc.velox.timing.FramePasses.Pass;

// Assumes (well-known 1.8.9 behaviour, not checked against code) that runGame copies the main framebuffer to the
// window with RenderTarget.draw(II)V once per loop. With -Dvelox.directRendering the copy is skipped and the span is ~0.
@Mixin(Minecraft.class)
public abstract class VeloxPassTimingBlitMixin {
    @Inject(method = "runGame()V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;draw(II)V"), require = 0)
    private void velox$blitBegin(CallbackInfo ci) {
        FramePasses.begin(Pass.BLIT);
    }

    @Inject(method = "runGame()V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;draw(II)V", shift = At.Shift.AFTER),
            require = 0)
    private void velox$blitEnd(CallbackInfo ci) {
        FramePasses.end(Pass.BLIT);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxPassTimingBlitMixin {
}
//?}
