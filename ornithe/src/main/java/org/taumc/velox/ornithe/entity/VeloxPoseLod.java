package org.taumc.velox.ornithe.entity;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: entity pose LOD for -Dvelox.poseLod (feature "poselod"),
// called from the poselod mixins around every Model.render of a living entity's main model and armor models.
//
// In fixed-function 1.8.9 a model's render is setAngles (the pose) followed by a walk over its parts, which is only
// matrix calls and glCallList of each part's compiled box list. For a far entity whose re-pose isn't due, this replays
// that walk from a display list captured at the last re-pose, and writes the captured angles and pivots back into the
// shared model's parts so layers that read them (held items, armor, skulls, arrows) see this entity's pose. The
// renderer's own work outside Model.render (position, body yaw, scale, texture, hurt flash, translucency) still runs
// every frame. Only exact vanilla classes are handled (mods' model subclasses may set GL state inside render, which a
// display list must not record); anything else, and anything near, is drawn as vanilla.
// Names: Feather 1.8.9 Model (MCP ModelBase: parts = boxList, isBaby = isChild, hasVehicle = isRiding), ModelPart
// (MCP ModelRenderer: rotationX/Y/Z = rotateAngle, pivotX/Y/Z = rotationPoint, visible = showModel, invisible =
// isHidden, compiled), HumanoidModel (MCP ModelBiped: sneaking = isSneak, aimingBow = aimedBow, right/leftHandItemId =
// heldItemRight/Left), PlayerModel, ArmorStandModel, ArmorStandArmorModel, ZombieModel, ZombieVillagerModel,
// SkeletonModel, LivingEntity.hurtTime/handSwinging/deathTime, Entity.time (MCP ticksExisted), Entity.vehicle/rider,
// Minecraft.getCamera/targetEntity/height/options, GameOptions.fov.

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.ArmorStandArmorModel;
import net.minecraft.client.render.model.entity.ArmorStandModel;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.model.entity.SkeletonModel;
import net.minecraft.client.render.model.entity.ZombieModel;
import net.minecraft.client.render.model.entity.ZombieVillagerModel;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import org.lwjgl.opengl.GL11;
import org.taumc.velox.VeloxDebugLines;
import org.taumc.velox.VeloxFrontendTuning;
import org.taumc.velox.entity.PoseListPool;
import org.taumc.velox.entity.PoseLod;
import org.taumc.velox.entity.PoseSlot;
import org.taumc.velox.entity.PoseSlotsHolder;

import java.util.List;

public final class VeloxPoseLod {
    private static final PoseListPool POOL = new PoseListPool(new PoseListPool.Lists() {
        @Override
        public int create() {
            return GL11.glGenLists(1);
        }

        @Override
        public void delete(int id) {
            GL11.glDeleteLists(id, 1);
        }
    }, VeloxFrontendTuning.POSE_LOD_MAX_LISTS, 5_000_000_000L);

    static {
        VeloxDebugLines.register(POOL::debugLine);
    }

    // True while a pose is being compiled into a display list: nothing may start another list then.
    private static boolean compiling;

    private static int ppuHeight = -1;
    private static float ppuFov = Float.NaN;
    private static double ppu;

    private VeloxPoseLod() {
    }

    private static boolean handled(Model model) {
        Class<?> c = model.getClass();
        return c == PlayerModel.class || c == HumanoidModel.class || c == ArmorStandModel.class || c == ArmorStandArmorModel.class
                || c == ZombieModel.class || c == ZombieVillagerModel.class || c == SkeletonModel.class;
    }

