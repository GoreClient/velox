package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Block.class)
public interface BlockShapeAccessor {
    @Accessor("minX") double velox$minX();
    @Accessor("minY") double velox$minY();
    @Accessor("minZ") double velox$minZ();
    @Accessor("maxX") double velox$maxX();
    @Accessor("maxY") double velox$maxY();
    @Accessor("maxZ") double velox$maxZ();
    @Accessor("maxY") void velox$setMaxY(double value);
}
*///?}
