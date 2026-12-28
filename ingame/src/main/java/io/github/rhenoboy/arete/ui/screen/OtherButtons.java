package io.github.rhenoboy.arete.ui.screen;

import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Buttons that other mods hang on Minecraft's own menus, such as the one that starts a recording. Arete's menus first let
 * Minecraft make its menu, keep only these, and show them in Arete's look.
 */
final class OtherButtons {
    private static final float HIGH = 38;
    private static final float APART = 8;
    /** Minecraft's own buttons, which Arete's menus have already, and Mod Menu, because Arete has its own list of mods. */
    private static final List<String> KNOWN = List.of("menu.", "gui.", "options.", "title.", "narrator.", "multiplayer.", "arete.", "modmenu.");

    private OtherButtons() {
    }

    /** Which buttons in Minecraft's menu are from other mods. */
    static List<AbstractButton> of(List<? extends GuiEventListener> menu) {
        return menu.stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast).filter(OtherButtons::isOther).toList();
    }

    private static boolean isOther(AbstractButton button) {
        return !button.getMessage().getString().isBlank()
            && button.getMessage().getContents() instanceof TranslatableContents words && KNOWN.stream().noneMatch(words.getKey()::startsWith);
    }

    /** One below the other, their right sides at the same place. */
    static List<RoundButton> column(List<AbstractButton> others, float right, float top, float bottom) {
        int room = Math.max(0, (int) ((bottom - top + APART) / (HIGH + APART)));
        return IntStream.range(0, Math.min(room, others.size())).mapToObj(i -> {
            RoundButton button = new Other(others.get(i));
            float wide = button.wants();
            return button.place(right - wide, top + i * (HIGH + APART), wide, HIGH);
        }).toList();
    }

    /** Does what the button of the other mod does. */
    private static final class Other extends RoundButton {
        private final AbstractButton real;

        Other(AbstractButton real) {
            super(Style.SOFT, null, real.getMessage(), () -> false, () -> { });
            this.real = real;
            this.active = real.active;
        }

        @Override
        protected float size() {
            return 14;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.real.onPress(input);
        }
    }
}
