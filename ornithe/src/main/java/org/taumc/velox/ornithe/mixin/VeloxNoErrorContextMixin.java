// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: opt-in KHR_no_error context around the window's creation
// (-Dvelox.noErrorContext=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.PixelFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.platform.NoErrorContext;

// Assumes (well-known 1.8.9 behaviour, not checked against code) that initDisplay (MCP createDisplay) creates the window
// with Display.create(PixelFormat) and falls back to Display.create() on an LWJGLException, and that Pylon's Display
// creates a GLFW window there without resetting the window hints first. If Pylon resets them, the hint is lost and the
// first frame's log says "not granted". If creation fails with the hint, it is retried once without it here.
@Mixin(Minecraft.class)
public abstract class VeloxNoErrorContextMixin {
    @Redirect(method = "initDisplay()V", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/Display;create(Lorg/lwjgl/opengl/PixelFormat;)V"), require = 0)
    private void velox$createWindow(PixelFormat format) throws LWJGLException {
        boolean hinted = NoErrorContext.beforeCreate();

        try {
            Display.create(format);
        } catch (LWJGLException | RuntimeException e) {
            if (!hinted) {
                throw e;
            }

            NoErrorContext.createFailed(e);
            Display.create(format);
        } finally {
            NoErrorContext.afterCreate();
        }
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxNoErrorContextMixin {
}
//?}
