package org.taumc.velox.ornithe.mixin.glmirror;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: pauses the matrix mirror over the entity and block-entity pass,
// which pushes and pops around every entity (thousands of calls in a lobby), so the mirror costs nothing there
// (feature "glmirror"). Assumes the pass leaves both stacks as it found them; verify mode checks that.
// Names: Feather 1.8.9 WorldRenderer.renderEntities(Entity, Culler, float) (MCP RenderGlobal.renderEntities).

//? if >=1.8 {
/*import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxGlReadback;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMirrorMixin {
    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void velox$pauseMirror(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().pause();
    }

    @Inject(method = "renderEntities", at = @At("RETURN"))
    private void velox$resumeMirror(CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().resume();
    }
}
*///?}
