package org.taumc.velox.ornithe;

import java.util.List;
import net.minecraft.block.entity.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.XpOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.entity.decoration.PaintingEntity;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.entity.living.mob.hostile.boss.EnderDragonEntity;
import net.minecraft.entity.living.mob.hostile.boss.WitherEntity;
import net.minecraft.util.math.Box;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

/**
 * Velox: skips signs, chests, mobs, dropped items and the like in chunk sections that the terrain search found hidden
 * behind walls. Vanilla 1.8.9 does the same with its own section list. Left alone: players, anything with a name
 * (name tags show through walls), riders, beams and leashes. Off: -Dvelox.hiddenThings=false
 */
public final class HiddenThings {
    private static final boolean ENABLED = !"false".equals(System.getProperty("velox.hiddenThings"));
    private static final boolean STATS = Boolean.getBoolean("velox.hiddenThings.stats");
    /** Bounds of a list that must always be drawn. */
    private static final int[] UNBOUNDED = new int[0];
    private static int entities, lists, frames;

    private HiddenThings() {}

    public static void frame() {
        if (!STATS || ++frames < 500) return;
        System.out.println("Velox: skipped behind walls in 500 frames: " + entities + " entities, " + lists + " block entity lists");
        entities = lists = frames = 0;
    }

    public static boolean entity(Entity entity) {
        if (!ENABLED || entity.rider != null || entity.vehicle != null || entity.ignoreCameraFrustum || !known(entity)) return false;
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer == null || !renderer.velox$searched()) return false;
        Box box = entity./*? if >=1.8 {*//*getShape()*//*?} else {*/shape/*?}*/;
        if (renderer.isBoxVisible(box.minX - 1, box.minY - 1, box.minZ - 1, box.maxX + 1, box.maxY + 1, box.maxZ + 1)) return false;
        entities++;
        return true;
    }

    /** For the client: whether walls hide everything in this box. It decides itself what that means for players and names. */
    public static boolean walled(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (!ENABLED) return false;
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        return renderer != null && renderer.velox$searched() && !renderer.isBoxVisible(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static boolean known(Entity entity) {
        if (entity instanceof ItemEntity || entity instanceof XpOrbEntity || entity instanceof ItemFrameEntity
                || entity instanceof PaintingEntity) return !named(entity);
        if (entity instanceof MobEntity mob) {
            return !mob.isLeashed() && !(entity instanceof WitherEntity) && !(entity instanceof EnderDragonEntity)
                    //? if >=1.8
                    /*&& !(entity instanceof net.minecraft.entity.living.mob.hostile.GuardianEntity)*/
                    && !named(entity);
        }
        //? if >=1.8 {
        /*return entity instanceof net.minecraft.entity.living.ArmorStandEntity && !named(entity);
        *///?} else
        return false;
    }

    private static boolean named(Entity entity) {
        //? if >=1.8 {
        /*return entity.hasCustomName();
        *///?} else
        return entity instanceof MobEntity mob && mob.hasCustomName();
    }

    /** Bounds of a section's block entities as x, y, z, x, y, z. */
    public static int[] scan(List<BlockEntity> list) {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockEntity one : list) {
            Class<?> type = one == null ? null : one.getClass();
            if (type != SignBlockEntity.class && type != ChestBlockEntity.class && type != EnderChestBlockEntity.class
                    //? if >=1.8
                    /*&& type != BannerBlockEntity.class*/
                    && type != EnchantingTableBlockEntity.class && type != SkullBlockEntity.class) return UNBOUNDED;
            //? if >=1.8 {
            /*int x = one.getPos().getX(), y = one.getPos().getY(), z = one.getPos().getZ();
            *///?} else
            int x = one.x, y = one.y, z = one.z;
            box[0] = Math.min(box[0], x);
            box[1] = Math.min(box[1], y);
            box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x);
            box[4] = Math.max(box[4], y);
            box[5] = Math.max(box[5], z);
        }
        return box;
    }

    public static boolean list(CeleritasWorldRenderer renderer, int[] box) {
        if (box == UNBOUNDED || !renderer.velox$searched()
                || renderer.isBoxVisible(box[0] - 1, box[1] - 1, box[2] - 1, box[3] + 2, box[4] + 2, box[5] + 2)) return false;
        lists++;
        return true;
    }

    public static boolean enabled() { return ENABLED; }
}
