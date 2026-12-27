package io.github.rhenoboy.arete.ui.mixin;

import java.util.Optional;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.Holder;
import net.minecraft.server.dialog.Dialog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PauseScreen.class)
public interface PauseScreenAccess {
    /** The buttons that a server or data pack adds to the pause menu. */
    @Invoker("getCustomAdditions")
    Optional<? extends Holder<Dialog>> arete$customAdditions();
}
