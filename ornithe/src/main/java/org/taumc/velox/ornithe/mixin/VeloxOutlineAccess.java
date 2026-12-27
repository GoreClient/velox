// Velox 1.8.9 compatibility for Gore, LGPL-3.0.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(WorldRenderer.class)
public interface VeloxOutlineAccess {
    @Invoker("shouldRenderEntityOutlines")
    boolean velox$shouldRenderEntityOutlines();
}
*///?}
