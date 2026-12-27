package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.AnvilBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

@Mixin(AnvilBlock.class)
public abstract class AnvilPartMixin {
    @Shadow public int currentRenderPart;

    @Redirect(method = "getSprite", at = @At(value = "FIELD", target = "Lnet/minecraft/block/AnvilBlock;currentRenderPart:I", opcode = Opcodes.GETFIELD))
    private int velox$part(AnvilBlock block) {
        BlockThreads.Local own = BlockThreads.active ? BlockThreads.here() : null;
        return own == null ? this.currentRenderPart : own.anvilPart;
    }
}
*///?}
