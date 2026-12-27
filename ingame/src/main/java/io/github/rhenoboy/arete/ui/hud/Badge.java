package io.github.rhenoboy.arete.ui.hud;

import io.github.rhenoboy.arete.ui.AreteUi;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/** The Arete logo in front of the name of someone who plays with Arete. */
public final class Badge {
    private static final Component LOGO = Component.literal("\ue000\ue001").withStyle(Style.EMPTY.withColor(0xFFFFFF).withItalic(false)
        .withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("arete", "logo"))));

    private Badge() {
    }

    private static boolean uses(UUID player) {
        return player.equals(Minecraft.getInstance().getUser().getProfileId());
    }

    public static Component before(Component name, UUID player) {
        if (name == null || !AreteUi.SETTINGS.logo || !uses(player)) {
            return name;
        }
        return Component.empty().append(LOGO).append(name);
    }
}
