package org.taumc.velox.ornithe.mixin.tickfixes;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the ticking-chunk set rebuilt only when a player changed chunk or
// the view distance changed, and without duplicate squares (-Dvelox.tickFixes, feature "tickfixes"). The set ends
// up identical to vanilla's, including its iteration order (see TickingChunkSet). Vanilla's random light check at the
// end of the method is untouched, so the random sequence doesn't change.
// Names: Feather 1.8.9 World.purgeTickingChunks()V (MCP setActivePlayerChunksAndCheckLight), fields players and
// tickingChunks (MCP playerEntities, activeChunkSet), getChunkViewDistance()I (MCP getRenderDistanceChunks), ChunkPos,
// Entity.x/z. Assumed (from well-known 1.8.9 behaviour): the method clears tickingChunks once, then for each player
// computes floor(x / 16), floor(z / 16) and the distance, and loops dx, dz from -distance to distance adding new
// ChunkPos(dx + cx, dz + cz); getChunkViewDistance() is called nowhere else in it. Safe if an assumption is wrong:
// the loops are skipped only after vanilla's clear() was intercepted in the same call, so a missed clear wrap means
// vanilla rebuilds the set itself, and a missed distance wrap means vanilla's adds all find their pair already there.

//? if >=1.7 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.tick.VeloxTickHooks;
import org.taumc.velox.tick.TickingChunkSet;

import java.util.List;
import java.util.Set;

@Mixin(World.class)
public abstract class WorldTickingChunksMixin {
    @Shadow
    @Final
    public List<PlayerEntity> players;

    @Shadow
    protected Set<ChunkPos> tickingChunks;

    @Shadow
    protected abstract int getChunkViewDistance();

    @Unique
    private TickingChunkSet velox$tickingChunkSet;

    // True between the HEAD of purgeTickingChunks and its return, once the set is up to date.
    @Unique
    private boolean velox$tickingChunksDone;

    // True once vanilla's clear() was skipped in this call; only then are vanilla's square loops skipped.
    @Unique
    private boolean velox$clearSkipped;

    @Inject(method = "purgeTickingChunks", at = @At("HEAD"))
    private void velox$updateTickingChunks(CallbackInfo ci) {
        this.velox$tickingChunksDone = false;
        this.velox$clearSkipped = false;
        TickingChunkSet tracker = this.velox$tickingChunkSet;

        if (tracker == null) {
            tracker = this.velox$tickingChunkSet = new TickingChunkSet();
        }

        List<PlayerEntity> players = this.players;
        tracker.begin(this.getChunkViewDistance());

        for (int i = 0; i < players.size(); i++) {
            PlayerEntity player = players.get(i);
            tracker.addPlayer(player.x, player.z);
        }

        tracker.apply(this.tickingChunks, VeloxTickHooks.CHUNK_POS);
        this.velox$tickingChunksDone = true;
    }

    // The set is already up to date: vanilla's clear() would throw it away.
    @WrapOperation(method = "purgeTickingChunks", at = @At(value = "INVOKE", target = "Ljava/util/Set;clear()V"))
    private void velox$keepTickingChunks(Set<?> set, Operation<Void> original) {
        if (this.velox$tickingChunksDone) {
            this.velox$clearSkipped = true;
        } else {
            original.call(set);
        }
    }

    // A distance of -1 makes vanilla's square loops (dx from -d to d) run zero times.
    @WrapOperation(method = "purgeTickingChunks", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getChunkViewDistance()I"))
    private int velox$skipSquares(World world, Operation<Integer> original) {
        return this.velox$tickingChunksDone && this.velox$clearSkipped ? -1 : original.call(world);
    }

    @Inject(method = "purgeTickingChunks", at = @At("RETURN"))
    private void velox$tickingChunksBuilt(CallbackInfo ci) {
        this.velox$tickingChunksDone = false;
        this.velox$clearSkipped = false;
    }
}
*///?}
