package io.github.rhenoboy.arete.ui.wear;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.party.Social;
import io.github.rhenoboy.arete.ui.screen.Backdrop;
import io.github.rhenoboy.arete.ui.screen.RoundButton;
import io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Everything you can wear, on yourself. */
public class WardrobeScreen extends Screen {
    private static final float ROUND = 32;
    private static final float STEP = 68;
    private static final float CLOSE = 58;
    private static final float RAIL = 186;
    private static final float PAD = 18;
    private static final float GAP = 12;
    private static final float CARD = 150;
    private static final float HIGH = 196;
    private static final float NAME = 40;
    private static final float STAGE = 300;
    private static final float TOP = 88;
    /** From the last choice to the next, so that the screen opens where you were. */
    private static Tab tab = Tab.PACKS;

    /** The skin that is on the stage and not on you yet. */
    private static Skins.Skin chosen;

    private enum Tab {
        PACKS(null, 0xFFD88FB4, 152, 84, 8),
        SKIN(null, 0xFF5FA87A, 24, 128, 4),
        SPECIAL(Slot.SKIN, 0xFFB79AE0, 24, 128, 4),
        CAPE(Slot.CAPE, 0xFF5F8FD8, 152, 128, 4),
        WINGS(Slot.WINGS, 0xFFD88FB4, 160, 84, 0),
        HEAD(Slot.HEAD, 0xFFE0A84A, 22, 215, 92),
        SHOULDER(Slot.SHOULDER, 0xFFC9583A, -28, 190, 74),
        ABOVE(Slot.ABOVE, 0xFF5FB8D8, 20, 104, 38),
        AURA(Slot.AURA, 0xFFE0A84A, 20, 96, 0),
        EMOTES(null, 0xFF8A74D8, 16, 104, 6);

        private final Slot slot;
        private final int color;
        /** How the player stands on a card, how big, and how far down, so that you see the piece. */
        private final float turn;
        private final float size;
        private final float down;

        Tab(Slot slot, int color, float turn, float size, float down) {
            this.slot = slot;
            this.color = color;
            this.turn = turn;
            this.size = size;
            this.down = down;
        }

        String id() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    private final Screen parent;
    private final Doll doll = new Doll();
    private final List<Card> cards = new ArrayList<>();
    private float turn = 25;
    private float turning;
    private boolean holds;
    private float scroll;
    private float scrollTo;
    private float most;
    private long last = System.nanoTime();
    private float x;
    private float y;
    private float w;
    private float h;
    private float gridX;
    private float gridY;
    private float gridW;
    private float gridH;
    private float stageX;
    private float stageH;
    private int ticks;
    private RoundButton off;
    private RoundButton wear;
    private RoundButton arms;

