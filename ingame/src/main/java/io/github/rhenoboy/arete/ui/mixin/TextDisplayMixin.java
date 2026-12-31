package io.github.rhenoboy.arete.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.rhenoboy.arete.ui.hud.Badge;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The logo in a name that a server lets float above a player. */
@Mixin(Display.TextDisplay.class)
abstract class TextDisplayMixin {
    @Shadow
    private Display.TextDisplay.CachedInfo clientDisplayCache;
    @Shadow
    private Display.TextDisplay.TextRenderState textRenderState;
    @Unique
    private boolean arete$logo;
    @Unique
    private int arete$looked = -1000;

    /** Minecraft keeps the lines, so they have to be made again when the logo comes or goes. Looks twice a second. */
    @Inject(method = "cacheDisplay", at = @At("HEAD"))
    private void arete$look(CallbackInfoReturnable<Display.TextDisplay.CachedInfo> info) {
        Display.TextDisplay self = (Display.TextDisplay) (Object) this;
        if (this.textRenderState == null || Math.abs(self.tickCount - this.arete$looked) < 10) {
            return;
        }
        this.arete$looked = self.tickCount;
        boolean logo = Badge.names(self, this.textRenderState.text());
        if (logo != this.arete$logo) {
            this.arete$logo = logo;
            this.clientDisplayCache = null;
        }
    }

    @ModifyExpressionValue(method = "cacheDisplay",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Display$TextDisplay$TextRenderState;text()Lnet/minecraft/network/chat/Component;"))
    private Component arete$logo(Component text) {
        return this.arete$logo ? Badge.before(text) : text;
    }
}
