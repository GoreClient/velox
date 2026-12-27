package org.taumc.velox.ornithe.mixin.retainedhud;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: retained HUD status bars (-Dvelox.retainedHud, feature
// "retainedhud"). Names: Feather 1.8.9 GameGui.renderStatusBars (MCP GuiIngame.renderPlayerStats), fields
// ticks/displayHealth/lastHealth/lastHealthTime/lastHealthAnimationTime (MCP updateCounter/playerHealth/
// lastPlayerHealth/lastSystemTime/healthUpdateCounter; which long is which doesn't matter, both are keyed),
// GuiElement.drawTexture(IIIIII) (MCP Gui.drawTexturedModalRect; called on `this`, so the owner in the bytecode is
// assumed to be GameGui; the GuiElement variant covers the other case) and GuiElement.drawOffset (MCP zLevel).
// The mixin extends GuiElement (GameGui's superclass) to read the protected drawOffset field.

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.velox.ornithe.hud.VeloxHud;

@Mixin(GameGui.class)
public abstract class GameGuiStatusBarsMixin extends GuiElement {
    @Unique
    private static final String BARS = "renderStatusBars(Lnet/minecraft/client/render/Window;)V";

    @Shadow
    private int ticks;

    @Shadow
    private int displayHealth;

    @Shadow
    private int lastHealth;

    @Shadow
    private long lastHealthTime;

    @Shadow
    private long lastHealthAnimationTime;

    @Inject(method = BARS, at = @At("HEAD"), cancellable = true)
    private void velox$replayBars(Window window, CallbackInfo ci) {
        if (VeloxHud.begin((GameGui) (Object) this, window, this.ticks, this.displayHealth, this.lastHealth, this.lastHealthTime,
                this.lastHealthAnimationTime, this.drawOffset)) {
            ci.cancel();
        }
    }

    @Inject(method = BARS, at = @At("RETURN"))
    private void velox$recordedBars(Window window, CallbackInfo ci) {
        VeloxHud.end((GameGui) (Object) this, this.drawOffset);
    }

    @WrapOperation(method = BARS, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;drawTexture(IIIIII)V"))
    private void velox$recordTexture(GameGui gui, int x, int y, int u, int v, int width, int height, Operation<Void> original) {
        VeloxHud.texture(gui, x, y, u, v, width, height, original);
    }

    @WrapOperation(method = BARS, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiElement;drawTexture(IIIIII)V"))
    private void velox$recordTextureGuiOwner(GuiElement gui, int x, int y, int u, int v, int width, int height, Operation<Void> original) {
        VeloxHud.texture(gui, x, y, u, v, width, height, original);
    }
}
*///?}
