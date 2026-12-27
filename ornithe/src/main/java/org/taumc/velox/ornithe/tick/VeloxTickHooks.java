package org.taumc.velox.ornithe.tick;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: shared state for the "tickfixes" mixins (-Dvelox.tickFixes),
// kept out of the mixin classes so nothing depends on Mixin merging static initializers. Names: Feather 1.8.9
// ChunkPos(II) (MCP ChunkCoordIntPair).

//? if >=1.7 {
/*import net.minecraft.util.math.ChunkPos;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.tick.TickingChunkSet;

public final class VeloxTickHooks {
    // Creates vanilla's chunk positions for TickingChunkSet (a constructor reference: one instance, no capture).
    public static final TickingChunkSet.ChunkFactory<ChunkPos> CHUNK_POS = ChunkPos::new;

    static {
        VeloxDebugLines.register(TickingChunkSet::debugLine);
    }

    private VeloxTickHooks() {
    }
}
*///?}
