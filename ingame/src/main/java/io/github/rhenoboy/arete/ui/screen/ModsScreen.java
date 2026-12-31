package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.Textures;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import io.github.rhenoboy.arete.ui.mods.Entry;
import io.github.rhenoboy.arete.ui.mods.Installed;
import io.github.rhenoboy.arete.ui.mods.Launcher;
import io.github.rhenoboy.arete.ui.party.PartyScreen;
import io.github.rhenoboy.arete.ui.party.Social;
import io.github.rhenoboy.arete.ui.pvp.Pvp;
import io.github.rhenoboy.arete.ui.wear.WardrobeScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** All mods and all parts of Arete. A click on a card shows what it does and its settings. */
public class ModsScreen extends Screen {
    private static final float ROUND = 32;
    private static final float STEP = 68;
    private static final float CLOSE = 58;
    private static final float RAIL = 186;
    private static final float PAD = 18;
    private static final float GAP = 12;
    private static final float CARD = 148;
    private static final float HIGH = 126;
    private static final float PICTURE = 88;
    private static final float DETAILS = 284;
    private static final float TOP = 88;
    /** Room in the rail for the buttons of the wardrobe and the party. */
    private static final float PARTY = 54;

    private enum Group {
        ALL("mods", entry -> entry.kind != Entry.Kind.HELPER),
        FAVOURITES("star", Entry::isFavourite),
        SCREEN("screen", entry -> entry.kind == Entry.Kind.SCREEN),
        PVP("swords", entry -> entry instanceof Entry.Own own && own.isPvp()),
        LOOK("round", entry -> entry.kind == Entry.Kind.LOOK),
        MODS("mod", entry -> entry.kind == Entry.Kind.MOD),
        HELPERS("helpers", entry -> entry.kind == Entry.Kind.HELPER);

        private final String icon;
        private final Predicate<Entry> has;

        Group(String icon, Predicate<Entry> has) {
            this.icon = icon;
            this.has = has;
        }

        String label() {
            return Words.get("arete.mods." + this.name().toLowerCase(Locale.ROOT));
        }
    }

    private final Screen parent;
    private final List<Entry> entries = Entry.all();
    private final List<Card> cards = new ArrayList<>();
    private Group group = Group.ALL;
    private Entry chosen;
    private SearchField search;
    private String query = "";
    private float scroll;
    private float scrollTo;
    private float most;
    private float opened = 1;
    private long last;
    // The panel, the part of it with cards, and the details at the right
    private float x;
    private float y;
    private float w;
    private float h;
    private float gridX;
    private float gridY;
    private float gridW;
    private float gridH;
    private float sideX;
    private float sideH;

    public ModsScreen(Screen parent) {
        super(Words.of("arete.mods"));
        this.parent = parent;
    }

