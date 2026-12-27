// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-21: state for the world's fragment program (-Dvelox.shadedVignette=true).
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import com.mojang.blaze3d.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.ShadedWorld;

@Mixin(GlStateManager.class)
public abstract class VeloxShadedStateMixin {
    @Inject(method = "activeTexture", at = @At("HEAD"))
    private static void velox$shadeActiveTexture(int name, CallbackInfo ci) {
        ShadedWorld.activeTexture(name);
    }

    @Inject(method = "enableTexture", at = @At("HEAD"))
    private static void velox$shadeEnableTexture(CallbackInfo ci) {
        ShadedWorld.texture(true);
    }

    @Inject(method = "disableTexture", at = @At("HEAD"))
    private static void velox$shadeDisableTexture(CallbackInfo ci) {
        ShadedWorld.texture(false);
    }

    @Inject(method = "enableFog", at = @At("HEAD"))
    private static void velox$shadeEnableFog(CallbackInfo ci) {
        ShadedWorld.fog(true);
    }

    @Inject(method = "disableFog", at = @At("HEAD"))
    private static void velox$shadeDisableFog(CallbackInfo ci) {
        ShadedWorld.fog(false);
    }

    @Inject(method = "fogMode", at = @At("HEAD"))
    private static void velox$shadeFogMode(int mode, CallbackInfo ci) {
        ShadedWorld.fogMode(mode);
    }

    @Inject(method = "enableBlend", at = @At("HEAD"))
    private static void velox$shadeEnableBlend(CallbackInfo ci) {
        ShadedWorld.blend(true);
    }

    @Inject(method = "disableBlend", at = @At("HEAD"))
    private static void velox$shadeDisableBlend(CallbackInfo ci) {
        ShadedWorld.blend(false);
    }

    @Inject(method = "blendFunc", at = @At("HEAD"))
    private static void velox$shadeBlendFunc(int src, int dst, CallbackInfo ci) {
        ShadedWorld.blendFunc(src, dst);
    }

    @Inject(method = "blendFuncSeparate", at = @At("HEAD"))
    private static void velox$shadeBlendFuncSeparate(int src, int dst, int srcAlpha, int dstAlpha, CallbackInfo ci) {
        ShadedWorld.blendFunc(src, dst);
    }

    @Inject(method = "popAttributes", at = @At("RETURN"))
    private static void velox$shadePopAttributes(CallbackInfo ci) {
        ShadedWorld.query();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxShadedStateMixin {
}
//?}
