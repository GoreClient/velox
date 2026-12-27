package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.Block;
import net.minecraft.block.PistonBaseBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

@Mixin(PistonBaseBlock.class)
public abstract class PistonShapeMixin {
    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;minX:D", opcode = Opcodes.GETFIELD))
    private double velox$minX(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$minX() : own[0];
    }

    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;minY:D", opcode = Opcodes.GETFIELD))
    private double velox$minY(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$minY() : own[1];
    }

    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;minZ:D", opcode = Opcodes.GETFIELD))
    private double velox$minZ(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$minZ() : own[2];
    }

    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;maxX:D", opcode = Opcodes.GETFIELD))
    private double velox$maxX(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$maxX() : own[3];
    }

    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;maxY:D", opcode = Opcodes.GETFIELD))
    private double velox$maxY(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$maxY() : own[4];
    }

    @Redirect(method = {"getSprite(II)Lnet/minecraft/client/render/texture/Sprite;"}, at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonBaseBlock;maxZ:D", opcode = Opcodes.GETFIELD))
    private double velox$maxZ(PistonBaseBlock block) {
        double[] own = BlockThreads.shape((Block) (Object) this);
        return own == null ? ((BlockShapeAccessor) block).velox$maxZ() : own[5];
    }
}
*///?}
