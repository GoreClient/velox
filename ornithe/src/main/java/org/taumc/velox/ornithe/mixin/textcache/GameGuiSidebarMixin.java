package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: the scoreboard sidebar as a retained panel (-Dvelox.textCache,
// feature "textcache"): vanilla draws it once while its fill and text calls are recorded, and later frames replay
// those calls (same arguments, same order) until the scoreboard, the objective or the screen size changes, or a second
// has passed. Vanilla's sidebar is assumed to draw only with fill and TextRenderer.draw. Names: Feather 1.8.9
// GameGui.renderScoreboardObjective (MCP GuiIngame.renderScoreboard), GuiElement.fill (MCP Gui.drawRect; called
// unqualified, so the owner in the bytecode is GameGui (assumed); the GuiElement variant covers the other case),
// TextRenderer.draw(String, III) (MCP drawString), Window.getWidth/getHeight (MCP ScaledResolution.getScaledWidth/Height).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

@Mixin(GameGui.class)
public abstract class GameGuiSidebarMixin {
    @Unique
    private static final String SIDEBAR = "renderScoreboardObjective(Lnet/minecraft/scoreboard/ScoreboardObjective;Lnet/minecraft/client/render/Window;)V";

    @Shadow
    public abstract TextRenderer getTextRenderer();

    @Inject(method = SIDEBAR, at = @At("HEAD"), cancellable = true)
    private void velox$replaySidebar(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        if (VeloxTextCache.sidebarBegin(this.getTextRenderer(), objective, window.getWidth(), window.getHeight())) {
            ci.cancel();
        }
    }

    @Inject(method = SIDEBAR, at = @At("RETURN"))
    private void velox$recordedSidebar(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        VeloxTextCache.sidebarEnd(objective, window.getWidth(), window.getHeight());
    }

    @WrapOperation(method = SIDEBAR, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;fill(IIIII)V"))
    private void velox$recordFill(int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        VeloxTextCache.sidebarFill(x1, y1, x2, y2, color, original);
    }

    @WrapOperation(method = SIDEBAR, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiElement;fill(IIIII)V"))
    private void velox$recordFillGuiOwner(int x1, int y1, int x2, int y2, int color, Operation<Void> original) {
        VeloxTextCache.sidebarFill(x1, y1, x2, y2, color, original);
    }

    @WrapOperation(method = SIDEBAR, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderer;draw(Ljava/lang/String;III)I"))
    private int velox$recordText(TextRenderer renderer, String text, int x, int y, int color, Operation<Integer> original) {
        return VeloxTextCache.sidebarText(renderer, text, x, y, color, original);
    }
}
*///?}