    private void open(Screen screen) {
        var mc = this.minecraft;
        mc.gui.setScreen(screen);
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
        this.sideX = this.x + this.w - 16 - DETAILS;
        this.sideH = this.gridH - 16;
        this.gridW = (this.chosen == null ? this.x + this.w - PAD : this.sideX - 16) - this.gridX;

        float railY = this.y + 84;
        for (Group each : Group.values()) {
            this.addRenderableWidget(new GroupButton(each).place(this.x + PAD, railY, RAIL, 38));
            railY += 42;
        }
        if (this.minecraft.level != null) {
            this.addRenderableWidget(RoundButton.text(Style.SOFT, "move", Words.of("arete.move"),
                () -> this.open(new MoveScreen(this))).place(this.x + PAD, this.y + this.h - PAD - 46, RAIL, 46));
        }

        this.addRenderableWidget(RoundButton.text(Style.SOFT, "wardrobe", Words.of("arete.wardrobe"), () -> this.open(new WardrobeScreen(this)))
            .place(this.x + PAD, this.y + this.h - PAD - 46 - (Social.exists() ? 2 : 1) * PARTY, RAIL, 46));
        if (Social.exists()) {
            RoundButton party = RoundButton.text(Style.SOFT, "party", Words.of("arete.party"), () -> PartyScreen.open(this));
            this.addRenderableWidget(party.place(this.x + PAD, this.y + this.h - PAD - 46 - PARTY, RAIL, 46)).active = Social.on();
        }

        if (this.search == null) {
            this.search = new SearchField(this.font, Words.of("arete.mods.search"), text -> {
                if (!text.equals(this.query)) {
                    this.query = text;
                    this.scroll = this.scrollTo = 0;
                    this.fillCards();
                }
            });
        }
        float searchW = 300, searchRight = this.x + this.w - STEP - 20;
        this.addRenderableWidget(this.search.place(searchRight - searchW, this.y + 22, searchW, 44));
        this.addRenderableWidget(RoundButton.icon(Style.SOFT, "close", Words.of("gui.done"), this::onClose)
            .place(this.x + this.w - CLOSE, this.y, CLOSE, CLOSE));
        this.fillCards();
        if (this.chosen != null) {
            this.addDetails();
        }
    }

    private void fillCards() {
        this.cards.forEach(this::removeWidget);
        this.cards.clear();
        String want = this.query.strip().toLowerCase(Locale.ROOT);
        for (Entry entry : this.entries) {
            if (want.isEmpty() ? this.group.has.test(entry)
                : entry.name.toLowerCase(Locale.ROOT).contains(want) || entry.id.contains(want)) {
                this.cards.add(this.addWidget(new Card(entry)));
            }
        }
        int columns = this.columns(), rows = (this.cards.size() + columns - 1) / columns;
        this.most = Math.max(0, rows * (HIGH + GAP) - GAP + PAD - this.gridH);
        this.scrollTo = Math.clamp(this.scrollTo, 0, this.most);
        this.scroll = Math.clamp(this.scroll, 0, this.most);
        this.placeCards();
    }

    private int columns() {
        return Math.max(1, (int) ((this.gridW + GAP) / (CARD + GAP)));
    }

    private void placeCards() {
        int columns = this.columns();
        float wide = (this.gridW - GAP * (columns - 1)) / columns;
        for (int i = 0; i < this.cards.size(); i++) {
            this.cards.get(i).place(this.gridX + i % columns * (wide + GAP),
                this.gridY + i / columns * (HIGH + GAP) - this.scroll, wide, HIGH);
        }
    }

    private void addDetails() {
        Entry entry = this.chosen;
        float inX = this.sideX + 20, inW = DETAILS - 40;
        if (hasSwitch(entry)) {
            this.addRenderableWidget(new Toggle(entry.name, entry::isOn, () -> this.flip(entry), entry::canSwitch)
                .place(this.sideX + DETAILS - 20 - 48, this.gridY + 193, 48, 28));
        }
        this.addRenderableWidget(new StarButton(entry).place(this.sideX + DETAILS - 48, this.gridY + 12, 36, 36));
        if (entry instanceof Entry.Own own && own.part != null) {
            var place = own.part.place();
            float row = this.gridY + 306;
            this.addRenderableWidget(new Slider(Words.get("arete.set.size"), place.size, value -> place.size = value)
                .place(inX, row, inW, 40));
            this.addRenderableWidget(new Toggle(Words.get("arete.set.glass"), () -> place.glass, () -> {
                place.glass ^= true;
                AreteUi.SETTINGS.save();
            }, () -> true).place(inX + inW - 40, row + 55, 40, 24));
            for (int i = 0; i < HudPart.INKS.length; i++) {
                this.addRenderableWidget(new Ink(own.part, i).place(inX + inW - 24 - (HudPart.INKS.length - 1 - i) * 28, row + 97, 24, 24));
            }
        }
        if (entry.hasSettings()) {
            this.addRenderableWidget(RoundButton.text(Style.GOLD, "options", Words.of("arete.mods.settings"),
                () -> this.open(entry.settings(this))).place(this.sideX + 16, this.gridY + this.sideH - 66, DETAILS - 32, 50));
        }
    }

