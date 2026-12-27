// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: calls into GameRenderer's private fog and cloud passes for sky-last
// (-Dvelox.skyLast=true). Front end: not compiled here; names checked against Feather 1.8.9 with
// tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface VeloxGameRendererInvoker {
    @Invoker("renderFog")
    void velox$setupFog(int mode, float tickDelta);

    @Invoker("renderClouds")
    void velox$renderClouds(WorldRenderer worldRenderer, float tickDelta, int anaglyphPass);
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public interface VeloxGameRendererInvoker {
}
//?}
