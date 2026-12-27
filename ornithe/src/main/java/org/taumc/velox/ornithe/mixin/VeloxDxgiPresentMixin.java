// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: RESEARCH, off by default (-Dvelox.dxgiPresent=true): presents
// through a flip-model DXGI swap chain instead of the GL swap (org.taumc.velox.platform.DxgiPresent). FPS may drop.
// Front end: not compiled here; names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxWindowState;
import org.taumc.velox.platform.DxgiPresent;

// Assumes (well-known 1.8.9 behaviour, not checked against code) that updateDisplay() is "Display.update(), then
// checkWindowResize()", and that every buffer swap goes through it (the game loop, loading screens, the full-screen
// toggle). LWJGL 2's Display.update() swaps and then pumps window messages; while DXGI presents, the messages are
// pumped first (Display.processMessages) and the GL swap is left out. If pumping isn't available, DXGI isn't used.
@Mixin(Minecraft.class)
public abstract class VeloxDxgiPresentMixin {
    @Redirect(method = "updateDisplay()V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;update()V"), require = 0)
    private void velox$present() {
        if (DxgiPresent.wanted() && VeloxWindowState.pumpMessages()) {
            Minecraft mc = (Minecraft) (Object) this;

            if (DxgiPresent.present(mc.width, mc.height, mc.options.vsync)) {
                return;
            }
        }

        Display.update();
    }

    // Display only notices a resize inside the Display.update() left out above, so follow the window's client size here.
    @Inject(method = "updateDisplay()V", at = @At("RETURN"), require = 0)
    private void velox$followResize(CallbackInfo ci) {
        if (!DxgiPresent.active()) {
            return;
        }

        Minecraft mc = (Minecraft) (Object) this;
        long size = DxgiPresent.resizeTo(mc.width, mc.height, VeloxWindowState.fullscreen());

        if (size >= 0) {
            ((VeloxMinecraftResizeInvoker) mc).velox$resize((int) (size >>> 32), (int) size);
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxDxgiPresentMixin {
}
//?}
