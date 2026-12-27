package org.taumc.velox.ornithe.entity;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: parallel entity records (-Dvelox.parallelEntities, feature
// "parallelentities"). Experimental.

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.mob.hostile.SkeletonEntity;
import net.minecraft.entity.living.mob.hostile.ZombieEntity;
import net.minecraft.entity.living.mob.hostile.ZombiePigmanEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.entity.EntityRecordHolder;
import org.taumc.velox.entity.ParallelRecords;
import org.taumc.velox.text.TextCacheStats;

import java.util.Arrays;
import java.util.List;

// * Per-frame entity records computed on worker threads during the entity pass: the render brightness
//  * ({@code Entity.getLightLevel}, MCP {@code getBrightnessForRender}) that {@code EntityRenderDispatcher.render} (MCP
//  * {@code renderEntityStatic}) reads for each entity. The value depends only on the entity's position and eye height and on
//  * the world's light, none of which change while the frame's entities are drawn (packets and ticks run outside the render
//  * pass; the coalesced-light drain runs before it), so a worker's value equals the one vanilla would read (assumed;
//  * {@code verify} mode compares them). Workers read only between the start and the end of the entity pass.
//  *
//  * <p>Model poses are not computed off-thread: the models are shared by all entities of a renderer, and checking a
//  * precomputed pose would cost about as much as vanilla's {@code setAngles}; far poses are cached by pose LOD.</p>
public final class VeloxEntityRecords {
    private static final boolean VERIFY = VeloxFrontendTuning.PARALLEL_ENTITIES == VeloxFrontendTuning.CheckedMode.VERIFY;
    private static final ParallelRecords<Entity> WORKERS = new ParallelRecords<>(VeloxFrontendTuning.PARALLEL_ENTITIES_THREADS,
            "Velox entity records", VeloxEntityRecords::compute);
    private static final TextCacheStats STATS = TextCacheStats.create("parallelEntities");

    static {
        VeloxDebugLines.register(VeloxEntityRecords::debugLine);
    }

    private static Entity[] candidates = new Entity[256];
    private static int candidateCount;
    private static int frame;
    private static float frameTickDelta;
    private static boolean active;

    private VeloxEntityRecords() {
    }

    // Vanilla classes whose brightness is the base entity's (players, armor stands, zombies, pigmen, skeletons).
    private static boolean candidate(Entity entity) {
        Class<?> type = entity.getClass();
        return entity instanceof PlayerEntity || type == ArmorStandEntity.class || type == ZombieEntity.class
                || type == ZombiePigmanEntity.class || type == SkeletonEntity.class;
    }

    // At the start of {@code WorldRenderer.renderEntities}.
    public static void begin(float tickDelta) {
        ClientWorld world = Minecraft.getInstance().world;

        if (world == null || active) {
            return;
        }

        List<Entity> entities = world.entities;
        int n = 0;

        for (int i = 0, size = entities.size(); i < size; i++) {
            Entity entity = entities.get(i);

            if (candidate(entity)) {
                if (n == candidates.length) {
                    candidates = Arrays.copyOf(candidates, n * 2);
                }

                candidates[n++] = entity;
            }
        }

        candidateCount = n;
        frame++;
        frameTickDelta = tickDelta;
        active = true;
        WORKERS.begin(candidates, n, frame);
    }

    // At the end of {@code WorldRenderer.renderEntities}: no worker reads the world after this returns.
    public static void end() {
        if (!active) {
            return;
        }

        WORKERS.end();
        active = false;
        Arrays.fill(candidates, 0, candidateCount, null);
        candidateCount = 0;
    }

    private static void compute(Entity entity, int forFrame) {
        ((EntityRecordHolder) entity).velox$setRecord(forFrame, entity.getLightLevel(frameTickDelta));
    }

    // Replaces {@code entity.getLightLevel(tickDelta)} in {@code EntityRenderDispatcher.render}.
    public static int brightness(Entity entity, float tickDelta) {
        if (active && tickDelta == frameTickDelta) {
            EntityRecordHolder holder = (EntityRecordHolder) entity;

            if (holder.velox$recordFrame() == frame) {
                STATS.hit();
                int record = holder.velox$recordBrightness();

                if (VERIFY) {
                    int vanilla = entity.getLightLevel(tickDelta);

                    if (vanilla != record) {
                        STATS.check("brightness of " + entity.getClass().getName(), Integer.toHexString(record), Integer.toHexString(vanilla));
                        return vanilla;
                    }
                }

                return record;
            }
        }

        STATS.miss();
        return entity.getLightLevel(tickDelta);
    }

    private static String debugLine() {
        return STATS.debugLine() + " (records used / computed here), " + WORKERS.computed() + " computed by workers, "
                + WORKERS.failures() + " failed";
    }
}
*///?}
