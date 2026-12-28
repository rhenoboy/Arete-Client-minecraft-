package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Your own shield and totems, for the screen while you play. */
public final class Shield {
    public static final int RED = 0xFFFF6B5E;

    private Shield() {
    }

    private static ItemStack held(Player player) {
        return player.getOffhandItem().is(Items.SHIELD) ? player.getOffhandItem() : player.getMainHandItem();
    }

    public static boolean missing() {
        Player player = Minecraft.getInstance().player;
        return player == null || !held(player).is(Items.SHIELD);
    }

    /** Ready, up, or how long it is still broken. */
    public static void draw(Canvas canvas, float w, float h, boolean glass, int ink) {
        Player player = Minecraft.getInstance().player;
        float left = 0;
        boolean up = false;
        float seconds = 0;
        if (!missing()) {
            ItemStack shield = held(player);
            left = player.getCooldowns().getCooldownPercent(shield, 0);
            seconds = left * Fights.cooldown(player.getCooldowns().getCooldownGroup(shield)) / 20;
            up = player.isBlocking();
        }
        boolean broken = left > 0;
        int color = broken ? RED : up ? Look.GOLD : ink;
        if (glass) {
            canvas.pill(0, 0, w, h, Look.GLASS);
        }
        String text = broken ? String.format(Locale.ROOT, "%.1f s", seconds) : Words.get(up ? "arete.shield.up" : "arete.shield.ready");
        canvas.icon(broken ? "shield_broken" : "shield", 24, h / 2 - (broken ? 2 : 0), 20, color);
        float middle = h / 2 - (broken ? 3 : 0);
        if (!glass) {
            canvas.text(text, 43.2f, middle + 1.2f, 16, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), Canvas.Align.LEFT);
        }
        canvas.text(text, 42, middle, 16, Letters.SEMI, color, Canvas.Align.LEFT);
        if (broken) {
            // Fills up until you can use it again
            float bar = w - 42 - 18;
            canvas.pill(42, h - 9, bar, 4, Look.fade(Look.TEXT, 0.25f));
            canvas.pill(42, h - 9, Math.max(4, bar * (1 - left)), 4, RED);
        }
    }

    public static int totems() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return 3;
        }
        // The off hand is part of the inventory
        var inventory = player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            count += stack.is(Items.TOTEM_OF_UNDYING) ? stack.getCount() : 0;
        }
        return count;
    }
}
