package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.rhenoboy.arete.ui.draw.MenuLetters;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Font.class)
abstract class FontMixin {
    @WrapMethod(method = "getGlyphSource")
    private GlyphSource arete$letters(FontDescription font, Operation<GlyphSource> original) {
        FontDescription instead = MenuLetters.instead(font);
        if (instead != null) {
            return new MenuLetters.Mixed(original.call(instead), original.call(font));
        }
        if (MenuLetters.isOurs(font)) {
            return new MenuLetters.Mixed(original.call(font), original.call(FontDescription.DEFAULT));
        }
        return original.call(font);
    }
}
