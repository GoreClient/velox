package org.taumc.velox.ornithe.mixin.poselod;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: gives every entity its pose slots for -Dvelox.poseLod (feature
// "poselod"), created on first use.

//? if >=1.8 {
/*import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.velox.entity.PoseSlots;
import org.taumc.velox.entity.PoseSlotsHolder;

@Mixin(Entity.class)
public abstract class EntityPoseSlotsMixin implements PoseSlotsHolder {
    @Unique
    private PoseSlots velox$poseSlots;

    @Override
    public PoseSlots velox$poseSlots() {
        PoseSlots slots = this.velox$poseSlots;
        return slots != null ? slots : (this.velox$poseSlots = new PoseSlots());
    }
}
*///?}