    private static boolean hasSwitch(Entry entry) {
        return !(entry instanceof Installed mod) || mod.hasSwitch();
    }

    private void flip(Entry entry) {
        if (entry.canSwitch()) {
            boolean social = Social.on();
            entry.flip();
            if (social != Social.on()) {
                this.rebuildWidgets();
            }
        }
    }

    private void choose(Entry entry) {
        boolean wasOpen = this.chosen != null;
        this.chosen = entry == this.chosen ? null : entry;
        this.opened = wasOpen ? 1 : 0;
        this.rebuildWidgets();
        // The cards got other places, keep the one that was clicked in sight
        for (Card card : this.cards) {
            if (card.entry == entry) {
                this.show(card);
                this.scroll = this.scrollTo;
                this.placeCards();
                this.setFocused(card);
            }
        }
    }

    private void show(Card card) {
        int row = this.cards.indexOf(card) / this.columns();
        float top = row * (HIGH + GAP);
        this.scrollTo = Math.clamp(Math.clamp(this.scrollTo, Math.min(top + HIGH + PAD - this.gridH, top - 4), top - 4), 0, this.most);
    }

    @Override
    public void setFocused(GuiEventListener widget) {
        super.setFocused(widget);
        if (widget instanceof Card card && this.minecraft.getLastInputType().isKeyboard()) {
            this.show(card);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double across, double down) {
        this.scrollTo = Math.clamp(this.scrollTo - (float) down * 64, 0, this.most);
        return true;
    }

    /** Typing always searches. */
    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.getFocused() != this.search) {
            this.setFocused(this.search);
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape() && !this.query.isEmpty()) {
            this.search.setValue("");
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean inGrid(double mouseX, double mouseY) {
        float gui = Canvas.guiUnit();
        return mouseX >= this.gridX * gui && mouseX < (this.gridX + this.gridW) * gui
            && mouseY >= this.gridY * gui && mouseY < (this.gridY + this.gridH) * gui;
    }

    /** No blur here: it costs frames, and this screen covers most of it. */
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
        this.opened = Math.min(1, this.opened + step * 5);
        float left = this.scrollTo - this.scroll;
        if (left != 0) {
            this.scroll = Math.abs(left) < 0.3f ? this.scrollTo : this.scroll + left * (1 - (float) Math.exp(-step * 18));
            this.placeCards();
        }
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.panel(this.x, this.y, this.w, this.h, ROUND, STEP, Look.PAGE);
            canvas.icon("logo", this.x + PAD + 27, this.y + 43, 34, Look.GOLD);
            canvas.text("arete", this.x + PAD + 54, this.y + 43, 24, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(this.query.isBlank() ? this.group == Group.ALL ? Words.get("arete.mods") : this.group.label() : Words.get("arete.mods.found", this.cards.size()),
                this.gridX, this.y + 44, 28, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            this.drawChanges(canvas);
            if (this.cards.isEmpty()) {
                canvas.text(Words.get(this.query.isBlank() ? "arete.mods.no_stars" : "arete.mods.nothing"),
                    this.gridX + this.gridW / 2, this.gridY + this.gridH / 2 - 30, 17, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.CENTER);
            }
            if (this.chosen != null) {
                this.drawDetails(canvas, this.chosen);
            }
            if (this.most > 0) {
                float bar = Math.max(40, this.gridH * this.gridH / (this.gridH + this.most));
                canvas.pill(this.gridX + this.gridW + 5, this.gridY + (this.gridH - 24 - bar) * this.scroll / this.most, 4, bar, Look.CARD_LIT);
            }
            canvas.clip(this.gridX - 5, this.gridY - 5, this.gridW + 10, this.gridH + 5);
        }
        for (Card card : this.cards) {
            if (card.top + HIGH > this.gridY - 5 && card.top < this.gridY + this.gridH) {
                //#if 26.4
                card.extractRenderState(graphics);
                //#else
                //$ card.extractRenderState(graphics, mouseX, mouseY, delta);
                //#endif
            }
        }
        graphics.disableScissor();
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

    /** Tells that mods wait for a restart. */
    private void drawChanges(Canvas canvas) {
        int changes = Launcher.changes();
        if (changes > 0) {
            float top = this.y + this.h - PAD - 46 - 12 - 62 - (Social.exists() ? 2 : 1) * PARTY;
            canvas.round(this.x + PAD, top, RAIL, 62, 20, Look.CARD);
            canvas.icon("restart", this.x + PAD + 26, top + 31, 18, Look.GOLD);
            canvas.text(Words.get(changes == 1 ? "arete.mods.change" : "arete.mods.changes", changes), this.x + PAD + 48, top + 22, 14,
                Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(Words.get("arete.mods.restart"), this.x + PAD + 48, top + 41, 12, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
        }
    }

    private void drawDetails(Canvas canvas, Entry entry) {
        float shift = (1 - Look.ease(this.opened)) * 24, top = this.gridY, inX = this.sideX + 20 + shift, inW = DETAILS - 40;
        canvas.alpha(Look.ease(this.opened));
        canvas.round(this.sideX + shift, top, DETAILS, this.sideH, 26, Look.CARD);
        drawPicture(canvas, entry, this.sideX + shift, top, DETAILS, 176, 26, 92, 1.5f);

        float nameW = inW - (hasSwitch(entry) ? 60 : 0);
        float nameSize = small(canvas, entry.name, 21, 14, Letters.WIDE, nameW);
        canvas.text(canvas.fit(entry.name, nameSize, Letters.WIDE, nameW), inX, top + 207, nameSize, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        float at = top + 234;
        if (entry.made() != null) {
            canvas.text(canvas.fit(entry.made(), 13, Letters.SEMI, inW), inX, at, 13, Letters.SEMI, Look.TEXT_DIM, Canvas.Align.LEFT);
            at += 26;
        }
        boolean part = entry instanceof Entry.Own own && own.part != null;
        float end = top + this.sideH - (entry.hasSettings() ? 78 : 16);
        String note = entry.note();
        List<String> notes = note == null ? List.of() : canvas.lines(note, 13, Letters.SEMI, inW - 50, 3);
        float noteH = notes.isEmpty() ? 0 : 24 + notes.size() * 18;
        int room = part ? 2 : Math.max(1, (int) ((end - noteH - 10 - at) / 20));
        for (String line : canvas.lines(entry.about(), 14, Letters.SEMI, inW, room)) {
            canvas.text(line, inX, at, 14, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
            at += 20;
        }
        if (part) {
            canvas.text(Words.get("arete.set.glass"), inX, top + 306 + 67, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(Words.get("arete.set.ink"), inX, top + 306 + 109, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        }
        if (!notes.isEmpty()) {
            canvas.round(inX - 4, end - noteH, inW + 8, noteH, 18, Look.PAGE);
            boolean waits = entry instanceof Installed mod && mod.waits();
            canvas.icon(waits ? "restart" : "lock", inX + 16, end - noteH / 2, 15, waits ? Look.GOLD : Look.TEXT_DIM);
            for (int i = 0; i < notes.size(); i++) {
                canvas.text(notes.get(i), inX + 34, end - noteH + 21 + i * 18, 13, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
            }
        }
        canvas.alpha(1);
    }

    /** The size at which a name fits, but never smaller than the least. */
    private static float small(Canvas canvas, String text, float size, float least, Letters face, float width) {
        return Math.clamp(size * width / canvas.textWidth(text, size, face), least, size);
    }

    /** What a card is about: the part itself in a real place, or the picture of the mod in its own color. */
    private static void drawPicture(Canvas canvas, Entry entry, float x, float y, float w, float h, float round, float size, float zoom) {
        float middleX = x + w / 2, middleY = y + h / 2;
        if (entry instanceof Installed mod) {
            Installed.Icon icon = mod.icon();
            int color = icon == null ? Look.HANDLE : icon.color();
            canvas.round(x, y, w, h, round, Look.mix(Look.PAGE, color, 0.42f));
            canvas.glow(x, y, w, h, Look.fade(color, 0.6f));
            if (icon != null) {
                canvas.image(mod.picture(canvas, icon, size), middleX - size / 2, middleY - size / 2, size, size);
            } else {
                canvas.round(middleX - size / 2, middleY - size / 2, size, size, size * 0.24f, Look.GLASS);
                canvas.text(entry.name.substring(0, 1).toUpperCase(Locale.ROOT), middleX, middleY, size * 0.5f, Letters.WIDE, Look.TEXT,
                    Canvas.Align.CENTER);
            }
            return;
        }
        Entry.Own own = (Entry.Own) entry;
        int wide = canvas.pixels(w), high = canvas.pixels(h), corner = canvas.pixels(round);
        // Every card looks at another bit of the place
        int number = own.part != null ? own.part.ordinal() : own.card.hashCode() & 7;
        float bitX = 0.12f + number * 0.38196f % 1 * 0.8f, bitY = 0.3f + number * 0.61803f % 1 * 0.6f;
        var bit = Textures.keep("bit/" + number + "/" + wide + "/" + high, () -> Backdrop.bit(bitX, bitY, 0.3f, wide, high, corner));
        canvas.image(bit, x, y, w, h);
        canvas.round(x, y, w, h, round, Look.fade(Look.PAGE, 0.28f));
        if (own.part != null) {
            float fit = Math.min(zoom * Math.min(1.3f, own.part.place().size), Math.min((w - 16) / own.part.cardWidth(), (h - 14) / own.part.height));
            // A part that isn't filled hangs to one side
            float left = (own.part.width - own.part.cardWidth()) * own.part.place().x + own.part.cardWidth() / 2;
            own.part.preview(canvas, middleX - left * fit, middleY - own.part.height * fit / 2, fit);
        } else {
            float fit = h / 104;
            // An effect flies further than its card
            canvas.clip(x, y, w, h);
            try (Canvas small = canvas.zoomed(middleX, middleY, fit)) {
                drawLook(small, own.card);
            }
            canvas.unclip();
        }
    }

    /** A small drawing around 0, 0. */
    private static void drawLook(Canvas canvas, String id) {
        if (Pvp.draw(canvas, id)) {
            return;
        }
        switch (id) {
            case "title" -> {
                canvas.round(-66, -40, 132, 80, 16, Look.GLASS);
                canvas.pill(-54, -24, 50, 9, Look.TEXT);
                canvas.pill(-54, -8, 44, 18, Look.GOLD);
                for (int i = 0; i < 3; i++) {
                    canvas.round(-54 + i * 17, 16, 14, 14, 5, Look.CARD_LIT);
                }
                canvas.round(26, -4, 18, 32, 4, Look.TEXT_SOFT);
                canvas.round(27, -22, 16, 16, 4, Look.TEXT);
            }
            case "pause" -> {
                canvas.round(-66, -40, 132, 80, 16, Look.GLASS);
                canvas.pill(-10, -26, 7, 24, Look.TEXT);
                canvas.pill(3, -26, 7, 24, Look.TEXT);
                for (int i = 0; i < 4; i++) {
                    canvas.pill(-56 + i * 18, 14, 14, 14, Look.TEXT_SOFT);
                }
                canvas.pill(20, 13, 36, 16, Look.GOLD);
            }
            case "loading" -> {
                canvas.pill(-42, -42, 84, 84, Look.GLASS);
                canvas.icon("logo", 0, 0, 54, Look.HANDLE);
                canvas.icon("logo", 0, 0, 54, Look.GOLD, 0.45f);
            }
            case "travel" -> {
                canvas.pill(-68, -22, 136, 44, Look.GLASS);
                canvas.pill(-50, -3, 100, 6, Look.CARD_LIT);
                canvas.pill(-50, -3, 56, 6, Look.GOLD);
                canvas.pill(-8, -14, 28, 28, Look.TEXT);
            }
            case "logo" -> {
                canvas.pill(-60, -18, 120, 36, Look.GLASS);
                canvas.icon("logo", -38, 0, 22, Look.GOLD);
                canvas.pill(-18, -4, 60, 8, Look.TEXT);
            }
            case "own_name" -> {
                String name = canvas.fit(net.minecraft.client.Minecraft.getInstance().getUser().getName(), 18, Letters.SEMI, 104);
                float wide = canvas.textWidth(name, 18, Letters.SEMI) + 32;
                canvas.pill(-wide / 2, -18, wide, 36, Look.GLASS);
                canvas.text(name, 0, 0, 18, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
            }
            case "friends" -> {
                canvas.pill(-62, -22, 124, 44, Look.GLASS);
                for (int i = 0; i < 3; i++) {
                    canvas.pill(-54 + i * 37, -17, 34, 34, i == 0 ? Look.GOLD : Look.CARD_LIT);
                    canvas.pill(-51 + i * 37, -14, 28, 28, i == 0 ? Look.TEXT : Look.TEXT_SOFT);
                }
            }
            case "round" -> {
                canvas.pill(-62, -34, 124, 30, Look.GOLD);
                canvas.pill(-62, 4, 59, 30, Look.GLASS);
                canvas.pill(3, 4, 59, 30, Look.GLASS);
            }
            default -> {
                canvas.pill(-58, -34, 116, 68, Look.GLASS);
                canvas.text("Aa", 0, 0, 42, Letters.WIDE, Look.TEXT, Canvas.Align.CENTER);
            }
        }
    }

    static void drawSwitch(Canvas canvas, float x, float y, float w, float h, boolean on, float glow) {
        canvas.pill(x, y, w, h, on ? Look.mix(Look.GOLD, Look.GOLD_HOVER, glow) : Look.mix(Look.CARD_LIT, Look.HANDLE, glow));
        float in = h / 6, knob = h - 2 * in;
        canvas.pill(on ? x + w - in - knob : x + in, y + in, knob, knob, on ? Look.INK : Look.TEXT_SOFT);
    }

    private final class Card extends RoundButton {
        private static final float SWITCH = 32;
        private final Entry entry;

        Card(Entry entry) {
            super(Style.BARE, null, net.minecraft.network.chat.Component.literal(entry.name), () -> false, () -> ModsScreen.this.choose(entry));
            this.entry = entry;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return super.isMouseOver(mouseX, mouseY) && ModsScreen.this.inGrid(mouseX, mouseY);
        }

        /** The switch and the star are part of the card, so Tab goes from card to card. */
        @Override
        public void onClick(MouseButtonEvent event, boolean twice) {
            float gui = Canvas.guiUnit(), atX = (float) event.x() / gui - this.left, atY = (float) event.y() / gui - this.top;
            if (atY > PICTURE && atX > this.wide - SWITCH - 18 && hasSwitch(this.entry)) {
                ModsScreen.this.flip(this.entry);
            } else if (atY < 34 && atX > this.wide - 34) {
                this.entry.star();
                if (ModsScreen.this.group == Group.FAVOURITES) {
                    ModsScreen.this.minecraft.execute(ModsScreen.this::fillCards);
                }
            } else {
                super.onClick(event, twice);
            }
        }

        @Override
        protected void draw(Canvas canvas) {
            float x = this.left, y = this.top;
            if (this.entry == ModsScreen.this.chosen) {
                canvas.round(x - 4, y - 4, this.wide + 8, HIGH + 8, 24, Look.GOLD);
                canvas.round(x - 2, y - 2, this.wide + 4, HIGH + 4, 22, Look.PAGE);
            } else {
                this.drawFocus(canvas);
            }
            boolean on = this.entry.isOn();
            canvas.round(x, y, this.wide, HIGH, 20, Look.mix(Look.CARD, Look.CARD_HOVER, this.glow));
            // The picture gets a little bigger under the mouse
            drawPicture(canvas, this.entry, x, y, this.wide, PICTURE, 20, 52, 1);
            if (!on) {
                canvas.round(x, y, this.wide, PICTURE, 20, Look.fade(Look.PAGE, 0.4f - 0.25f * this.glow));
            }
            boolean star = this.entry.isFavourite();
            if (star || this.glow > 0) {
                canvas.pill(x + this.wide - 31, y + 7, 24, 24, Look.fade(Look.GLASS, star ? 1 : this.glow));
                canvas.icon("star", x + this.wide - 19, y + 19, 14, star ? Look.GOLD : Look.fade(Look.TEXT_SOFT, this.glow));
            }
            float middle = y + PICTURE + (HIGH - PICTURE) / 2, room = this.wide - 24;
            if (hasSwitch(this.entry)) {
                canvas.alpha(this.entry.canSwitch() ? 1 : 0.35f);
                drawSwitch(canvas, x + this.wide - SWITCH - 10, middle - 9, SWITCH, 18, on, this.glow);
                canvas.alpha(1);
                room -= SWITCH + 4;
            }
            float size = small(canvas, this.entry.name, 13.5f, 11.5f, Letters.SEMI, room);
            canvas.text(canvas.fit(this.entry.name, size, Letters.SEMI, room), x + 14, middle, size, Letters.SEMI,
                on ? Look.TEXT : Look.TEXT_SOFT, Canvas.Align.LEFT);
        }

        @Override
        protected void drawFocus(Canvas canvas) {
            if (this.isFocused() && ModsScreen.this.minecraft.getLastInputType().isKeyboard()) {
                canvas.round(this.left - 4, this.top - 4, this.wide + 8, HIGH + 8, 24, Look.TEXT);
                canvas.round(this.left - 2, this.top - 2, this.wide + 4, HIGH + 4, 22, Look.PAGE);
            }
        }
    }

    private final class GroupButton extends RoundButton {
        private final Group group;

        GroupButton(Group group) {
            super(Style.BARE, group.icon, net.minecraft.network.chat.Component.literal(group.label()), () -> false, () -> {
                ModsScreen.this.group = group;
                ModsScreen.this.scroll = ModsScreen.this.scrollTo = 0;
                ModsScreen.this.search.setValue("");
                ModsScreen.this.fillCards();
            });
            this.group = group;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            boolean here = ModsScreen.this.group == this.group && ModsScreen.this.query.isBlank();
            canvas.pill(this.left, this.top, this.wide, this.high, here ? Look.GOLD : Look.fade(Look.CARD, this.glow));
            int ink = here ? Look.INK : Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow);
            float middle = this.top + this.high / 2;
            canvas.icon(this.group.icon, this.left + 25, middle, 18, ink);
            canvas.text(this.getMessage().getString(), this.left + 46, middle, 15, Letters.SEMI, ink, Canvas.Align.LEFT);
            long count = ModsScreen.this.entries.stream().filter(this.group.has).count();
            canvas.text(String.valueOf(count), this.left + this.wide - 16, middle, 12, Letters.SEMI, Look.fade(ink, 0.65f), Canvas.Align.RIGHT);
        }
    }

    private static final class Toggle extends RoundButton {
        private final BooleanSupplier on;
        private final BooleanSupplier can;

        Toggle(String label, BooleanSupplier on, Runnable flip, BooleanSupplier can) {
            super(Style.SWITCH, null, net.minecraft.network.chat.Component.literal(label), on, flip);
            this.on = on;
            this.can = can;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            canvas.alpha(this.can.getAsBoolean() ? 1 : 0.35f);
            drawSwitch(canvas, this.left, this.top, this.wide, this.high, this.on.getAsBoolean(), this.glow);
        }
    }

    private static final class StarButton extends RoundButton {
        private final Entry entry;

        StarButton(Entry entry) {
            super(Style.BARE, "star", Words.of("arete.mods.favourites"), () -> false, entry::star);
            this.entry = entry;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            canvas.pill(this.left, this.top, this.wide, this.high, Look.GLASS);
            canvas.icon("star", this.left + this.wide / 2, this.top + this.high / 2, 19,
                this.entry.isFavourite() ? Look.GOLD : Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow));
        }
    }

    private static final class Ink extends RoundButton {
        private final HudPart part;
        private final int number;

        Ink(HudPart part, int number) {
            super(Style.BARE, null, Words.of("arete.set.ink"), () -> false, () -> {
                part.place().ink = number;
                AreteUi.SETTINGS.save();
            });
            this.part = part;
            this.number = number;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            boolean here = this.part.place().ink == this.number;
            if (here) {
                canvas.ring(this.left + 12, this.top + 12, 24, 2, HudPart.INKS[this.number]);
            }
            float size = here ? 14 : 18 + 2 * this.glow;
            canvas.pill(this.left + 12 - size / 2, this.top + 12 - size / 2, size, size, HudPart.INKS[this.number]);
        }
    }

    private interface Change {
        void to(float value);
    }

    /** From half to double the size. */
    private static final class Slider extends RoundButton {
        private static final float LEAST = 0.5f;
        private static final float MOST = 2;
        private final Change change;
        private float value;

        Slider(String label, float value, Change change) {
            super(Style.BARE, null, net.minecraft.network.chat.Component.literal(label), () -> false, () -> {
            });
            this.value = value;
            this.change = change;
        }

        private void set(float value) {
            this.value = Math.clamp(Math.round(value * 20) / 20f, LEAST, MOST);
            this.change.to(this.value);
        }

        private void follow(MouseButtonEvent event) {
            float at = ((float) event.x() / Canvas.guiUnit() - this.left - 8) / (this.wide - 16);
            this.set(LEAST + (MOST - LEAST) * at);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean twice) {
            this.follow(event);
        }

        @Override
        protected void onDrag(MouseButtonEvent event, double dx, double dy) {
            this.follow(event);
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            AreteUi.SETTINGS.save();
        }

        @Override
        public boolean keyPressed(KeyEvent event) {
            if (event.isLeft() || event.isRight()) {
                this.set(this.value + (event.isLeft() ? -0.05f : 0.05f));
                AreteUi.SETTINGS.save();
                return true;
            }
            return false;
        }

        @Override
        protected void draw(Canvas canvas) {
            canvas.text(this.getMessage().getString(), this.left, this.top + 9, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            canvas.text(Math.round(this.value * 100) + "%", this.left + this.wide, this.top + 9, 13, Letters.SEMI, Look.TEXT_SOFT,
                Canvas.Align.RIGHT);
            float knob = this.left + 8 + (this.wide - 16) * (this.value - LEAST) / (MOST - LEAST), middle = this.top + 31;
            canvas.pill(this.left, middle - 3, this.wide, 6, Look.CARD_LIT);
            canvas.pill(this.left, middle - 3, knob - this.left, 6, Look.GOLD);
            float size = 16 + 3 * this.glow;
            canvas.pill(knob - size / 2, middle - size / 2, size, size, this.isFocused() ? Look.GOLD_HOVER : Look.TEXT);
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
