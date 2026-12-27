package org.taumc.celeritas.mixin.core;

//? if <1.8 {
import com.mojang.blaze3d.vertex.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.taumc.celeritas.impl.extensions.TessellatorExtension;

@Mixin(Tessellator.class)
public abstract class TessellatorMixin implements TessellatorExtension {
    @Shadow
    protected abstract void clear();

    @Shadow
    private int[] vertexBuffer;

    @Shadow
    private int vertexCount;

    @Shadow
    private boolean tesselating;

    @Override
    public int[] celeritas$getRawBuffer() {
        return vertexBuffer;
    }

    @Override
    public int celeritas$getVertexCount() {
        return vertexCount;
    }

    @Override
    public void celeritas$reset() {
        this.tesselating = false;
        this.clear();
    }
}
//?}