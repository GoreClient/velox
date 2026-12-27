package org.taumc.celeritas.mixin.core;

//? if >=1.8 {
/*import net.minecraft.client.render.world.RenderChunkStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-24: every world change also filled the game's own chunk grid (10,000
// objects at 12 chunks, 67,600 at 32) that nothing draws from. An empty grid, as on 1.7.10.
@Mixin(RenderChunkStorage.class)
public class VanillaChunkGridMixin {
    @Shadow
    protected int sizeX, sizeY, sizeZ;

    @Inject(method = "setViewDistance(I)V", at = @At("RETURN"))
    private void velox$emptyGrid(int viewDistance, CallbackInfo ci) {
        this.sizeX = 0;
        this.sizeY = 0;
        this.sizeZ = 0;
    }
}
*///?}
