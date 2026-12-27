package org.taumc.velox.ornithe.light;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: coalesced client light updates (-Dvelox.coalescedLight, feature
// "coalescedlight"). Experimental.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.light.LightQueue;
import org.taumc.velox.text.TextCacheStats;

import java.util.function.LongConsumer;

// * Queues the client world's block-change light checks and runs them once per frame (before the world is rendered) and
//  * at the start of each client world tick. Render thread only (the client world is only touched there).
public final class VeloxLight {
    private static final boolean VERIFY = VeloxFrontendTuning.COALESCED_LIGHT == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final LightQueue QUEUE = new LightQueue();
    private static final TextCacheStats CHECKS = TextCacheStats.create("coalescedLight");
    private static final int[] BEFORE = new int[14];

    private static boolean draining;
    private static World drainWorld;
    private static long stable;

    private static final LongConsumer CHECK = packed -> {
        BlockPos pos = BlockPos.fromLong(packed);
        drainWorld.checkLight(pos);

        if (VERIFY) {
            verify(drainWorld, pos);
        }
    };

    static {
        VeloxDebugLines.register(VeloxLight::debugLine);
    }

    private VeloxLight() {
    }

    // Replaces {@code checkLight(pos)} in {@code World.setBlockState}: queued on the client world, direct elsewhere.
    public static boolean check(World world, BlockPos pos) {
        if (draining || !(world instanceof ClientWorld)) {
            return world.checkLight(pos);
        }

        QUEUE.add(world, pos.toLong());
        return true; // vanilla ignores the result here (assumed)
    }

    // Runs the queued checks (before the world is rendered, and at the start of the client world's tick).
    public static void drain() {
        if (draining) {
            return;
        }

        ClientWorld world = Minecraft.getInstance().world;
        draining = true;
        drainWorld = world;

        try {
            QUEUE.drain(world, CHECK);
        } finally {
            draining = false;
            drainWorld = null;
        }
    }

    // Verify (heuristic): a second check at the same position should change nothing around it if the first one settled.
    private static void verify(World world, BlockPos pos) {
        snapshot(world, pos, BEFORE);
        world.checkLight(pos);
        int[] after = new int[14];
        snapshot(world, pos, after);

        for (int i = 0; i < after.length; i++) {
            if (after[i] != BEFORE[i]) {
                CHECKS.check("light around " + pos.getX() + "," + pos.getY() + "," + pos.getZ() + " after a second check",
                        "unchanged", "changed at value " + i);
                return;
            }
        }

        stable++;
    }

    private static void snapshot(World world, BlockPos pos, int[] out) {
        int i = 0;

        for (int d = 0; d < 7; d++) {
            int dx = d == 1 ? 1 : d == 2 ? -1 : 0;
            int dy = d == 3 ? 1 : d == 4 ? -1 : 0;
            int dz = d == 5 ? 1 : d == 6 ? -1 : 0;
            BlockPos at = new BlockPos(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
            out[i++] = world.getLight(LightType.SKY, at);
            out[i++] = world.getLight(LightType.BLOCK, at);
        }
    }

    private static String debugLine() {
        String line = "Velox coalescedLight: " + QUEUE.drained() + " checks run, " + QUEUE.merged() + " merged, largest drain "
                + QUEUE.largestDrain();
        return VERIFY ? line + ", verify " + (stable + CHECKS.mismatches()) + " re-checks, " + CHECKS.mismatches() + " unsettled" : line;
    }
}
*///?}
