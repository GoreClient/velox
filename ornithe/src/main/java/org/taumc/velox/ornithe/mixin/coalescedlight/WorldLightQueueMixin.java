package org.taumc.velox.ornithe.mixin.coalescedlight;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: coalesced client light updates (-Dvelox.coalescedLight, feature
// "coalescedlight"): the light check in World.setBlockState (MCP: `this.checkLight(pos)` inside the "checkLight"
// profiler section, run when the light opacity or emission changed) goes through Velox, which queues it on the client
// world. Server worlds (single player) call it directly. Names: Feather 1.8.9 World.setBlockState(BlockPos,BlockState,I)Z,
// World.checkLight(BlockPos)Z.

//? if >=1.8 {
/*import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.ornithe.light.VeloxLight;

@Mixin(World.class)
public abstract class WorldLightQueueMixin {
    @Redirect(method = "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;I)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;checkLight(Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean velox$queueLight(World world, BlockPos pos) {
        return VeloxLight.check(world, pos);
    }
}
*///?}
