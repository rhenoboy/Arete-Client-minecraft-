package io.github.rhenoboy.arete.ui.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Some mods write in the chat from a thread of their own, as Simple Voice Chat does when there is no
 * microphone. Measuring a letter that was not drawn before then stops the whole game. The menus draw with
 * Arete's letters, so Minecraft's own are often still unused at that point. The game's thread takes over.
 */
@Mixin(ChatComponent.class)
abstract class ChatMixin {
    @Shadow
    private void addMessageToDisplayQueue(GuiMessage message) {
        throw new AssertionError();
    }

    @Inject(method = "addMessageToDisplayQueue", at = @At("HEAD"), cancellable = true)
    private void arete$onGameThread(GuiMessage message, CallbackInfo done) {
        Minecraft game = Minecraft.getInstance();
        if (!game.isSameThread()) {
            game.execute(() -> addMessageToDisplayQueue(message));
            done.cancel();
        }
    }
}
