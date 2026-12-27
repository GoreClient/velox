package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: gives every chat line a lazily created text-cache entry (its formatted
// string) for -Dvelox.textCache (feature "textcache").

//? if >=1.8 {
/*import net.minecraft.client.gui.chat.ChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.velox.text.TextCacheEntry;
import org.taumc.velox.text.TextSlots;

@Mixin(ChatMessage.class)
public abstract class ChatMessageTextSlotsMixin implements TextSlots {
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
