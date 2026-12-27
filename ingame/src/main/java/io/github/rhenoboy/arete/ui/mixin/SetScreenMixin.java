package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.screen.AretePauseScreen;
import io.github.rhenoboy.arete.ui.screen.AreteTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Opens Arete's title screen and pause menu in place of Minecraft's. A screen of another mod stays as it is. */
//#if 26.2
@Mixin(net.minecraft.client.gui.Gui.class)
//#else
//$ @Mixin(Minecraft.class)
//#endif
abstract class SetScreenMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen arete$swap(Screen screen) {
        if (Minecraft.getInstance().isDemo() || screen == null) {
            return screen;
        }
        if (AreteUi.SETTINGS.title && screen.getClass() == TitleScreen.class) {
            return new AreteTitleScreen();
        }
        if (AreteUi.SETTINGS.pause && screen.getClass() == PauseScreen.class && ((PauseScreen) screen).showsPauseMenu()) {
            return new AretePauseScreen();
        }
        return screen;
    }

    @ModifyExpressionValue(method = "setScreen", at = @At(value = "NEW", target = "net/minecraft/client/gui/screens/TitleScreen"))
    private TitleScreen arete$title(TitleScreen screen) {
        return Minecraft.getInstance().isDemo() || !AreteUi.SETTINGS.title ? screen : new AreteTitleScreen();
    }
}
