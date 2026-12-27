package org.taumc.celeritas.mixin.core;

import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkStatus;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkTrackerHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

//? if >=1.3 {
//@Mixin(net.minecraft.client.world.chunk.ClientChunkCache.class)
//?} else
@Mixin(net.minecraft.client.world.chunk.MultiplayerChunkCache.class)
public class MultiplayerChunkCacheMixin {
    //? if >=1.7 {
    /*@org.spongepowered.asm.mixin.Unique
    private final org.taumc.velox.terrain.LoadedChunkWindow<WorldChunk> velox$loaded =
        new org.taumc.velox.terrain.LoadedChunkWindow<>();

    @org.spongepowered.asm.mixin.injection.Redirect(method = "getChunk(II)Lnet/minecraft/world/chunk/WorldChunk;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Long2ObjectHashMap;get(J)Ljava/lang/Object;"),
            require = 0)
    private Object velox$lookup(net.minecraft.util.Long2ObjectHashMap map, long key) {
        WorldChunk hit = velox$loaded.get(key);
        return hit != null ? hit : map.get(key);
    }

    @Inject(method = "unloadChunk", at = @At("HEAD"), require = 0)
    private void velox$forget(int x, int z, CallbackInfo ci) {
        velox$loaded.record(x, z, null);
    }
    @Inject(method = "generateChunk", at = @At("HEAD"))
    private void velox$replace(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        velox$loaded.record(x, z, null);
    }
    *///?}

    @Shadow
    private World world;

    @Inject(method = "generateChunk", at = @At("RETURN"))
    private void afterLoadChunkFromPacket(int x, int z, CallbackInfoReturnable<WorldChunk> cir) {
        //? if >=1.7 {
        //velox$loaded.record(x, z, cir.getReturnValue());
        //?}
        ChunkTrackerHolder.get(this.world).onChunkStatusAdded(x, z, ChunkStatus.FLAG_ALL);
    }

    @Inject(method = "unloadChunk", at = @At("RETURN"))
    private void afterUnloadChunk(int x, int z, CallbackInfo ci) {
        ChunkTrackerHolder.get(this.world).onChunkStatusRemoved(x, z, ChunkStatus.FLAG_ALL);
    }
}
