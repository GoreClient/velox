package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the score under player names without a new string per player
// per frame (-Dvelox.textCache, feature "textcache"). Vanilla builds `score + " " + objective.getDisplayName()`
// with a new StringBuilder (javac's string concatenation, assumed); this hands it one reused builder and returns the
// cached string when the characters are the same. Names: Feather 1.8.9 PlayerRenderer m_1456877 (MCP
// RenderPlayer.renderOffsetLivingLabel; unnamed in Feather).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererTextMixin {
    @Unique
    private static final String LABEL = "m_1456877(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDLjava/lang/String;FD)V";

    @Inject(method = LABEL, at = @At("HEAD"))
    private void velox$beginLabel(ClientPlayerEntity player, double x, double y, double z, String name, float scale, double distanceSq, CallbackInfo ci) {
        VeloxTextCache.beginBelowName(player);
    }

    @Inject(method = LABEL, at = @At("RETURN"))
    private void velox$endLabel(ClientPlayerEntity player, double x, double y, double z, String name, float scale, double distanceSq, CallbackInfo ci) {
        VeloxTextCache.endBelowName();
    }

    @WrapOperation(method = LABEL, at = @At(value = "NEW", target = "()Ljava/lang/StringBuilder;"))
    private StringBuilder velox$reusedBuilder(Operation<StringBuilder> original) {
        return VeloxTextCache.belowNameBuilder(original);
    }

    @WrapOperation(method = LABEL, at = @At(value = "INVOKE", target = "Ljava/lang/StringBuilder;toString()Ljava/lang/String;"))
    private String velox$cachedLabel(StringBuilder builder, Operation<String> original) {
        return VeloxTextCache.belowNameString(builder, original);
    }
}
*///?}
