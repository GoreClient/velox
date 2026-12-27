package org.taumc.velox.ornithe.mixin;

//? if >=1.8 {
/*import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import org.taumc.velox.ornithe.FancyCloudBatch;

@Mixin(WorldRenderer.class)
public abstract class VeloxFancyCloudMixin {
    @Unique private FancyCloudBatch velox$clouds;

    @Inject(method = "renderFancyClouds(FI)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/GlStateManager;scalef(FFF)V", shift = At.Shift.AFTER),
            locals = LocalCapture.CAPTURE_FAILSOFT, cancellable = true, require = 0)
    private void velox$prepareClouds(float delta, int eye, CallbackInfo ci, float cameraY,
            Tessellator tess, BufferBuilder builder, float scale, float thickness, double time,
            double wrappedX, double wrappedZ, float height, int col, int row, Vec3d color,
            float red, float green, float blue, float r1, float g1, float b1, float r2,
            float g2, float b2, float r3, float g3, float b3, float uvScale, float u, float v,
            float x, float z, int cell, int span, float epsilon) {
        if (cell != 8 || span != 4 || uvScale != 1f/256f || builder.getClass() != BufferBuilder.class
                || tess.getClass() != Tessellator.class || ((Object)this).getClass() != WorldRenderer.class) return;
        if (velox$clouds == null) velox$clouds = new FancyCloudBatch();
        if (velox$clouds.prepare(eye, height, u, v, x, z, red, green, blue)) ci.cancel();
    }

    @Inject(method = "renderFancyClouds(FI)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()V"), require = 0)
    private void velox$recordCloudTile(float delta, int eye, CallbackInfo ci) {
        if (velox$clouds != null) velox$clouds.append(Tessellator.getInstance().getBuilder());
    }
}
*///?} else if >=1.7 {
/*import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.Tessellator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.world.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.FancyCloudBatch;

@Mixin(WorldRenderer.class)
public abstract class VeloxFancyCloudMixin {
    @Shadow private Minecraft minecraft;
    @Unique private FancyCloudBatch velox$clouds;

    @Inject(method = "renderFancyClouds(F)V", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glScalef(FFF)V", shift = At.Shift.AFTER), cancellable = true, require = 0)
    private void velox$prepareClouds(float delta, CallbackInfo ci, @Local(index = 12) float height,
            @Local(index = 16) float red, @Local(index = 17) float green, @Local(index = 18) float blue,
            @Local(index = 19) float u, @Local(index = 20) float v, @Local(index = 21) float uvScale,
            @Local(index = 22) float x, @Local(index = 23) float z, @Local(index = 24) int cell,
            @Local(index = 25) int span) {
        if (cell != 8 || span != 4 || uvScale != 1f/256f || this.minecraft.options.anaglyph) return;
        if (velox$clouds == null) velox$clouds = new FancyCloudBatch();
        if (velox$clouds.prepare(height, u, v, x, z, red, green, blue)) ci.cancel();
    }

    @Redirect(method = "renderFancyClouds(F)V", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/Tessellator;end()I"), require = 0)
    private int velox$recordCloudTile(Tessellator tesselator) {
        if (velox$clouds != null) velox$clouds.append(tesselator);
        return tesselator.end();
    }
}
*///?} else {
@org.spongepowered.asm.mixin.Pseudo
@org.spongepowered.asm.mixin.Mixin(targets = "org.taumc.velox.ornithe.mixin.NotOnThisVersion")
public abstract class VeloxFancyCloudMixin {}
//?}
