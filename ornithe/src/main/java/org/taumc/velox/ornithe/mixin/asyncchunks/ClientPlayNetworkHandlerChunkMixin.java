package org.taumc.velox.ornithe.mixin.asyncchunks;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: off-thread chunk decode (-Dvelox.asyncChunkDecode, feature
// "asyncchunks"). The chunk handlers run twice in 1.8.9: on the network thread, where vanilla only re-queues the
// packet for the main thread (MCP PacketThreadUtil.checkThreadAndEnqueue) and Velox starts the decode, and then on the
// main thread in packet order, where the chunk's update call (MCP Chunk.fillChunk) takes the decoded result. Names:
// Feather 1.8.9 ClientPlayNetworkHandler.handleWorldChunk/handleWorldChunks/handleLogin/handleRespawn,
// WorldChunk.update([BIZ)V.

//? if >=1.8 {
/*import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.LoginS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunkS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldChunksS2CPacket;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.chunk.VeloxChunkDecode;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerChunkMixin {
    @Unique
    private static final String SINGLE = "handleWorldChunk(Lnet/minecraft/network/packet/s2c/play/WorldChunkS2CPacket;)V";
    @Unique
    private static final String BULK = "handleWorldChunks(Lnet/minecraft/network/packet/s2c/play/WorldChunksS2CPacket;)V";
    @Unique
    private static final String UPDATE = "Lnet/minecraft/world/chunk/WorldChunk;update([BIZ)V";

    @Inject(method = SINGLE, at = @At("HEAD"))
    private void velox$single(WorldChunkS2CPacket packet, CallbackInfo ci) {
        VeloxChunkDecode.single(packet);
    }

    @Inject(method = BULK, at = @At("HEAD"))
    private void velox$bulk(WorldChunksS2CPacket packet, CallbackInfo ci) {
        VeloxChunkDecode.bulk(packet);
    }

    @Inject(method = { SINGLE, BULK }, at = @At("RETURN"))
    private void velox$end(CallbackInfo ci) {
        VeloxChunkDecode.end();
    }

    @Redirect(method = { SINGLE, BULK }, at = @At(value = "INVOKE", target = UPDATE))
    private void velox$fill(WorldChunk chunk, byte[] data, int mask, boolean full) {
        VeloxChunkDecode.fill(chunk, data, mask, full);
    }

    @Inject(method = "handleLogin(Lnet/minecraft/network/packet/s2c/play/LoginS2CPacket;)V", at = @At("RETURN"))
    private void velox$joined(LoginS2CPacket packet, CallbackInfo ci) {
        VeloxChunkDecode.worldChanged();
    }

    @Inject(method = "handlePlayerRespawn(Lnet/minecraft/network/packet/s2c/play/PlayerRespawnS2CPacket;)V", at = @At("RETURN"))
    private void velox$respawned(PlayerRespawnS2CPacket packet, CallbackInfo ci) {
        VeloxChunkDecode.worldChanged();
    }
}
*///?}
