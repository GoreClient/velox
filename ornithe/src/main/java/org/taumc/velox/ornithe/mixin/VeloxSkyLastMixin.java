// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-18: sky-last (-Dvelox.skyLast=true). Front end: not compiled here;
// Minecraft names checked against Feather 1.8.9 with tools/velox-platform-check.
package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.render.world.WorldRenderer;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.fullscreen.SkyLast;

// Draws the sky after opaque and cutout terrain instead of before it: the game's sky call in the world pass is skipped
// (its projection and modelview are kept), clouds drawn below cloud height wait with it, and both are drawn right after
// the cutout layer with depth range (1, 1) and the depth test on, so only pixels that terrain left empty get the sky.
// Assumes (well-known 1.8.9 behaviour, not checked against code): GameRenderer.render(IFJ)V (MCP renderWorldPass)
// calls WorldRenderer.renderSky(FI)V after setupFog(-1) under its own projection, then the four terrain layers through
// WorldRenderer.render(BlockLayer, D, I, Entity) in the order solid, cutout-mipped, cutout, translucent (ordinals 0-3),
// and renderClouds before terrain only when the camera is below cloud height. If the cutout call isn't found, the sky
// is drawn before translucent terrain; if neither is, the frame loses its sky and the feature turns itself off.
@Mixin(GameRenderer.class)
public abstract class VeloxSkyLastMixin {
    @Shadow
    private Minecraft minecraft;

    @Redirect(method = "render(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/world/WorldRenderer;renderSky(FI)V"), require = 0)
    private void velox$deferSky(WorldRenderer worldRenderer, float tickDelta, int anaglyphPass) {
        if (!SkyLast.active()) {
            worldRenderer.renderSky(tickDelta, anaglyphPass);
            return;
        }

        SkyLast.PROJECTION.clear();
        SkyLast.MODELVIEW.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, SkyLast.PROJECTION);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, SkyLast.MODELVIEW);
        SkyLast.deferSky(tickDelta, anaglyphPass);
    }

    // Clouds below the camera's cloud height are drawn before terrain, over the sky: with the sky deferred they wait too.
    @Inject(method = "renderClouds(Lnet/minecraft/client/render/world/WorldRenderer;FI)V", at = @At("HEAD"),
            cancellable = true, require = 0)
    private void velox$deferClouds(WorldRenderer worldRenderer, float tickDelta, int anaglyphPass, CallbackInfo ci) {
        if (SkyLast.deferCloudsIfSkyPending()) {
            ci.cancel();
        }
    }

    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/world/WorldRenderer;render(Lnet/minecraft/client/render/block/BlockLayer;DILnet/minecraft/entity/Entity;)I",
            ordinal = 2, shift = At.Shift.AFTER), require = 0)
    private void velox$skyAfterCutout(int anaglyphPass, float tickDelta, long limitTime, CallbackInfo ci) {
        this.velox$drawDeferredSky(false);
    }

    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/world/WorldRenderer;render(Lnet/minecraft/client/render/block/BlockLayer;DILnet/minecraft/entity/Entity;)I",
            ordinal = 3), require = 0)
    private void velox$skyBeforeTranslucent(int anaglyphPass, float tickDelta, long limitTime, CallbackInfo ci) {
        this.velox$drawDeferredSky(true);
    }

    @Inject(method = "render(IFJ)V", at = @At("RETURN"), require = 0)
    private void velox$skyMissed(int anaglyphPass, float tickDelta, long limitTime, CallbackInfo ci) {
        if (SkyLast.skyPending()) {
            SkyLast.abandon();
        }
    }

    @Unique
    private void velox$drawDeferredSky(boolean late) {
        if (!SkyLast.skyPending()) {
            return;
        }

        boolean clouds = SkyLast.cloudsPending();
        float tickDelta = SkyLast.tickDelta();
        int anaglyphPass = SkyLast.anaglyphPass();
        WorldRenderer worldRenderer = this.minecraft.worldRenderer;
        VeloxGameRendererInvoker self = (VeloxGameRendererInvoker) (Object) this;

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        SkyLast.PROJECTION.rewind();
        GL11.glLoadMatrix(SkyLast.PROJECTION);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        SkyLast.MODELVIEW.rewind();
        GL11.glLoadMatrix(SkyLast.MODELVIEW);

        self.velox$setupFog(-1, tickDelta);
        GlStateManager.enableDepthTest();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GL11.glDepthRange(1.0D, 1.0D);
        SkyLast.beginDraw();

        try {
            worldRenderer.renderSky(tickDelta, anaglyphPass);
        } finally {
            SkyLast.endDraw();
            GL11.glDepthRange(0.0D, 1.0D);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
        }

        SkyLast.drawn(late);

        if (clouds) {
            // renderClouds sets its own projection and puts the terrain projection back afterwards.
            self.velox$renderClouds(worldRenderer, tickDelta, anaglyphPass);
        }

        self.velox$setupFog(0, tickDelta);
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxSkyLastMixin {
}
//?}
