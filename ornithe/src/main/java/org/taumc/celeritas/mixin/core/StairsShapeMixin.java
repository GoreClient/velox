package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.StairsBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

// Set for a moment while the game thread looks for the part of a stair that the player points at.
@Mixin(StairsBlock.class)
public abstract class StairsShapeMixin {
    @Shadow private boolean isCorner;

    @Redirect(method = "updateShape", at = @At(value = "FIELD", target = "Lnet/minecraft/block/StairsBlock;isCorner:Z", opcode = Opcodes.GETFIELD))
    private boolean velox$corner(StairsBlock block) {
        return this.isCorner && (!BlockThreads.active || BlockThreads.here() == null);
    }
}
*///?}