    public WardrobeScreen(Screen parent) {
        super(Words.of("arete.wardrobe"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        this.w = Math.min(width - 104, 1400);
        this.h = Math.min(height - 88, 860);
        this.x = (width - this.w) / 2;
        this.y = (height - this.h) / 2;
        this.gridX = this.x + PAD + RAIL + 24;
        this.gridY = this.y + TOP;
        this.gridH = this.h - TOP;
        this.stageX = this.x + this.w - 16 - STAGE;
        this.stageH = this.gridH - 16;
        this.gridW = this.stageX - 18 - this.gridX;
        float railY = this.y + 84;
        for (Tab each : Tab.values()) {
            this.addRenderableWidget(new TabButton(each).place(this.x + PAD, railY, RAIL, 42));
            railY += Math.min(46, (this.h - 84 - 16) / Tab.values().length);
        }
        this.addRenderableWidget(RoundButton.icon(Style.SOFT, "close", Words.of("gui.done"), this::onClose)
            .place(this.x + this.w - CLOSE, this.y, CLOSE, CLOSE));
        float low = this.gridY + this.stageH - 60;
        this.off = this.addRenderableWidget(RoundButton.text(Style.SOFT, null, Words.of("arete.wardrobe.off"), Mine::takeOff)
            .place(this.stageX + 16, low, STAGE - 32, 44));
        this.wear = this.addRenderableWidget(RoundButton.text(Style.GOLD, null, Words.of("arete.wardrobe.skin.wear"), () -> Skins.wear(chosen))
            .place(this.stageX + 16, low, STAGE - 32, 44));
        this.arms = this.addRenderableWidget(RoundButton.text(Style.SOFT, null, Words.of("arete.wardrobe.skin.wide"), () -> {
            chosen.slim ^= true;
            Skins.quiet();
        }).place(this.stageX + 70, low - 48, STAGE - 140, 38));
        this.fillCards();
    }

    private void fillCards() {
        this.cards.forEach(this::removeWidget);
        this.cards.clear();
        if (tab == Tab.SKIN) {
            List<Skins.Skin> skins = Skins.list();
            if (!skins.contains(chosen)) {
                chosen = null;
            }
            for (Skins.Skin skin : skins) {
                this.cards.add(this.addWidget(new Card(skin)));
            }
            this.cards.add(this.addWidget(new Card((Skins.Skin) null)));
        } else if (tab == Tab.PACKS) {
            for (Pack pack : Pack.values()) {
                this.cards.add(this.addWidget(new Card(pack)));
            }
        } else if (tab.slot == null) {
            for (Emote emote : Emote.values()) {
                this.cards.add(this.addWidget(new Card(null, emote)));
            }
        } else {
            for (Piece piece : Piece.in(tab.slot)) {
                this.cards.add(this.addWidget(new Card(piece, null)));
            }
        }
        int rows = (this.cards.size() + this.columns() - 1) / this.columns();
        this.most = Math.max(0, rows * (HIGH + GAP) - GAP + PAD - this.gridH);
        this.scrollTo = Math.clamp(this.scrollTo, 0, this.most);
        this.scroll = Math.clamp(this.scroll, 0, this.most);
        this.placeCards();
    }

    /** Notices what you put in the folder in the meantime. */
    @Override
    public void tick() {
        if (tab == Tab.SKIN && ++this.ticks % 20 == 0
            && !Skins.list().equals(this.cards.stream().map(card -> card.skin).filter(Objects::nonNull).toList())) {
            this.fillCards();
        }
    }

    /** Drop a skin on the window to add it. */
    @Override
    public void onFilesDrop(List<Path> files) {
        Skins.Skin added = Skins.add(files);
        if (added != null) {
            chosen = added;
        }
        this.show(Tab.SKIN);
    }

    private void show(Tab next) {
        tab = next;
        this.scroll = this.scrollTo = 0;
        this.doll.emote = null;
        this.fillCards();
    }

    private int columns() {
        return Math.max(1, (int) ((this.gridW + GAP) / (CARD + GAP)));
    }

    private void placeCards() {
        int columns = this.columns();
        float wide = (this.gridW - GAP * (columns - 1)) / columns;
        for (int i = 0; i < this.cards.size(); i++) {
            this.cards.get(i).place(this.gridX + i % columns * (wide + GAP), this.gridY + i / columns * (HIGH + GAP) - this.scroll, wide, HIGH);
        }
    }

    private boolean isIn(double mouseX, double mouseY, float x, float y, float w, float h) {
        float gui = Canvas.guiUnit();
        return mouseX >= x * gui && mouseX < (x + w) * gui && mouseY >= y * gui && mouseY < (y + h) * gui;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        this.scrollTo = Math.clamp(this.scrollTo - (float) down * 64, 0, this.most);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (super.mouseClicked(event, twice)) {
            return true;
        }
        this.holds = this.isIn(event.x(), event.y(), this.stageX, this.gridY, STAGE, this.stageH);
        return this.holds;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (this.holds) {
            float moved = (float) (dx / Canvas.guiUnit()) * 0.8f;
            this.turn += moved;
            this.turning = Math.clamp(moved * 40, -500, 500);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        this.holds = false;
        return super.mouseReleased(event);
    }

    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            if (this.minecraft.level == null) {
                Backdrop.picture(canvas);
            }
            canvas.rect(0, 0, canvas.width + 1, canvas.height + 1, Look.fade(Look.PAGE, 0.55f));
        }
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - this.last) / 1e9f);
        this.last = now;
        if (!this.holds) {
            // After a push it slows down to a calm turn
            this.turning += (18 - this.turning) * (1 - (float) Math.exp(-step * 2.5));
            this.turn += this.turning * step;
        }
        float left = this.scrollTo - this.scroll;
        if (left != 0) {
            this.scroll = Math.abs(left) < 0.3f ? this.scrollTo : this.scroll + left * (1 - (float) Math.exp(-step * 18));
            this.placeCards();
        }
        boolean skins = tab == Tab.SKIN;
        boolean some = skins && chosen != null;
        this.off.show(!skins, true);
        this.wear.show(some, some && Skins.status() != Skins.Status.SENDING && !Skins.wears(chosen));
        this.arms.show(some, true);
        if (some) {
            this.arms.setMessage(Words.of("arete.wardrobe.skin." + (chosen.slim ? "slim" : "wide")));
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.panel(this.x, this.y, this.w, this.h, ROUND, STEP, Look.PAGE);
            canvas.icon("logo", this.x + PAD + 27, this.y + 43, 34, Look.GOLD);
            canvas.text("arete", this.x + PAD + 54, this.y + 43, 24, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(this.title.getString(), this.gridX, this.y + 44, 28, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            if (tab == Tab.EMOTES || tab == Tab.SKIN || tab == Tab.PACKS || tab == Tab.SPECIAL) {
                canvas.text(tab != Tab.EMOTES ? Words.get("arete.wardrobe." + tab.id() + ".how")
                    : Words.get("arete.wardrobe.emotes.how", EmoteWheel.KEY.getTranslatedKeyMessage()), this.stageX + STAGE - STEP - 4,
                    this.y + 46, 14, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.RIGHT);
            }
            canvas.round(this.stageX, this.gridY, STAGE, this.stageH, 26, Look.mix(Look.CARD, tab.color, 0.1f));
            canvas.glow(this.stageX, this.gridY, STAGE, this.stageH, Look.fade(tab.color, 0.45f));
            float floor = this.gridY + this.stageH * 0.5f + this.stageHigh() / 2 + 6;
            canvas.glow(this.stageX + 50, floor - 22, STAGE - 100, 44, 0xCC000000);
            canvas.clip(this.gridX - 5, this.gridY - 5, this.gridW + 10, this.gridH + 5);
        }
        for (Card card : this.cards) {
            if (card.isShown()) {
                //#if 26.4
                card.extractRenderState(graphics);
                //#else
                //$ card.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
        graphics.disableScissor();
        this.doll.pieces.clear();
        this.doll.pieces.putAll(Mine.wear().pieces());
        this.doll.other = skins ? chosen : null;
        this.doll.draw(graphics, this.stageX, this.gridY, STAGE, this.stageH - 64, this.stageHigh(), this.turn, 32);
        try (Canvas canvas = Canvas.open(graphics)) {
            // In front of the player, because a crown can be high
            String says = Words.get(tab == Tab.SKIN ? "arete.wardrobe.skin." + Skins.status().name().toLowerCase(Locale.ROOT)
                : Social.shares() ? "arete.wardrobe.shared" : "arete.wardrobe.alone");
            float wide = canvas.textWidth(says, 13, Letters.SEMI) + 24, middle = this.stageX + STAGE / 2;
            canvas.pill(middle - wide / 2, this.gridY + 12, wide, 28, Look.fade(Look.PAGE, 0.75f));
            canvas.text(says, middle, this.gridY + 26, 13, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
        }
        for (var child : this.children()) {
            if (child instanceof Renderable thing && !(child instanceof Card)) {
                //#if 26.4
                thing.extractRenderState(graphics);
                //#else
                //$ thing.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
    }

    private float stageHigh() {
        return Math.min(this.stageH * 0.5f, 290);
    }

    /** One thing to wear or to do, on you. */
    private final class Card extends RoundButton {
        private final Piece piece;
        private final Emote emote;
        private final Pack pack;
        /** Null for the card that opens the folder. */
        private final Skins.Skin skin;
        private final Doll shows = new Doll();

        Card(Piece piece, Emote emote) {
            super(Style.BARE, null, Words.of("arete.wear." + (piece != null ? piece.id() : emote.id())), () -> false,
                () -> {
                    if (piece != null) {
                        Mine.flip(piece);
                    } else {
                        WardrobeScreen.this.doll.emote = WardrobeScreen.this.doll.emote == emote ? null : emote;
                    }
                });
            this.piece = piece;
            this.emote = emote;
            this.pack = null;
            this.skin = null;
            this.shows.emote = emote;
            if (piece != null) {
                this.shows.pieces.put(piece.slot, piece);
            }
        }

        Card(Pack pack) {
            super(Style.BARE, null, Words.of("arete.wear." + pack.id()), () -> false, () -> Mine.flip(pack));
            this.piece = null;
            this.emote = null;
            this.pack = pack;
            this.skin = null;
            pack.pieces.forEach(piece -> this.shows.pieces.put(piece.slot, piece));
        }

        Card(Skins.Skin skin) {
            super(Style.BARE, null, skin != null ? Component.literal(skin.name) : Words.of("arete.wardrobe.skin.add"), () -> false, () -> {
                if (skin != null) {
                    chosen = skin;
                    Skins.quiet();
                } else {
                    Skins.openFolder();
                }
            });
            this.piece = null;
            this.emote = null;
            this.pack = null;
            this.skin = skin;
            this.shows.other = skin;
        }

        private boolean isOn() {
            if (this.pack != null) {
                return this.pack.isOn();
            }
            if (this.piece != null) {
                return Mine.wear().in(this.piece.slot) == this.piece;
            }
            return this.emote != null ? WardrobeScreen.this.doll.emote == this.emote : this.skin != null && chosen == this.skin;
        }

        boolean isShown() {
            return this.top + HIGH > WardrobeScreen.this.gridY - 5 && this.top < WardrobeScreen.this.gridY + WardrobeScreen.this.gridH;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            var screen = WardrobeScreen.this;
            return super.isMouseOver(mouseX, mouseY) && screen.isIn(mouseX, mouseY, screen.gridX, screen.gridY, screen.gridW, screen.gridH);
        }

        @Override
        protected void draw(Canvas canvas) {
            boolean on = this.isOn();
            float high = HIGH - NAME;
            if (on || this.isFocused() && WardrobeScreen.this.minecraft.getLastInputType().isKeyboard()) {
                canvas.round(this.left - 4, this.top - 4, this.wide + 8, HIGH + 8, 26, on ? Look.GOLD : Look.TEXT);
                canvas.round(this.left - 2, this.top - 2, this.wide + 4, HIGH + 4, 24, Look.PAGE);
            }
            canvas.round(this.left, this.top, this.wide, HIGH, 22, Look.mix(Look.CARD, Look.CARD_HOVER, this.glow));
            canvas.round(this.left, this.top, this.wide, high, 22, Look.mix(Look.PAGE, tab.color, 0.28f + 0.1f * this.glow));
            canvas.glow(this.left, this.top, this.wide, high, Look.fade(tab.color, 0.55f));
            canvas.text(canvas.fit(this.getMessage().getString(), 13.5f, Letters.SEMI, this.wide - (on ? 48 : 24)), this.left + 14, this.top + high + NAME / 2,
                13.5f, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            if (on) {
                canvas.pill(this.left + this.wide - 32, this.top + high + NAME / 2 - 10, 20, 20, Look.GOLD);
                canvas.icon("check", this.left + this.wide - 22, this.top + high + NAME / 2, 12, Look.INK);
            }
            if (this.piece == null && this.emote == null && this.pack == null && this.skin == null) {
                canvas.icon("plus", this.left + this.wide / 2, this.top + high / 2, 34, Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow));
                return;
            }
            // Doll measures in points of the whole screen, and Minecraft in its own GUI pixels
            canvas.graphics.pose().pushMatrix();
            canvas.graphics.pose().identity();
            this.shows.draw(canvas.graphics, this.left + 2, this.top + 2, this.wide - 4, high - 4, tab.size * (1 + 0.06f * this.glow),
                tab.turn + 20 * this.glow, tab.down);
            canvas.graphics.pose().popMatrix();
        }
    }

    private final class TabButton extends RoundButton {
        private final Tab each;

        TabButton(Tab each) {
            super(Style.BARE, each.id(), Words.of("arete.wardrobe." + each.id()), () -> false, () -> WardrobeScreen.this.show(each));
            this.each = each;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            boolean here = tab == this.each;
            canvas.pill(this.left, this.top, this.wide, this.high, here ? Look.GOLD : Look.fade(Look.CARD, this.glow));
            int ink = here ? Look.INK : Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow);
            float middle = this.top + this.high / 2;
            canvas.icon(this.each.id(), this.left + 25, middle, 18, ink);
            canvas.text(this.getMessage().getString(), this.left + 46, middle, 15, Letters.SEMI, ink, Canvas.Align.LEFT);
            if (this.each.slot != null && Mine.wear().in(this.each.slot) != null) {
                canvas.pill(this.left + this.wide - 24, middle - 4, 8, 8, here ? Look.INK : Look.GOLD);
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
        return this.parent != null;
    }
}
