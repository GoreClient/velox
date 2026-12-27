package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: bumps the text cache's change stamps at the start of every
// handler that changes the scoreboard or the tab list (-Dvelox.textCache, feature "textcache"). Each handler
// runs once on the network thread (which re-schedules it) and once on the main thread; both bump, harmlessly.
// Names: Feather 1.8.9 ClientPlayNetworkHandler, handler names from the ClientPlayPacketHandler interface.

//? if >=1.8 {
/*import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.text.TextStamps;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerTextMixin {
    @Inject(method = { "handleScoreboardScore", "handleScoreboardObjective", "handleScoreboardDisplay" }, at = @At("HEAD"))
    private void velox$scoreboardChanged(CallbackInfo ci) {
        TextStamps.scoreboardChanged();
    }

    @Inject(method = "handleTeam", at = @At("HEAD"))
    private void velox$teamsChanged(CallbackInfo ci) {
        TextStamps.teamsChanged();
    }

    @Inject(method = { "handlePlayerInfo", "handleTabList" }, at = @At("HEAD"))
    private void velox$playersChanged(CallbackInfo ci) {
        TextStamps.playersChanged();
    }

    @Inject(method = { "handleLogin", "handlePlayerRespawn" }, at = @At("HEAD"))
    private void velox$worldChanged(CallbackInfo ci) {
        TextStamps.worldChanged();
    }
}
*///?}
