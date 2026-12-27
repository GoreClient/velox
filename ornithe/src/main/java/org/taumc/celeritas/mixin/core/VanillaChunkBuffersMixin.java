package org.taumc.celeritas.mixin.core;

//? if >=1.8 {
/*import net.minecraft.client.render.world.ChunkBufferBuilders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-24: the game still makes its own six sets of chunk buffers, 60 MiB of
// native memory that is never written to here. Keep all six, because a reload waits for them, but make them tiny.
@Mixin(ChunkBufferBuilders.class)
public class VanillaChunkBuffersMixin {
    @ModifyConstant(method = "<init>", constant = {@Constant(intValue = 2097152), @Constant(intValue = 131072), @Constant(intValue = 262144)}, require = 4)
    private int velox$tinyBuffer(int size) {
        return 256;
    }
}
*///?}
