// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: mipmap half of the block-atlas cache (-Dvelox.atlasCache=true).
// Front end: not compiled here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.render.texture.TextureAtlasSprite;
import com.mojang.blaze3d.platform.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.velox.startup.VeloxAtlasCache;

// Outside an atlas load VeloxAtlasCache.mipmaps just calls the game's generator.
@Mixin(TextureAtlasSprite.class)
public abstract class VeloxSpriteMipmapCacheMixin {
    @Redirect(method = "applyMipmaps(I)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/TextureUtil;generateMipmaps(II[[I)[[I"),
            require = 0)
    private int[][] velox$generateMipmaps(int level, int width, int[][] data) {
        return VeloxAtlasCache.mipmaps(level, width, data, TextureUtil::generateMipmaps);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxSpriteMipmapCacheMixin {
}
//?}
