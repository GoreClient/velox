package org.taumc.velox.ornithe.mixin.tickfixes;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the item model lookup without a new Integer per item drawn
// (-Dvelox.tickFixes, feature "tickfixes"). Vanilla looks up modelCache.get(Integer.valueOf(index(item, meta)));
// the index (id << 16 | meta) is above the JDK's small-integer cache for every item but air, so each hotbar slot,
// inventory slot, dropped item and held item boxes once per frame. This hands vanilla the key object the map already
// holds; the lookup finds the same entry (IntBoxCache explains why this is exact).
// Names: Feather 1.8.9 ItemModelShaper.getModel(Item, I) (MCP ItemModelMesher.getItemModel), field modelCache (MCP
// simpleShapesCache). Assumed: the boxing is javac's Integer.valueOf(I) inside that method.

//? if >=1.8 {
/*import net.minecraft.client.render.item.ItemModelShaper;
import net.minecraft.client.resource.model.BakedModel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.tick.IntBoxCache;

import java.util.Map;

@Mixin(ItemModelShaper.class)
public abstract class ItemModelShaperBoxMixin {
    @Shadow
    @Final
    private Map<Integer, BakedModel> modelCache;

    @Unique
    private final IntBoxCache velox$boxes = new IntBoxCache();

    // @Redirect rather than @WrapOperation: it allocates nothing per call, which is the point here.
    @Redirect(method = "getModel(Lnet/minecraft/item/Item;I)Lnet/minecraft/client/resource/model/BakedModel;",
            at = @At(value = "INVOKE", target = "Ljava/lang/Integer;valueOf(I)Ljava/lang/Integer;", remap = false))
    private Integer velox$existingKey(int index) {
        return this.velox$boxes.box(this.modelCache, index);
    }
}
*///?}
