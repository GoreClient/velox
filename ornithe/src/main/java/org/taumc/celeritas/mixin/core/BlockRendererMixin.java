package org.taumc.celeritas.mixin.core;

//? if <1.8 {
import net.minecraft.client.render.block.BlockRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockRenderer.class)
public class BlockRendererMixin
        //? if >=1.7
        //implements org.taumc.celeritas.impl.extensions.BlockRendererExtension
{
    //? if >=1.7 {
    /*@org.spongepowered.asm.mixin.Unique
    private com.mojang.blaze3d.vertex.Tessellator velox$own;

    @Override
    public void velox$drawInto(com.mojang.blaze3d.vertex.Tessellator tesselator) {
        this.velox$own = tesselator;
    }

    // Velox: a worker thread draws into its own buffer.
    @Redirect(method = "*", at = @At(value = "FIELD", target = "Lcom/mojang/blaze3d/vertex/Tessellator;INSTANCE:Lcom/mojang/blaze3d/vertex/Tessellator;", opcode = org.objectweb.asm.Opcodes.GETSTATIC))
    private com.mojang.blaze3d.vertex.Tessellator velox$tesselator() {
        return this.velox$own != null ? this.velox$own : com.mojang.blaze3d.vertex.Tessellator.INSTANCE;
    }

    @Redirect(method = "*", at = @At(value = "FIELD", target = "Lnet/minecraft/block/AnvilBlock;currentRenderPart:I", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void velox$anvilPart(net.minecraft.block.AnvilBlock block, int part) {
        var own = org.taumc.velox.ornithe.BlockThreads.active ? org.taumc.velox.ornithe.BlockThreads.here() : null;
        if (own == null) {
            block.currentRenderPart = part;
        } else {
            own.anvilPart = part;
        }
    }
    *///?}

    @Redirect(method = { "tesselateWithMaxAmbientOcclusion", "tesselateWithMinAmbientOcclusion", "tessellateWithoutAmbientOcclusion" }, at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/block/BlockRenderer;fancyGraphics:Z"))
    private boolean applyFancyGraphicsUnconditionally() {
        return true;
    }
}
//?}