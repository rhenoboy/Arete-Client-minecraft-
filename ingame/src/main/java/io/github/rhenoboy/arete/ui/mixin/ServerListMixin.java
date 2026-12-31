package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.party.Lineup;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While you look for a server, your party stands next to the list. */
@Mixin(Screen.class)
abstract class ServerListMixin {
    @Unique
    private Lineup arete$lineup;

    //#if 26.4
    @Inject(method = "extractBackground", at = @At("RETURN"))
    private void arete$party(GuiGraphicsExtractor graphics, CallbackInfo info) {
        float mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
    //#else
    //$ @Inject(method = "extractBackground", at = @At("RETURN"))
    //$ private void arete$party(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
    //#endif
        if ((Object) this instanceof JoinMultiplayerScreen) {
            if (this.arete$lineup == null) {
                this.arete$lineup = new Lineup();
            }
            this.arete$lineup.besideList(graphics, mouseX, mouseY);
        }
    }
}
