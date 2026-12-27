// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: block-atlas cache hooks (-Dvelox.atlasCache=true). Front end:
// not compiled here; Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureAtlas;
import com.mojang.blaze3d.platform.TextureUtil;
import net.minecraft.client.resource.manager.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.startup.VeloxAtlasCache;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

// Assumes (well-known 1.8.9 behaviour, not checked against code): loadAndStitch reads each sprite's PNG with
// TextureUtil.readImage directly. If it doesn't, the redirect misses (require = 0) and F3 shows "0 cached / 0 decoded".
@Mixin(TextureAtlas.class)
public abstract class VeloxAtlasCacheMixin {
    @Shadow
    private int maxMipLevel;

    @Inject(method = "loadAndStitch(Lnet/minecraft/client/resource/manager/ResourceManager;)V", at = @At("HEAD"),
            require = 0)
    private void velox$beginAtlasCache(ResourceManager manager, CallbackInfo ci) {
        VeloxAtlasCache.begin(velox$packSet(this.maxMipLevel));
    }

    @Redirect(method = "loadAndStitch(Lnet/minecraft/client/resource/manager/ResourceManager;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/TextureUtil;readImage(Ljava/io/InputStream;)Ljava/awt/image/BufferedImage;"),
            require = 0)
    private BufferedImage velox$readImage(InputStream in) throws IOException {
        return VeloxAtlasCache.readImage(in, TextureUtil::readImage);
    }

    @Inject(method = "loadAndStitch(Lnet/minecraft/client/resource/manager/ResourceManager;)V", at = @At("RETURN"),
            require = 0)
    private void velox$endAtlasCache(ResourceManager manager, CallbackInfo ci) {
        VeloxAtlasCache.end();
    }

    // The pack set picks the cache file; records inside are keyed by content, so this only has to be stable.
    private static String velox$packSet(int mipLevel) {
        StringBuilder set = new StringBuilder("minecraft 1.8.9\nmipmap ").append(mipLevel);
        Minecraft mc = Minecraft.getInstance();

        if (mc != null && mc.options != null && mc.options.resourcePacks != null) {
            for (Object pack : (List<?>) mc.options.resourcePacks) {
                set.append("\npack ").append(pack);
            }
        }

        return set.toString();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxAtlasCacheMixin {
}
//?}
