package org.taumc.celeritas.mixin.velox;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the S3TC block atlas (-Dvelox.compressedAtlas, off by default)
// sees every sprite upload of 1.8.9's TextureUtil.upload(int[][], width, height, x,
// y, blur, clamp) (MCP uploadTextureMipmap): while the atlas is stitched it records the sprite rectangles, and while a
// compressed atlas ticks its animations it uploads the frame compressed instead. Otherwise vanilla runs unchanged.
// Names checked against Ornithe Feather gen1 mappings for 1.8.9. Optional (require = 0). Front end: not compiled here.

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.TextureUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.atlas.VeloxCompressedAtlas;

@Mixin(TextureUtil.class)
public abstract class VeloxCompressedAtlasUploadMixin {
    @Inject(method = "upload([[IIIIIZZ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private static void velox$upload(int[][] data, int width, int height, int x, int y, boolean blur, boolean clamp, CallbackInfo ci) {
        if (VeloxCompressedAtlas.onUpload(data, width, height, x, y)) {
            ci.cancel();
        }
    }
}
*///?}
