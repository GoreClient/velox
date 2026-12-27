// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: shows the GPU-preference consent screen in front of the title
// screen when the wrong-GPU check found the slower GPU (-Dvelox.gpuPreferenceWriter=true). Front end: not compiled
// here; names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.velox.ornithe.VeloxGpuPreferenceScreen;
import org.taumc.velox.platform.GpuPreference;

// The check runs when the render device starts, before the first title screen; if it ran later, the offer comes the
// next time the title screen opens. At most once per session; never after "Don't ask again".
@Mixin(Minecraft.class)
public abstract class VeloxGpuPreferenceMixin {
    @ModifyVariable(method = "openScreen(Lnet/minecraft/client/gui/screen/Screen;)V", at = @At("HEAD"),
            argsOnly = true, require = 0)
    private Screen velox$offerGpuPreference(Screen screen) {
        Minecraft mc = (Minecraft) (Object) this;

        if (screen instanceof TitleScreen && mc.runDir != null && GpuPreference.shouldPrompt(mc.runDir.toPath())) {
            GpuPreference.markAsked();
            return new VeloxGpuPreferenceScreen(screen, mc.runDir);
        }

        return screen;
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxGpuPreferenceMixin {
}
//?}
