package org.taumc.celeritas.mixin.velox;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: hooks for the S3TC block atlas (-Dvelox.compressedAtlas, off by
// default) in 1.8.9's TextureAtlas (MCP TextureMap): loadAndStitch is where the
// atlas is stitched and uploaded, bindAndTick binds it and ticks the animated sprites. Names checked against Ornithe
// Feather gen1 mappings for 1.8.9. Every injection is optional (require = 0). Front end: not compiled here.

//? if >=1.8 {
/*import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.resource.manager.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.atlas.VeloxCompressedAtlas;

@Mixin(TextureAtlas.class)
public abstract class VeloxCompressedAtlasMixin {
    @Inject(method = "loadAndStitch", at = @At("HEAD"), require = 0)
    private void velox$beginStitch(ResourceManager manager, CallbackInfo ci) {
        VeloxCompressedAtlas.beginStitch();
    }

    @Inject(method = "loadAndStitch", at = @At("TAIL"), require = 0)
    private void velox$compress(ResourceManager manager, CallbackInfo ci) {
        VeloxCompressedAtlas.endStitch(((Texture) (Object) this).getGlId());
    }

    @Inject(method = "bindAndTick", at = @At("HEAD"), require = 0)
    private void velox$beginAnimations(CallbackInfo ci) {
        VeloxCompressedAtlas.beginAnimations(((Texture) (Object) this).getGlId());
    }

    @Inject(method = "bindAndTick", at = @At("RETURN"), require = 0)
    private void velox$endAnimations(CallbackInfo ci) {
        VeloxCompressedAtlas.endAnimations();
    }
}
*///?}
