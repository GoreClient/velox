package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: gives every entity two lazily created text-cache entries (nametag
// and below-name score) for -Dvelox.textCache (feature "textcache").

//? if >=1.8 {
/*import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.velox.text.TextCacheEntry;
import org.taumc.velox.text.TextSlots;

@Mixin(Entity.class)
public abstract class EntityTextSlotsMixin implements TextSlots {
    @Unique
    private TextSlots.Holder velox$textHolder;

    @Override
    public TextCacheEntry velox$textSlot(int slot) {
        TextSlots.Holder holder = this.velox$textHolder;

        if (holder == null) {
            holder = this.velox$textHolder = new TextSlots.Holder();
        }

        return holder.get(slot);
    }
}
*///?}
