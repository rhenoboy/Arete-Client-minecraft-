package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** What Arete can show while you play. Every card has its own round switch in a step, like Play in the launcher. */
public class AreteMenuScreen extends Screen {
    private static final int COLUMNS = 4;
    private static final float GAP = 16;
    private static final float SWITCH = 54;

    private final Screen parent;
    private final List<Card> onScreen = new ArrayList<>();
    private final List<Card> builtIn = new ArrayList<>();
    private List<Card> cards;
    private float cardWidth;
    private float cardHeight;
    private float firstX;
    private float firstY;

    private record Card(String id, HudPart part, BooleanSupplier on, Runnable flip) {
    }

    public AreteMenuScreen(Screen parent) {
        super(Component.translatable("arete.menu"));
        this.parent = parent;
        for (HudPart part : HudPart.values()) {
            this.onScreen.add(new Card(part.id(), part, () -> part.place().on, () -> part.place().on ^= true));
        }
        var settings = AreteUi.SETTINGS;
        this.builtIn.add(new Card("title", null, () -> settings.title, () -> settings.title ^= true));
        this.builtIn.add(new Card("pause", null, () -> settings.pause, () -> settings.pause ^= true));
        this.builtIn.add(new Card("loading", null, () -> settings.loading, () -> settings.loading ^= true));
        this.builtIn.add(new Card("travel", null, () -> settings.travel, () -> settings.travel ^= true));
        this.builtIn.add(new Card("logo", null, () -> settings.logo, () -> settings.logo ^= true));
        this.builtIn.add(new Card("own_name", null, () -> settings.ownName, () -> settings.ownName ^= true));
        this.builtIn.add(new Card("round", null, () -> settings.round, () -> settings.round ^= true));
        this.builtIn.add(new Card("letters", null, () -> settings.letters, () -> settings.letters ^= true));
        this.cards = this.onScreen;
    }

    private void show(List<Card> cards) {
        this.cards = cards;
        this.rebuildWidgets();
    }

    private void open(Screen screen) {
        var mc = this.minecraft;
        mc.gui.setScreen(screen);
    }

    @Override
    protected void init() {
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        float all = Math.min(width - 96, 1120);
        this.cardWidth = (all - GAP * (COLUMNS - 1)) / COLUMNS;
        this.cardHeight = Math.min(236, (height - 200 - GAP) / 2);
        this.firstX = (width - all) / 2;
        this.firstY = 132 + (height - 172 - 2 * this.cardHeight - GAP) / 2;

        for (int i = 0; i < this.cards.size(); i++) {
            Card card = this.cards.get(i);
            float right = this.x(i) + this.cardWidth, bottom = this.y(i) + this.cardHeight;
            Component name = Component.translatable("arete.card." + card.id);
            this.addRenderableWidget(new RoundButton(Style.SWITCH, null, name, card.on, () -> {
                card.flip.run();
                AreteUi.SETTINGS.save();
            }).place(right - SWITCH, bottom - SWITCH, SWITCH, SWITCH));
        }
        float x = this.firstX + 62;
        for (var group : List.of(this.onScreen, this.builtIn)) {
            RoundButton choose = new Group(Component.translatable(group == this.onScreen ? "arete.menu" : "arete.built_in"),
                () -> this.cards == group, () -> this.show(group));
            float wide = choose.wants();
            this.addRenderableWidget(choose.place(x, 56, wide, 48));
            x += wide + 4;
        }
        RoundButton done = RoundButton.text(Style.SOFT, null, Component.translatable("gui.done"), this::onClose);
        float right = this.firstX + all, doneWidth = Math.max(110, done.wants());
        this.addRenderableWidget(done.place(right - doneWidth, 56, doneWidth, 48));
        if (this.minecraft.level != null && this.cards == this.onScreen) {
            RoundButton move = RoundButton.text(Style.GOLD, "move", Component.translatable("arete.move"),
                () -> this.open(new MoveScreen(this)));
            float moveWidth = move.wants();
            this.addRenderableWidget(move.place(right - doneWidth - 12 - moveWidth, 56, moveWidth, 48));
        }
    }

    private float x(int card) {
        return this.firstX + card % COLUMNS * (this.cardWidth + GAP);
    }

