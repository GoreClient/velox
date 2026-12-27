package org.taumc.velox.ornithe.mixin.asyncchunks;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: off-thread chunk decode (-Dvelox.asyncChunkDecode): calls
// the chunk's own height-map rebuild (Feather 1.8.9 WorldChunk.populateHeightmap, MCP generateHeightMap, protected).

//? if >=1.8 {
/*import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(WorldChunk.class)
public interface WorldChunkInvoker {
    @Invoker("populateHeightmap")
    void velox$populateHeightmap();
}
*///?}
