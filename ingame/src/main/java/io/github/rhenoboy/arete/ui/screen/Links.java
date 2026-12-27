package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.AreteUi;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;

/** Screens of other mods. */
final class Links {
    private Links() {
    }

    static boolean hasMods() {
        return FabricLoader.getInstance().isModLoaded("modmenu");
    }

    /** The mod list of Mod Menu. */
    static Screen mods(Screen parent) {
        try {
            return (Screen) Class.forName("com.terraformersmc.modmenu.api.ModMenuApi")
                .getMethod("createModsScreen", Screen.class).invoke(null, parent);
        } catch (ReflectiveOperationException e) {
            AreteUi.LOG.warn("Could not open Mod Menu", e);
            return parent;
        }
    }
}
