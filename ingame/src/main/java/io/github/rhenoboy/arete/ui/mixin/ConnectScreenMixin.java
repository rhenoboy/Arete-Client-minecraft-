package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.Travel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
abstract class ConnectScreenMixin extends Screen {
    private static final float ARETE_CANCEL = 170;

    @Shadow private Component status;

    protected ConnectScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void arete$remember(Screen parent, Minecraft mc, ServerAddress address, ServerData server, boolean quick,
        TransferState transfer, CallbackInfo info) {
        Travel.to(server);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void arete$place(CallbackInfo info) {
        if (!AreteUi.SETTINGS.travel) {
            return;
        }
        float gui = Canvas.guiUnit();
        for (var child : this.children()) {
            if (child instanceof AbstractWidget cancel) {
                cancel.setMessage(Words.of("gui.cancel"));
                cancel.setRectangle(Math.round(ARETE_CANCEL * gui), Math.round(54 * gui),
                    this.width - Math.round((ARETE_CANCEL + Look.EDGE) * gui), this.height - Math.round((54 + Look.EDGE) * gui));
            }
        }
    }

    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        if (!AreteUi.SETTINGS.travel) {
            //#if 26.4
            super.extractBackground(graphics);
            //#else
            //$ super.extractBackground(graphics, mouseX, mouseY, delta);
            //#endif
            return;
        }
        Travel.draw(graphics, this.status, Travel.progress(this.status), ARETE_CANCEL);
    }

    @Redirect(method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void arete$statusIsInTheCorner(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color) {
        if (!AreteUi.SETTINGS.travel) {
            graphics.centeredText(font, text, x, y, color);
        }
    }
}
