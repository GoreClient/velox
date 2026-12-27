package org.taumc.velox.ornithe.mixin.parallelentities;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: parallel entity records (-Dvelox.parallelEntities): the
// record fields on every entity (two ints; the frame is volatile and written last).

//? if >=1.8 {
/*import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.velox.entity.EntityRecordHolder;

@Mixin(Entity.class)
public abstract class EntityRecordMixin implements EntityRecordHolder {
    @Unique
    private volatile int velox$frame = -1;

    @Unique
    private int velox$brightness;

    @Override
    public int velox$recordFrame() {
        return this.velox$frame;
    }

    @Override
    public int velox$recordBrightness() {
        return this.velox$brightness;
    }

    @Override
    public void velox$setRecord(int frame, int brightness) {
        this.velox$brightness = brightness;
        this.velox$frame = frame;
    }
}
*///?}
