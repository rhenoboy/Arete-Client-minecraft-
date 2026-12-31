package io.github.rhenoboy.arete.ui.pvp;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** What stands in front of your eyes in a fight, and the color of a hit. */
public final class Sight {
    /** Minecraft's own picture with another red. Null when the player wants the normal one. */
    private static OverlayTexture own;
    private static int made;

    private Sight() {
    }

    /** Hypixel only allows what it names itself, and that is not a lower fire. */
    private static boolean strict() {
        var server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip.toLowerCase(Locale.ROOT).contains("hypixel");
    }

    public static void fire(PoseStack pose) {
        Pvp.Fire mine = Pvp.get().fire;
        if (mine.on && !strict()) {
            pose.translate(0, (mine.height - 1) * 0.5f, 0);
        }
    }

    public static float totem() {
        Pvp.Pop mine = Pvp.get().pop;
        return mine.on ? mine.size : 1;
    }

    /** Makes the picture between two frames, only after a change. */
    static void tick() {
        Pvp.Hurt mine = Pvp.get().hurt;
        // How see-through it is says how much stays of the skin itself
        int wanted = mine.on ? Look.fade(Pvp.ink(mine.ink) | 0xFF000000, 1 - Math.min(mine.strength, 0.95f)) : 0;
        if (wanted == made) {
            return;
        }
        made = wanted;
        var old = own;
        own = null;
        if (wanted != 0) {
            own = new OverlayTexture();
        }
        if (old != null) {
            old.close();
        }
    }

    public static int red(int red) {
        return made != 0 ? made : red;
    }

    public static OverlayTexture overlay() {
        return own;
    }
}
