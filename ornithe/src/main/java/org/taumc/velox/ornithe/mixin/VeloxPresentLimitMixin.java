package org.taumc.velox.ornithe.mixin;

import com.mojang.blaze3d.platform.GLX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.velox.present.WindowTarget;

// While not every frame is shown (velox.presentCap), the game's window framebuffer is PresentLimiter's.
@Mixin(GLX.class)
public abstract class VeloxPresentLimitMixin {
    @ModifyVariable(method = "bindFramebuffer(II)V", at = @At("HEAD"), argsOnly = true, ordinal = 1, require = 0)
    private static int velox$window(int framebuffer) {
        return framebuffer == 0 ? WindowTarget.framebuffer : framebuffer;
    }
}
