package io.github.rhenoboy.arete.ui.mods;

import io.github.rhenoboy.arete.ui.AreteUi;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.gui.screens.Screen;

/** The settings screens of other mods. Mod Menu knows most of them, Sodium has pages for the mods around it. */
final class ModSettings {
    private static final String MENU = "com.terraformersmc.modmenu.ModMenu";
    private static final MethodHandle HAS = find("modmenu", MENU, "hasConfigScreen", boolean.class, String.class);
    private static final MethodHandle OPEN = find("modmenu", MENU, "getConfigScreen", Screen.class, String.class, Screen.class);
    private static final MethodHandle SODIUM = find("sodium", "net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen",
        "createScreen", Screen.class, Screen.class);

    private ModSettings() {
    }

    private static MethodHandle find(String mod, String type, String name, Class<?> back, Class<?>... with) {
        if (!FabricLoader.getInstance().isModLoaded(mod)) {
            return null;
        }
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName(type), name, MethodType.methodType(back, with));
        } catch (ReflectiveOperationException | LinkageError e) {
            AreteUi.LOG.warn("Can't open the settings of {}", mod, e);
            return null;
        }
    }

    private static boolean inMenu(ModContainer mod) {
        try {
            return HAS != null && OPEN != null && (boolean) HAS.invokeExact(mod.getMetadata().getId());
        } catch (Throwable e) {
            AreteUi.LOG.warn("Mod Menu does not know {}", mod.getMetadata().getId(), e);
            return false;
        }
    }

    private static boolean inSodium(ModContainer mod) {
        return SODIUM != null && (mod.getMetadata().getId().equals("sodium")
            || FabricLoader.getInstance().getEntrypointContainers("sodium:config_api_user", Object.class).stream()
                .anyMatch(one -> one.getProvider() == mod));
    }

    static boolean has(ModContainer mod) {
        return inMenu(mod) || inSodium(mod);
    }

    /** The parent when it does not work, so the player just stays where they are. */
    static Screen open(ModContainer mod, Screen parent) {
        try {
            Screen screen = inMenu(mod) ? (Screen) OPEN.invokeExact(mod.getMetadata().getId(), parent) : null;
            if (screen == null && inSodium(mod)) {
                screen = (Screen) SODIUM.invokeExact(parent);
            }
            return screen == null ? parent : screen;
        } catch (Throwable e) {
            AreteUi.LOG.warn("The settings of {} don't open", mod.getMetadata().getId(), e);
            return parent;
        }
    }
}
