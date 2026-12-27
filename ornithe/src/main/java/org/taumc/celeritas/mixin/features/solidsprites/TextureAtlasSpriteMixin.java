package org.taumc.celeritas.mixin.features.solidsprites;

//? if >=1.7 <1.8 {
/*import net.minecraft.client.render.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.SolidSprites;

import java.util.List;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-24: looks at a sprite's pixels while the game still has them.
@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements SolidSprites.Source {
    @Shadow
    protected List frames;

    @Shadow
    public abstract boolean isAnimated();

    @Unique
    private boolean velox$solid;

    @Inject(method = "applyMipmaps(I)V", at = @At("HEAD"))
    private void velox$checkPixels(int levels, CallbackInfo ci) {
        velox$solid = false;
        if (!SolidSprites.ENABLED || this.isAnimated() || this.frames.size() != 1) return;
        int[][] frame = (int[][]) this.frames.get(0);
        velox$solid = frame != null && frame.length > 0 && frame[0] != null && SolidSprites.opaque(frame[0]);
    }

    @Override
    public boolean velox$isSolid() {
        return velox$solid;
    }
}
*///?}
