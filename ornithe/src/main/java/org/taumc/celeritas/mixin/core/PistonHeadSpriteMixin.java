package org.taumc.celeritas.mixin.core;

//? if >=1.7 <1.8 {
/*import net.minecraft.block.PistonHeadBlock;
import net.minecraft.client.render.texture.Sprite;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.velox.ornithe.BlockThreads;

// Set for a moment while the game thread draws a moving piston.
@Mixin(PistonHeadBlock.class)
public abstract class PistonHeadSpriteMixin {
    @Shadow private Sprite forcedSprite;

    @Redirect(method = "getSprite", at = @At(value = "FIELD", target = "Lnet/minecraft/block/PistonHeadBlock;forcedSprite:Lnet/minecraft/client/render/texture/Sprite;", opcode = Opcodes.GETFIELD))
    private Sprite velox$forced(PistonHeadBlock block) {
        // Read once: the game reads it twice, and the game thread may clear it in between.
        Sprite forced = this.forcedSprite;
        return forced == null || BlockThreads.active && BlockThreads.here() != null ? null : forced;
    }
}
*///?}
