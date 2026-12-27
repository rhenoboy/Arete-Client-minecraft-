package io.github.rhenoboy.arete.ui.screen;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** You, with your own skin. */
final class Player {
    private static Supplier<PlayerSkin> skin;

    //#if 26.2
    private final net.minecraft.client.model.Model.Simple wide;
    private final net.minecraft.client.model.Model.Simple slim;
    //#else
    //$ private final net.minecraft.client.model.player.PlayerModel wide;
    //$ private final net.minecraft.client.model.player.PlayerModel slim;
    //#endif
    private float turn = 20;
    private float look;
    private long last = System.nanoTime();

    Player(Minecraft mc) {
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
        return skin.get();
    }

    /** Stands with both feet at floor and turns to the mouse. */
    void draw(GuiGraphicsExtractor graphics, float middle, float floor, float height, float mouseX, float mouseY) {
        long now = System.nanoTime();
        float step = 1 - (float) Math.exp(-(now - this.last) / 180_000_000.0);
        this.last = now;
        float toTurn = Math.clamp((mouseX - middle) / 9, -55, 55);
        float toLook = Math.clamp((floor - height * 0.85f - mouseY) / 30, -12, 12);
        this.turn += (toTurn - this.turn) * step;
        this.look += (toLook - this.look) * step;

        PlayerSkin skin = skin();
        var model = skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
        float gui = Canvas.guiUnit();
        // The model is 2 blocks high. There is room around it for when it turns
        float scale = height * gui / 2;
        int x0 = Math.round((middle - height * 0.4f) * gui), x1 = Math.round((middle + height * 0.4f) * gui);
        int y1 = Math.round(floor * gui), y0 = Math.round((floor - height * 1.12f) * gui);
        float pivot = -0.5f - (y1 - y0) / scale / 2 + 1;
        graphics.skin(model, skin.body().texturePath(), scale, this.look, this.turn, pivot, x0, y0, x1, y1);
    }

    /** Your face in a round bubble on the dark edge. */
    static void bubble(Canvas canvas, float x, float y, float size, int ring) {
        float inside = size - 12;
        canvas.face(skin().body().texturePath(), x - inside / 2, y - inside / 2, inside);
        canvas.ring(x, y, size, 3, ring);
    }
}
