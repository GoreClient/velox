package org.taumc.velox.ornithe.mixin.glmirror;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: opens and closes the matrix mirror's window around 1.8.9's world
// pass and mirrors gluPerspective, which multiplies the projection with a direct GL call (feature "glmirror").
// Names: Feather 1.8.9 GameRenderer (MCP EntityRenderer): setupCamera(FI) = setupCameraTransform,
// render(IFJ) = renderWorldPass, renderClouds(WorldRenderer,F,I) = renderCloudsCheck, renderItemInHand(FI) = renderHand.

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.VeloxGlReadback;

@Mixin(GameRenderer.class)
public abstract class GameRendererMirrorMixin {
    // The camera setup starts by loading identities into both stacks, so everything before it is irrelevant.
    @Inject(method = "setupCamera", at = @At("HEAD"))
    private void velox$openMirror(float tickDelta, int anaglyphPass, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().beginWindow();
    }

    @Inject(method = "render(IFJ)V", at = @At("RETURN"))
    private void velox$closeMirror(int anaglyphPass, float tickDelta, long finishTimeNano, CallbackInfo ci) {
        VeloxGlReadback.matrixMirror().endWindow();
    }

    @WrapOperation(method = { "setupCamera", "render(IFJ)V", "renderClouds", "renderItemInHand" },
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", remap = false))
    private void velox$mirrorPerspective(float fovy, float aspect, float zNear, float zFar, Operation<Void> original) {
        original.call(fovy, aspect, zNear, zFar);
        VeloxGlReadback.matrixMirror().perspective(fovy, aspect, zNear, zFar);
    }
}
*///?}
