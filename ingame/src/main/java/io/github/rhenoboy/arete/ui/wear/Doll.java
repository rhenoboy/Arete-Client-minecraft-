package io.github.rhenoboy.arete.ui.wear;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** You on a screen, with your own skin. It also works without a world. */
public final class Doll {
    private static final float HIGH = 1.8f;
    private static Supplier<PlayerSkin> skin;

    /** What it wears. */
    public final Map<Slot, Piece> pieces = new EnumMap<>(Slot.class);
    /** What it does over and over, or null. */
    public Emote emote;
    /** Another skin than your own, or null. */
    public Skins.Skin other;
    /** Where the emote starts, so that not everybody does the same at the same time. */
    private final long start = System.nanoTime();
    private final float age = (float) (Math.random() * 1000);

    private static PlayerSkin skin() {
        Minecraft mc = Minecraft.getInstance();
        if (skin == null) {
            skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        }
        return Skins.own(skin.get());
    }

    /**
     * Draws it in the window from x, y in points. size: how high the body is. turn: in degrees, 0 looks at you.
     * down: how far below the middle of the window the middle of the body is.
     */
    public void draw(GuiGraphicsExtractor graphics, float x, float y, float w, float h, float size, float turn, float down) {
        float gui = Canvas.guiUnit(), scale = size * gui / HIGH;
        double time = (System.nanoTime() - this.start) / 1e9;
        AvatarRenderState state = new AvatarRenderState();
        state.entityType = EntityTypes.PLAYER;
        state.skin = this.other != null && this.other.look() != null ? this.other.look() : skin();
        state.boundingBoxWidth = 0.6f;
        state.boundingBoxHeight = HIGH;
        state.eyeHeight = 1.62f;
        state.speedValue = 1;
        state.ageInTicks = this.age + (float) (time * 20);
        state.bodyRot = 180 + turn;
        state.showHat = state.showJacket = state.showLeftSleeve = state.showRightSleeve = state.showLeftPants = state.showRightPants = true;
        Wear.Look look = ((Wear.Carrier) state).arete$look();
        look.pieces = new EnumMap<>(Slot.class);
        look.pieces.putAll(this.pieces);
        if (this.emote != null) {
            // A pause between two times
            float round = this.emote.seconds() + 0.7f;
            look.time = (float) (this.emote.loops() ? time : time % round);
            look.weight = this.emote.loops() ? 1 : Wear.weight(look.time, this.emote.seconds() - look.time);
            look.emote = look.weight > 0 ? this.emote : null;
        }
        int x0 = Math.round(x * gui), y0 = Math.round(y * gui), x1 = Math.round((x + w) * gui), y1 = Math.round((y + h) * gui);
        Quaternionf lean = new Quaternionf().rotateX((float) Math.toRadians(-6));
        graphics.entity(state, scale, new Vector3f(0, HIGH / 2 + down / size * HIGH, 0), new Quaternionf().rotateZ((float) Math.PI).mul(lean), lean,
            x0, y0, x1, y1);
    }
}