    private float y(int card) {
        return this.firstY + card / COLUMNS * (this.cardHeight + GAP);
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.icon("logo", this.firstX + 24, 80, 44, Look.GOLD);
            for (int i = 0; i < this.cards.size(); i++) {
                this.drawCard(canvas, this.cards.get(i), this.x(i), this.y(i));
            }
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

    private void drawCard(Canvas canvas, Card card, float x, float y) {
        canvas.card(x, y, this.cardWidth, this.cardHeight, 26, SWITCH + 8, Look.CARD);
        float middleX = x + this.cardWidth / 2, middleY = y + (this.cardHeight - 62) / 2;
        canvas.alpha(card.on.getAsBoolean() ? 1 : 0.6f);
        if (card.part != null) {
            card.part.preview(canvas, middleX - card.part.width / 2, middleY - card.part.height / 2);
        } else {
            this.drawPicture(canvas, card.id, middleX, middleY);
        }
        canvas.alpha(1);
        String name = canvas.fit(I18n.get("arete.card." + card.id), 18, Letters.SEMI, this.cardWidth - SWITCH - 44);
        canvas.text(name, x + 22, y + this.cardHeight - 28, 18, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
    }

    /** A small drawing of what the card is about. */
    private void drawPicture(Canvas canvas, String id, float x, float y) {
        switch (id) {
            case "title" -> {
                canvas.round(x - 66, y - 40, 132, 80, 14, Look.CARD_HOVER);
                canvas.pill(x - 58, y - 32, 50, 10, Look.CARD_LIT);
                canvas.round(x - 9, y - 8, 18, 40, 5, Look.CARD_LIT);
                canvas.pill(x - 9, y - 26, 18, 18, Look.TEXT_SOFT);
                canvas.pill(x + 24, y + 18, 34, 14, Look.GOLD);
            }
            case "pause" -> {
                canvas.round(x - 66, y - 40, 132, 80, 14, Look.CARD_HOVER);
                for (int i = 0; i < 4; i++) {
                    canvas.pill(x - 58 + i * 19, y + 18, 14, 14, Look.TEXT_SOFT);
                }
                canvas.pill(x + 24, y + 18, 34, 14, Look.GOLD);
            }
            case "loading" -> {
                canvas.icon("logo", x, y, 76, Look.CARD_LIT);
                canvas.icon("logo", x, y, 76, Look.GOLD, 0.45f);
            }
            case "travel" -> {
                canvas.pill(x - 76, y - 24, 152, 48, Look.CARD_HOVER);
                canvas.pill(x - 52, y - 3, 104, 6, Look.CARD_LIT);
                canvas.pill(x - 52, y - 3, 56, 6, Look.GOLD);
                canvas.pill(x - 14, y - 17, 34, 34, Look.TEXT_SOFT);
                canvas.pill(x + 34, y - 17, 34, 34, Look.CARD_LIT);
            }
            case "logo" -> {
                canvas.pill(x - 60, y - 17, 120, 34, Look.GLASS);
                canvas.icon("logo", x - 36, y, 22, Look.GOLD);
                canvas.pill(x - 18, y - 4, 62, 8, Look.TEXT_SOFT);
            }
            case "own_name" -> {
                String name = canvas.fit(this.minecraft.getUser().getName(), 17, Letters.SEMI, this.cardWidth - 72);
                float wide = canvas.textWidth(name, 17, Letters.SEMI) + 28;
                canvas.pill(x - wide / 2, y - 17, wide, 34, Look.GLASS);
                canvas.text(name, x, y, 17, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
            }
            case "round" -> {
                canvas.pill(x - 66, y - 34, 132, 30, Look.CARD_LIT);
                canvas.pill(x - 66, y + 4, 62, 30, Look.CARD_HOVER);
                canvas.pill(x + 4, y + 4, 62, 30, Look.CARD_HOVER);
            }
            default -> canvas.text("Aa", x, y, 54, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
        }
    }

    /** Switches between the two groups of cards. */
    private static final class Group extends RoundButton {
        private final BooleanSupplier chosen;

        Group(Component label, BooleanSupplier chosen, Runnable action) {
            super(Style.BARE, null, label, chosen, action);
            this.chosen = chosen;
        }

        @Override
        public float wants() {
            return Canvas.textWidth(this.getMessage().getString(), 26, Letters.WIDE, Canvas.unitNow()) + 32;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            canvas.text(this.getMessage().getString(), this.left + this.wide / 2, this.top + this.high / 2, 26, Letters.WIDE,
                this.chosen.getAsBoolean() ? Look.TEXT : Look.mix(Look.TEXT_DIM, Look.TEXT_SOFT, this.glow), Canvas.Align.CENTER);
        }
    }

    @Override
    public void onClose() {
        this.open(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return this.parent != null;
    }
}
