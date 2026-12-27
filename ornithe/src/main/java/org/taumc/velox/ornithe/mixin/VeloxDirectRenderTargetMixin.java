// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: direct rendering, framebuffer side (-Dvelox.directRendering=true).
// Front end: not compiled here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.DirectRendering;

// On a direct frame, binding Minecraft's main framebuffer binds the window instead (framebuffer 0, same viewport), and
// the end-of-frame copy is skipped. Every caller goes through bindWrite, so nothing else needs to know. Other render
// targets (post-shader buffers, the entity outline buffer, the loading screen's) are untouched.
@Mixin(RenderTarget.class)
public abstract class VeloxDirectRenderTargetMixin {
    @Shadow
    public int viewWidth;

    @Shadow
    public int viewHeight;

    @Unique
    private boolean velox$isMainDirect() {
        if (!DirectRendering.direct()) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        return mc != null && (Object) this == mc.getRenderTarget();
    }

    @Inject(method = "bindWrite(Z)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void velox$bindWindow(boolean setViewport, CallbackInfo ci) {
        if (this.velox$isMainDirect()) {
            GLX.bindFramebuffer(GLX.GL_FRAMEBUFFER, 0);

            if (setViewport) {
                GlStateManager.viewport(0, 0, this.viewWidth, this.viewHeight);
            }

            ci.cancel();
        }
    }

    @Inject(method = "draw(II)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void velox$skipCopy(int width, int height, CallbackInfo ci) {
        if (this.velox$isMainDirect()) {
            ci.cancel();
        }
    }

    @Inject(method = "draw(IIZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void velox$skipCopyNoBlend(int width, int height, boolean disableBlend, CallbackInfo ci) {
        if (this.velox$isMainDirect()) {
            ci.cancel();
        }
    }

    // Something sampled the main framebuffer on a direct frame: it saw an old image. Counted for F3, not changed.
    @Inject(method = "bindRead()V", at = @At("HEAD"), require = 0)
    private void velox$staleRead(CallbackInfo ci) {
        if (this.velox$isMainDirect()) {
            DirectRendering.noteStaleRead();
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxDirectRenderTargetMixin {
}
//?}
