// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: calls Minecraft's private onResolutionChanged(II)V (Feather build 28 name) for the DXGI present
// experiment (-Dvelox.dxgiPresent=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface VeloxMinecraftResizeInvoker {
    @Invoker("onResolutionChanged")
    void velox$resize(int width, int height);
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public interface VeloxMinecraftResizeInvoker {
}
//?}
