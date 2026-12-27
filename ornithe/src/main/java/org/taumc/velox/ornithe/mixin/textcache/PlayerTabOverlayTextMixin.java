package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the tab list's sorted entries, names, header and footer from the
// text cache (-Dvelox.textCache, feature "textcache"). Vanilla still draws everything (skins, pings, hearts).
// Names: Feather 1.8.9 PlayerTabOverlay.render(I, Scoreboard, ScoreboardObjective) (MCP
// GuiPlayerTabOverlay.renderPlayerlist), getDisplayName(PlayerInfo) (MCP getPlayerName), fields header/footer,
// TextRenderer.split (MCP listFormattedStringToWidth); Guava Ordering.sortedCopy.

//? if >=1.8 {
/*import com.google.common.collect.Ordering;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

import java.util.List;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayTextMixin {
    @Unique
    private static final String RENDER = "render(ILnet/minecraft/scoreboard/Scoreboard;Lnet/minecraft/scoreboard/ScoreboardObjective;)V";

    @Shadow
    private Text header;

    @Shadow
    private Text footer;

    @SuppressWarnings("rawtypes")
    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/google/common/collect/Ordering;sortedCopy(Ljava/lang/Iterable;)Ljava/util/List;"))
    private List velox$cachedOrder(Ordering ordering, Iterable players, Operation<List> original) {
        return VeloxTextCache.tabSorted(ordering, players, original);
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/overlay/PlayerTabOverlay;getDisplayName(Lnet/minecraft/client/network/PlayerInfo;)Ljava/lang/String;"))
    private String velox$cachedName(PlayerTabOverlay overlay, PlayerInfo info, Operation<String> original) {
        return VeloxTextCache.tabName(overlay, info, original);
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
    private String velox$cachedHeaderFooter(Text text, Operation<String> original) {
        return VeloxTextCache.tabFormatted(text, this.header, this.footer, original);
    }

    @SuppressWarnings("rawtypes")
    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderer;split(Ljava/lang/String;I)Ljava/util/List;"))
    private List velox$cachedLines(TextRenderer renderer, String text, int width, Operation<List> original) {
        return VeloxTextCache.tabSplit(renderer, text, width, original);
    }
}
*///?}
