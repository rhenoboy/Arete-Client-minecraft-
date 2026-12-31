package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.RoundButton;
import io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;

/** The leader joined a server: a few seconds to say no, and then you go along. */
final class FollowScreen extends Screen {
    private static final float WIDE = 460;
    private static final float HIGH = 268;
    private static final long WAIT = 5_000;

    private final Screen parent;
    private final UUID leader;
    private final String server;
    private final long since = System.currentTimeMillis();

    FollowScreen(Screen parent, UUID leader, String server) {
        super(Words.of("arete.party.along"));
        this.parent = parent;
        this.leader = leader;
        this.server = server;
    }

    private float left() {
        return (this.minecraft.getWindow().getWidth() / Canvas.unitNow() - WIDE) / 2;
    }

    private float top() {
        return (this.minecraft.getWindow().getHeight() / Canvas.unitNow() - HIGH) / 2;
    }

    @Override
    protected void init() {
        float wide = (WIDE - 48 - 12) / 2, y = this.top() + HIGH - 24 - 52;
        this.addRenderableWidget(RoundButton.text(Style.SOFT, null, Words.of("arete.party.follow.stay"), this::onClose)
            .place(this.left() + 24, y, wide, 52));
        this.addRenderableWidget(RoundButton.text(Style.GOLD, null, Words.of("arete.party.follow.now"), () -> Together.go(this.server))
            .place(this.left() + 36 + wide, y, wide, 52));
    }

    @Override
    public void tick() {
        super.tick();
        if (!Together.isAt(this.leader, this.server)) {
            this.onClose();
        } else if (System.currentTimeMillis() - this.since > WAIT) {
            Together.go(this.server);
        }
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            float x = this.left() + WIDE / 2, y = this.top();
            canvas.round(this.left(), y, WIDE, HIGH, Look.ROUND, Look.PAGE);
            Faces.draw(canvas, this.leader, x, y + 54, 60, Look.PAGE);
            String line = Words.get("arete.party.follow", Names.name(this.leader));
            canvas.text(canvas.fit(line, 20, Letters.SEMI, WIDE - 48), x, y + 108, 20, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
            canvas.text(canvas.fit(this.server, 15, Letters.SEMI, WIDE - 48), x, y + 136, 15, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
            long left = Math.max(1, (WAIT - System.currentTimeMillis() + this.since + 999) / 1000);
            canvas.text(Words.get("arete.party.follow.in", left), x, y + 164, 14, Letters.SEMI, Look.GOLD, Canvas.Align.CENTER);
        }
        for (var child : this.children()) {
            if (child instanceof Renderable thing) {
                //#if 26.4
                thing.extractRenderState(graphics);
                //#else
                //$ thing.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
    }

    @Override
    public void onClose() {
        var mc = this.minecraft;
        mc.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
