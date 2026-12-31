package io.github.rhenoboy.arete.ui.pvp;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Smaller things in your own hands, so you see more of the fight. Other players don't see it. */
public final class Sizes {
    // Where Minecraft holds an item in front of you, in blocks
    private static final float SIDE = 0.56f;
    private static final float DOWN = -0.52f;
    private static final float AWAY = -0.72f;

    private Sizes() {
    }

    private static float of(ItemStack stack) {
        Pvp.Hands mine = Pvp.get().hands;
        if (stack.is(Items.SHIELD)) {
            return mine.shield;
        }
        if (stack.is(Items.TOTEM_OF_UNDYING)) {
            return mine.totem;
        }
        boolean weapon = stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS) || stack.is(Items.MACE)
            || stack.is(Items.TRIDENT) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW);
        return weapon ? mine.weapons : mine.other;
    }

    public static void apply(PoseStack pose, InteractionHand hand, ItemStack stack) {
        var player = Minecraft.getInstance().player;
        // A map stays as big as it is, or you can't read it
        if (!Pvp.get().hands.on || stack.isEmpty() || stack.has(DataComponents.MAP_ID) || player == null) {
            return;
        }
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        float size = of(stack), side = right ? SIDE : -SIDE;
        pose.translate(side, DOWN + Pvp.get().hands.height, AWAY);
        pose.scale(size, size, size);
        pose.translate(-side, -DOWN, -AWAY);
    }
}
