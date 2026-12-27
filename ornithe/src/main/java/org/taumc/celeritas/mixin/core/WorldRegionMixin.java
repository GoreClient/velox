package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.entity.BlockEntity;
import net.minecraft.world.WorldRegion;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.WorldChunk;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

@Mixin(WorldRegion.class)
public abstract class WorldRegionMixin {
    @Redirect(method = "getBlockEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/WorldChunk;getBlockEntity(III)Lnet/minecraft/block/entity/BlockEntity;"))
    private BlockEntity velox$blockEntity(WorldChunk chunk, int x, int y, int z) {
        return BlockThreads.active && BlockThreads.here() != null ? BlockThreads.blockEntity(chunk, x, y, z) : chunk.getBlockEntity(x, y, z);
    }

    // Without a biome from the server the game works one out and keeps it in a list that is not made for two threads.
    @Redirect(method = "getBiome", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBiome(II)Lnet/minecraft/world/biome/Biome;"))
    private Biome velox$biome(World world, int x, int z) {
        if (!BlockThreads.active || BlockThreads.here() == null) {
            return world.getBiome(x, z);
        }
        int id = world.getChunkAt(x >> 4, z >> 4).getBiomes()[(z & 15) << 4 | x & 15] & 255;
        Biome biome = id == 255 ? null : Biome.byId(id);
        return biome == null ? Biome.PLAINS : biome;
    }
}
*///?}