    // Replaces {@code model.render(entity, ...)} for living entities' main and armor models.
    @SuppressWarnings("rawtypes")
    public static void render(Model model, Entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw,
                              float headPitch, float scale, Operation<Void> original) {
        if (compiling || !(entity instanceof LivingEntity) || !(entity instanceof PoseSlotsHolder) || !handled(model)) {
            original.call(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
            return;
        }

        LivingEntity living = (LivingEntity) entity;
        Minecraft minecraft = Minecraft.getInstance();
        Entity camera = minecraft.getCamera();
        int interval;

        if (camera == null) {
            interval = PoseLod.EVERY_FRAME;
        } else {
            double dx = entity.x - camera.x, dy = entity.y - camera.y, dz = entity.z - camera.z;
            boolean near = entity == camera || living.hurtTime > 0 || living.handSwinging || living.deathTime > 0
                    || entity == minecraft.targetEntity || entity.vehicle == camera || entity.rider == camera;
            interval = PoseLod.intervalTicks(dx * dx + dy * dy + dz * dz, entity.height, pixelsPerUnit(minecraft), near);
        }

        if (interval == PoseLod.EVERY_FRAME) {
            POOL.countFull();
            original.call(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
            return;
        }

        List parts = model.parts;
        int count = parts.size();

        if (count > 64) {
            POOL.countFull();
            original.call(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
            return;
        }

        long visible = 0;
        boolean allCompiled = true;

        for (int i = 0; i < count; i++) {
            ModelPart part = (ModelPart) parts.get(i);

            if (part.visible && !part.invisible) {
                visible |= 1L << i;
            }

            allCompiled &= ((org.taumc.velox.ornithe.mixin.VeloxModelPartAccess) (Object) part).velox$compiled();
        }

        int key = (model.isBaby ? 1 : 0) | (model.hasVehicle ? 2 : 0) | (entity.isSneaking() ? 4 : 0);

        if (model instanceof HumanoidModel) {
            HumanoidModel humanoid = (HumanoidModel) model;
            key |= (humanoid.sneaking ? 8 : 0) | (humanoid.aimingBow ? 16 : 0)
                    | ((humanoid.rightHandItemId & 0xFF) << 8) | ((humanoid.leftHandItemId & 0xFF) << 16);
        }

        long now = System.nanoTime();
        POOL.maybeSweep(now);
        PoseSlot slot = ((PoseSlotsHolder) entity).velox$poseSlots().claim(model, visible, key, Float.floatToIntBits(scale));
        int tick = entity.time;

        if (!slot.due(tick, interval)) {
            restore(slot.parts, parts, count);
            GL11.glCallList(slot.listId());
            slot.used(now);
            POOL.countReplay();
            return;
        }

        // A part compiles its own display list on first render, which can't happen inside ours: draw as vanilla once.
        if (!allCompiled || !POOL.ensureList(slot, now)) {
            slot.invalidate();
            POOL.countFull();
            original.call(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
            return;
        }

        compiling = true;
        boolean done = false;
        GL11.glNewList(slot.listId(), GL11.GL_COMPILE);

        try {
            original.call(model, entity, limbSwing, limbSwingAmount, age, headYaw, headPitch, scale);
            done = true;
        } finally {
            GL11.glEndList();
            compiling = false;

            if (!done) {
                slot.invalidate();
            }
        }

        capture(slot.partsFor(count), parts, count);
        slot.captured(tick, now);
        GL11.glCallList(slot.listId());
        POOL.countCapture();
    }

    @SuppressWarnings("rawtypes")
    private static void capture(float[] out, List parts, int count) {
        for (int i = 0, o = 0; i < count; i++, o += PoseSlot.FLOATS_PER_PART) {
            ModelPart part = (ModelPart) parts.get(i);
            out[o] = part.rotationX;
            out[o + 1] = part.rotationY;
            out[o + 2] = part.rotationZ;
            out[o + 3] = part.pivotX;
            out[o + 4] = part.pivotY;
            out[o + 5] = part.pivotZ;
        }
    }

    @SuppressWarnings("rawtypes")
    private static void restore(float[] in, List parts, int count) {
        for (int i = 0, o = 0; i < count; i++, o += PoseSlot.FLOATS_PER_PART) {
            ModelPart part = (ModelPart) parts.get(i);
            part.rotationX = in[o];
            part.rotationY = in[o + 1];
            part.rotationZ = in[o + 2];
            part.pivotX = in[o + 3];
            part.pivotY = in[o + 4];
            part.pivotZ = in[o + 5];
        }
    }

    private static double pixelsPerUnit(Minecraft minecraft) {
        int height = minecraft.height;
        float fov = minecraft.options.fov;

        if (height != ppuHeight || fov != ppuFov) {
            ppuHeight = height;
            ppuFov = fov;
            ppu = PoseLod.pixelsPerUnit(height, fov);
        }

        return ppu;
    }
}
*///?}
