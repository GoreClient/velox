package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.Block;
import net.minecraft.block.StemBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

@Mixin(StemBlock.class)
public abstract class StemShapeMixin {
    @Redirect(method = "updateShape", at = @At(value = "FIELD", target = "Lnet/minecraft/block/StemBlock;maxY:D", opcode = Opcodes.PUTFIELD))
    private void velox$setTop(StemBlock block, double value) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        if (own == null) {
            ((BlockShapeAccessor) block).velox$setMaxY(value);
        } else {
            own[4] = value;
        }
    }

    @Redirect(method = "updateShape", at = @At(value = "FIELD", target = "Lnet/minecraft/block/StemBlock;maxY:D", opcode = Opcodes.GETFIELD))
    private double velox$top(StemBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$maxY() : own[4];
    }
}
*///?}
