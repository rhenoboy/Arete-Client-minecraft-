package io.github.rhenoboy.arete.ui.hud;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.party.Social;
import io.github.rhenoboy.arete.ui.wear.Share;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** The Arete logo in front of the name of someone who plays with Arete. */
public final class Badge {
    private static final Component LOGO = Component.literal("\ue000\ue001").withStyle(Style.EMPTY.withColor(0xFFFFFF).withItalic(false)
        .withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("arete", "logo"))));

    private Badge() {
    }

    private static boolean uses(UUID player) {
        return player.equals(Minecraft.getInstance().getUser().getProfileId()) || Share.uses(player) || Social.plays(player);
    }

    public static Component before(Component name, UUID player) {
        if (name == null || !AreteUi.SETTINGS.logo || !uses(player)) {
            return name;
        }
        return Component.empty().append(LOGO).append(name);
    }

    /**
     * Many servers hide the real name and let another thing with the name on it float above the player. This is whether
     * that thing is the name of someone with Arete.
     */
    public static boolean names(Entity thing, Component text) {
        if (text == null || !AreteUi.SETTINGS.logo) {
            return false;
        }
        String said = null;
        for (Player player : thing.level().players()) {
            if (uses(player.getUUID()) && (thing.getVehicle() == player || isAbove(thing, player))) {
                said = said == null ? text.getString() : said;
                if (said.contains(player.getGameProfile().name())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isAbove(Entity thing, Player player) {
        double x = thing.getX() - player.getX(), y = thing.getY() - player.getY(), z = thing.getZ() - player.getZ();
        return x * x + z * z < 1 && y > -1 && y < 4;
    }

    public static Component before(Component text) {
        return Component.empty().append(LOGO).append(text);
    }
}
