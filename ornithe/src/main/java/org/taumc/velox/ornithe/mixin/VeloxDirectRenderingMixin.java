// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: direct rendering, game-loop side (-Dvelox.directRendering=true).
// Front end: not compiled here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.util.ScreenshotUtils;
import net.minecraft.client.gui.chat.ChatGui;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GLX;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.DirectRendering;
import org.taumc.velox.render.RenderScale;

import java.io.File;

// Decides each frame whether the world and HUD go straight to the window (see VeloxDirectRenderTargetMixin for the
// framebuffer side), and keeps F2 screenshots right: a screenshot reads the main framebuffer, which is stale after a
// direct frame, so it is taken on the next frame that keeps the framebuffer, just before that frame is copied out.
// Assumes (well-known 1.8.9 behaviour, not checked against code): runGame copies the main framebuffer with
// RenderTarget.draw(II)V near the end of each loop, and F2 calls ScreenshotUtils.saveScreenshot(File, int, int, RenderTarget) from
// handleGuiKeyBindings (MCP dispatchKeypresses) and passes the result to ChatGui.addMessage(Text).
@Mixin(Minecraft.class)
public abstract class VeloxDirectRenderingMixin {
    @Unique
    private static final Text VELOX_DEFERRED = new LiteralText("");

    @Inject(method = "runGame()V", at = @At("HEAD"), require = 0)
    private void velox$chooseFramebuffer(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        boolean postShader = mc.gameRenderer != null && mc.gameRenderer.getShader() != null;
        boolean outlines = mc.worldRenderer != null && mc.player != null && ((org.taumc.velox.ornithe.mixin.VeloxOutlineAccess) (Object) mc.worldRenderer).velox$shouldRenderEntityOutlines();
        DirectRendering.beginFrame(GLX.useFbo(), postShader, outlines, RenderScale.reducedNextWorldPass());
    }

    @Inject(method = "runGame()V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;draw(II)V"), require = 0)
    private void velox$deferredScreenshot(CallbackInfo ci) {
        Runnable screenshot = DirectRendering.takeScreenshotForThisFrame();

        if (screenshot != null) {
            screenshot.run();
        }
    }

    @Redirect(method = {"handleGuiKeyBindings()V", "tick()V"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/util/ScreenshotUtils;saveScreenshot(Ljava/io/File;IILcom/mojang/blaze3d/pipeline/RenderTarget;)Lnet/minecraft/text/Text;"),
            require = 0)
    private Text velox$screenshot(File dir, int width, int height, RenderTarget target) {
        if (!DirectRendering.lastFrameDirect()) {
            return ScreenshotUtils.saveScreenshot(dir, width, height, target);
        }

        Minecraft mc = (Minecraft) (Object) this;
        DirectRendering.deferScreenshot(() -> {
            Text message = ScreenshotUtils.saveScreenshot(dir, mc.width, mc.height, mc.getRenderTarget());

            if (mc.gui != null) {
                mc.gui.getChat().addMessage(message);
            }
        });
        return VELOX_DEFERRED;
    }

    // The deferred screenshot posts its own chat line; this one would be empty.
    @Redirect(method = {"handleGuiKeyBindings()V", "tick()V"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/chat/ChatGui;addMessage(Lnet/minecraft/text/Text;)V"), require = 0)
    private void velox$skipDeferredLine(ChatGui chat, Text message) {
        if (message != VELOX_DEFERRED) {
            chat.addMessage(message);
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxDirectRenderingMixin {
}
//?}
