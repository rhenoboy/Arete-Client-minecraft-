package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Quaternionf;

/**
 * A moving skin that only players with Arete see, see {@code wear/skins.py}. The body itself is drawn with it, see
 * {@link #of}; what this draws is the pink stone inside.
 */
final class OtherSkin implements Piece.Drawer {
    private static final int FRAMES = 24;
    private static final float TICKS = 2;

    private final Identifier[] wide = new Identifier[FRAMES];
    private final Identifier[] slim = new Identifier[FRAMES];

    OtherSkin(String name) {
        for (int i = 0; i < FRAMES; i++) {
            this.wide[i] = Frame.texture("skins/" + name + "/wide/" + i);
            this.slim[i] = Frame.texture("skins/" + name + "/slim/" + i);
        }
    }

    private Identifier now(float age, boolean slim) {
        return (slim ? this.slim : this.wide)[Math.floorMod((int) (age / TICKS), FRAMES)];
    }

    private static OtherSkin in(Map<Slot, Piece> pieces) {
        Piece piece = pieces.get(Slot.SKIN);
        return piece == null ? null : (OtherSkin) piece.drawer;
    }

    /** How to draw the body of this player, or null when they wear their normal skin. */
    static RenderType of(AvatarRenderState state) {
        OtherSkin skin = in(((Wear.Carrier) state).arete$look().pieces);
        return skin == null ? null
            : RenderTypes.entityTranslucent(skin.now(state.ageInTicks, state.skin.model() == PlayerModelType.SLIM));
    }

    /** The skin of your own hand, or the same one when you wear nothing special. */
    static Identifier hand(Identifier normal) {
        var player = Minecraft.getInstance().player;
        OtherSkin skin = in(Mine.wear().pieces());
        return skin == null || player == null ? normal : skin.now(player.tickCount, player.getSkin().model() == PlayerModelType.SLIM);
    }

    @Override
    public void draw(Frame frame) {
        float age = frame.age();
        frame.model().body.translateAndRotate(frame.stack());
        // Beats like a heart: twice quickly and then a pause
        float beat = (float) (Math.pow(Math.max(0, Math.sin(age * 0.16)), 6) + 0.6 * Math.pow(Math.max(0, Math.sin(age * 0.16 - 0.9)), 6));
        frame.stack().translate(0, (5.2f + 0.3f * (float) Math.sin(age * 0.06)) * Frame.PIXEL, 0);
        frame.stack().rotateAround(new Quaternionf().rotationY(age * 0.05f).rotateZ((float) Math.PI / 4), 0, 0, 0);
        float half = 1.15f + 0.22f * beat;
        int color = Model.color("glass_heart*");
        frame.paint(RenderTypes.entityCutout(Model.PALETTE), (pose, to) -> Model.box(pose, to, -half, -half, -half * 0.8f, half, half,
            half * 0.8f, color, -1, Frame.FULL_LIGHT));
        frame.paint(RenderTypes.eyes(Model.PALETTE), (pose, to) -> Model.box(pose, to, -half, -half, -half * 0.8f, half, half,
            half * 0.8f, color, Frame.glow(0.35f + 0.6f * beat), Frame.FULL_LIGHT));
    }
}
