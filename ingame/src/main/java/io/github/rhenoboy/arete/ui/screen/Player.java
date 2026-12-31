package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** You with your own skin, or somebody else. */
public final class Player {
    /** The body stands a bit to the side, like in the picture that the shadow is from. */
    private static final float BODY = -14;
    private static final double WAVE = 2.2;
    private static Supplier<PlayerSkin> skin;

    //#if 26.2
    private final net.minecraft.client.model.Model.Simple wide;
    private final net.minecraft.client.model.Model.Simple slim;
    //#else
    //$ private final net.minecraft.client.model.player.PlayerModel wide;
    //$ private final net.minecraft.client.model.player.PlayerModel slim;
    //#endif
    private final Supplier<PlayerSkin> looks;
    /** So that players next to each other do not breathe as one. */
    private final double ahead = Math.random() * 20;
    private float turn;
    private float look;
    private long waves = System.nanoTime();
    private long last = System.nanoTime();

    /** You. */
    public Player(Minecraft mc) {
        this(mc, Player::skin);
    }

    public Player(Minecraft mc, Supplier<PlayerSkin> looks) {
        this.looks = looks;
        var parts = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER);
        var slimParts = mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM);
        //#if 26.2
        this.wide = new net.minecraft.client.model.Model.Simple(parts, net.minecraft.client.renderer.rendertype.RenderTypes::entityTranslucent);
        this.slim = new net.minecraft.client.model.Model.Simple(slimParts, net.minecraft.client.renderer.rendertype.RenderTypes::entityTranslucent);
        //#else
        //$ this.wide = new net.minecraft.client.model.player.PlayerModel(parts, false);
        //$ this.slim = new net.minecraft.client.model.player.PlayerModel(slimParts, true);
        //#endif
    }

    private static PlayerSkin skin() {
        Minecraft mc = Minecraft.getInstance();
        if (skin == null) {
            skin = mc.getSkinManager().createLookup(mc.getGameProfile(), false);
        }
        return io.github.rhenoboy.arete.ui.wear.Skins.own(skin.get());
    }

    /** Raises a hand. */
    void wave() {
        this.waves = System.nanoTime();
    }

    /** Stands with both feet at floor, breathes and looks at the mouse. */
    public void draw(GuiGraphicsExtractor graphics, float middle, float floor, float height, float mouseX, float mouseY) {
        long now = System.nanoTime();
        float step = 1 - (float) Math.exp(-(now - this.last) / 220_000_000.0);
        this.last = now;
        float toTurn = Math.clamp((mouseX - middle) / 9, -48, 48);
        float toLook = Math.clamp((mouseY - floor + height * 0.85f) / 14, -24, 30);
        this.turn += (toTurn - this.turn) * step;
        this.look += (toLook - this.look) * step;

        PlayerSkin skin = this.looks.get();
        var model = skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
        this.pose(model.root(), now);
        float gui = Canvas.guiUnit();
        // The model is a bit less than 2 blocks high. There is room around it for the hand that waves
        float scale = height * gui / 1.875f;
        int x0 = Math.round((middle - height * 0.6f) * gui), x1 = Math.round((middle + height * 0.6f) * gui);
        int y1 = Math.round((floor + height * 0.06f) * gui), y0 = Math.round((floor - height * 1.3f) * gui);
        float pivot = -0.5f - (y1 - y0) / scale / 2 + 1 + height * 0.06f * gui / scale;
        graphics.skin(model, skin.body().texturePath(), scale, -4, BODY + this.turn * 0.25f, pivot, x0, y0, x1, y1);
    }

    private void pose(ModelPart body, long now) {
        double time = now / 1e9 + this.ahead;
        ModelPart head = body.getChild("head"), left = body.getChild("left_arm"), right = body.getChild("right_arm");
        head.yRot = (float) Math.toRadians(this.turn * 0.75f - BODY);
        head.xRot = (float) Math.toRadians(this.look);
        head.zRot = (float) (Math.sin(time * 0.6) * 0.025);
        float breath = (float) Math.sin(time * 1.7);
        left.zRot = -0.055f - 0.02f * breath;
        right.zRot = 0.055f + 0.02f * breath;
        left.xRot = (float) Math.sin(time * 1.1) * 0.045f;
        right.xRot = -left.xRot;
        double since = (now - this.waves) / 1e9;
        if (since < WAVE) {
            float up = (float) Math.clamp(Math.min(since, WAVE - since) / 0.35, 0, 1);
            up = up * up * (3 - 2 * up);
            right.zRot += up * (2.55f + 0.28f * (float) Math.sin(since * 10) - right.zRot);
        }
    }

    /** Your face in a round bubble on the dark edge. */
    static void bubble(Canvas canvas, float x, float y, float size, int ring) {
        float inside = size - 12;
        canvas.face(skin().body().texturePath(), x - inside / 2, y - inside / 2, inside);
        canvas.ring(x, y, size, 3, ring);
    }
}
