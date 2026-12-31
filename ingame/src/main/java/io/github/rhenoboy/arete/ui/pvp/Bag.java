package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What you have with you for a fight, and what you have to wait for. Only your own things. */
public final class Bag {
    private static final Item[] SUPPLIES = {Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.ENDER_PEARL, Items.END_CRYSTAL,
        Items.OBSIDIAN, Items.RESPAWN_ANCHOR, Items.GLOWSTONE, Items.WIND_CHARGE, Items.EXPERIENCE_BOTTLE, Items.COBWEB, Items.ARROW};
    /** As many as fit next to each other. */
    private static final int MOST = 6;
    private static final float STEP = 50;
    private static final int ROWS = 3;
    private static final float ROW = 40;

    private record Supply(ItemStack stack, String icon, int count) {
    }

    private record Wait(ItemStack stack, float left, float seconds) {
    }

    private Bag() {
    }

    private static List<Supply> supplies() {
        List<Supply> out = new ArrayList<>();
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return out;
        }
        var inventory = player.getInventory();
        int size = inventory.getContainerSize();
        for (Item item : SUPPLIES) {
            int count = 0;
            ItemStack first = null;
            for (int i = 0; i < size; i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.is(item)) {
                    first = first == null ? stack : first;
                    count += stack.getCount();
                }
            }
            if (first != null && out.size() < MOST) {
                out.add(new Supply(first, null, count));
            }
        }
        return out;
    }

    public static boolean noSupplies() {
        return supplies().isEmpty();
    }

    /** With at least a few, so one kind doesn't fill a card. */
    public static float wide() {
        int kinds = supplies().size();
        return (kinds == 0 ? 3 : Math.max(2, kinds)) * STEP + 16;
    }

    /** All kinds next to each other. At the right side of the screen they start at the right. */
    public static void drawSupplies(Canvas canvas, float w, float h, float side, boolean glass, int ink) {
        List<Supply> all = supplies();
        if (all.isEmpty()) {
            all = List.of(new Supply(null, "apple", 12), new Supply(null, "pearl", 16), new Supply(null, "crystal", 64));
        }
        float wide = all.size() * STEP + 16, x = (w - wide) * side + 8;
        if (glass) {
            canvas.pill(x - 8, 0, wide, h, Look.GLASS);
        }
        for (Supply each : all) {
            picture(canvas, each.stack, each.icon, x + 16, h / 2, 20, ink);
            text(canvas, String.valueOf(each.count), x + 28, h / 2, 14, glass, ink);
            x += STEP;
        }
    }

    private static List<Wait> waits() {
        List<Wait> out = new ArrayList<>();
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return out;
        }
        List<Item> seen = new ArrayList<>();
        // The nine at the bottom of the screen and the off hand
        for (int i = 0; i <= 9 && out.size() < ROWS; i++) {
            ItemStack stack = i < 9 ? player.getInventory().getItem(i) : player.getOffhandItem();
            if (stack.isEmpty() || stack.is(Items.SHIELD) || seen.contains(stack.getItem())) {
                continue;
            }
            float left = player.getCooldowns().getCooldownPercent(stack, 0);
            if (left > 0) {
                seen.add(stack.getItem());
                var own = stack.get(DataComponents.USE_COOLDOWN);
                int ticks = Fights.lasts(player.getCooldowns().getCooldownGroup(stack), own == null ? 20 : own.ticks());
                out.add(new Wait(stack, left, left * ticks / 20));
            }
        }
        return out;
    }

    public static boolean noWaits() {
        return waits().isEmpty();
    }

    /** One line for everything you can't use yet. */
    public static void drawWaits(Canvas canvas, float w, boolean glass, int ink) {
        List<Wait> all = waits();
        if (all.isEmpty()) {
            all = List.of(new Wait(null, 0.6f, 0.6f));
        }
        float y = 0;
        for (Wait each : all) {
            if (glass) {
                canvas.pill(0, y, w, 36, Look.GLASS);
            }
            picture(canvas, each.stack, "pearl", 22, y + 18, 20, ink);
            text(canvas, String.format(Locale.ROOT, "%.1f s", each.seconds), 40, y + 14, 14, glass, ink);
            float bar = w - 40 - 18;
            canvas.pill(40, y + 26, bar, 4, Look.fade(Look.TEXT, 0.25f));
            canvas.pill(40, y + 26, Math.max(4, bar * (1 - each.left)), 4, Look.GOLD);
            y += ROW;
        }
    }

    /** Your hits in a row. It jumps up a little with every hit. */
    public static void drawCombo(Canvas canvas, float w, float h, boolean glass, int ink) {
        int combo = Fights.combo();
        float left = combo == 0 ? 0.7f : Fights.comboLeft();
        String number = String.valueOf(combo == 0 ? 7 : combo);
        if (glass) {
            canvas.pill(0, 0, w, h, Look.GLASS);
        }
        float size = 22 + 7 * Fights.comboNew(), wide = canvas.textWidth(number, 22, Letters.WIDE);
        String word = io.github.rhenoboy.arete.ui.Words.get("arete.combo");
        float x = (w - wide - 7 - canvas.textWidth(word, 13, Letters.SEMI)) / 2;
        canvas.text(number, x + wide / 2, h / 2 - 3, size, Letters.WIDE, Look.GOLD, Canvas.Align.CENTER);
        text(canvas, word, x + wide + 7, h / 2 - 2, 13, glass, ink);
        canvas.pill(20, h - 8, w - 40, 3, Look.fade(Look.TEXT, 0.2f));
        canvas.pill(20, h - 8, Math.max(3, (w - 40) * left), 3, Look.GOLD);
    }

    private static void picture(Canvas canvas, ItemStack stack, String icon, float x, float y, float size, int ink) {
        if (stack == null) {
            canvas.icon(icon, x, y, size, ink);
        } else {
            canvas.item(stack, x, y, size);
        }
    }

    private static void text(Canvas canvas, String text, float x, float y, float size, boolean glass, int ink) {
        if (!glass) {
            canvas.text(text, x + 1.2f, y + 1.2f, size, Letters.SEMI, Look.fade(Look.PAGE, 0.75f), Canvas.Align.LEFT);
        }
        canvas.text(text, x, y, size, Letters.SEMI, ink, Canvas.Align.LEFT);
    }
}
