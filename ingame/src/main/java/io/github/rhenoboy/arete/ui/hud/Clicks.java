package io.github.rhenoboy.arete.ui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;

/** Counts how often you click in a second. */
public final class Clicks {
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<>();
    private static final ArrayDeque<Long> RIGHT = new ArrayDeque<>();

    private Clicks() {
    }

    public static void add(InputConstants.Key key) {
        var options = Minecraft.getInstance().options;
        if (options == null) {
            return;
        }
        if (key.getName().equals(options.keyAttack.saveString())) {
            LEFT.add(System.currentTimeMillis());
        }
        if (key.getName().equals(options.keyUse.saveString())) {
            RIGHT.add(System.currentTimeMillis());
        }
    }

    public static void tick() {
        long before = System.currentTimeMillis() - 1000;
        for (var clicks : java.util.List.of(LEFT, RIGHT)) {
            while (!clicks.isEmpty() && clicks.peek() < before) {
                clicks.poll();
            }
        }
    }

    static int left() {
        return LEFT.size();
    }

    static int right() {
        return RIGHT.size();
    }
}
