package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: gives every tab-list entry a lazily created text-cache entry (its
// formatted name) for -Dvelox.textCache (feature "textcache").

//? if >=1.8 {
/*import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.velox.text.TextCacheEntry;
import org.taumc.velox.text.TextSlots;

@Mixin(PlayerInfo.class)
public abstract class PlayerInfoTextSlotsMixin implements TextSlots {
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
