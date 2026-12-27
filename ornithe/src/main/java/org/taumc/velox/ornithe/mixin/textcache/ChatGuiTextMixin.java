package org.taumc.velox.ornithe.mixin.textcache;

// Velox (a fork of Celeritas, LGPL-3.0), 2026-12-17: chat lines' formatted strings from the text cache, one per line
// (-Dvelox.textCache, feature "textcache"). Names: Feather 1.8.9 ChatGui.render(I) (MCP GuiNewChat.drawChat),
// ChatMessage.getText (MCP ChatLine.getChatComponent).

//? if >=1.8 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.gui.chat.ChatMessage;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.velox.ornithe.textcache.VeloxTextCache;

@Mixin(ChatGui.class)
public abstract class ChatGuiTextMixin {
    @WrapOperation(method = "render(I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatMessage;getText()Lnet/minecraft/text/Text;"))
    private Text velox$rememberLine(ChatMessage message, Operation<Text> original) {
        return VeloxTextCache.chatText(message, original);
    }

    @WrapOperation(method = "render(I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/text/Text;getFormattedString()Ljava/lang/String;"))
    private String velox$cachedLine(Text text, Operation<String> original) {
        return VeloxTextCache.chatFormatted(text, original);
    }
}
*///?}
