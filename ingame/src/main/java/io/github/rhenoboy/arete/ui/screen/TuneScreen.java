package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.mods.Entry;
import io.github.rhenoboy.arete.ui.pvp.Burst;
import io.github.rhenoboy.arete.ui.pvp.Crosshair;
import io.github.rhenoboy.arete.ui.pvp.Pvp;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The settings of a PvP module at the left. In a world the rest of the screen stays free, so you see it at once. */
public class TuneScreen extends Screen {
    private static final float WIDE = 372;
    private static final float EDGE = 20;
    private static final float IN = 22;

    private final Screen parent;
    private final Entry.Own entry;
    private final Burst burst;
    private float high;
    private float top;
    /** Where the next row comes. */
    private float row;

    public TuneScreen(Screen parent, Entry.Own entry) {
        super(Component.literal(entry.name));
        this.parent = parent;
        this.entry = entry;
        Burst found = null;
        for (Burst each : Burst.values()) {
            found = each.card().equals(entry.card) ? each : found;
        }
        this.burst = found;
    }

    @Override
    protected void init() {
        this.row = 0;
        this.addRows();
        this.high = 84 + this.row + 72;
        float height = this.minecraft.getWindow().getHeight() / Canvas.unitNow(), shift = (height - this.high) / 2;
        this.top = shift;
        for (var child : this.children()) {
            RoundButton one = (RoundButton) child;
            one.place(one.left, one.top + shift, one.wide, one.high);
        }
        float y = this.top + this.high - 66;
        boolean tries = this.burst != null;
        float half = (WIDE - 32 - 10) / 2;
        this.addRenderableWidget(RoundButton.text(Style.GOLD, "check", Words.of("gui.done"), this::onClose)
            .place(EDGE + 16 + (tries ? half + 10 : 0), y, tries ? half : WIDE - 32, 50));
        if (tries) {
            this.addRenderableWidget(RoundButton.text(Style.SOFT, "play", Words.of("arete.tune.try"), this::play).place(EDGE + 16, y, half, 50));
        }
    }

    private void addRows() {
        this.toggle("on", this.entry::isOn, this.entry::flip);
        if (this.burst != null) {
            Pvp.Effect mine = this.burst.mine();
            this.choice("shape", "arete.shape.", Burst.Shape.values(), () -> mine.shape, value -> mine.shape = value);
            this.inks("color", () -> mine.ink, value -> mine.ink = value);
            this.inks("second", () -> mine.second, value -> mine.second = value);
            this.slider("amount", mine.amount, 0.25f, 2, 0.05f, true, value -> mine.amount = value);
            this.slider("size", mine.size, 0.5f, 2, 0.05f, true, value -> mine.size = value);
            this.toggle("ring", () -> mine.ring, () -> mine.ring ^= true);
            if (this.burst.cuts()) {
                this.toggle("slash", () -> mine.slash, () -> mine.slash ^= true);
            }
            if (this.burst != Burst.KILL) {
                this.toggle("clean", () -> mine.clean, () -> mine.clean ^= true);
            }
            this.choice("sound", "arete.tone.", Burst.Tone.values(), () -> mine.tone, value -> {
                mine.tone = value;
                this.burst.sound(mine);
            });
        } else if (this.entry.card.equals("crosshair")) {
            Pvp.Cross mine = Pvp.get().cross;
            this.choice("shape", "arete.shape.", Crosshair.Shape.values(), () -> mine.shape, value -> mine.shape = value);
            this.inks("color", () -> mine.ink, value -> mine.ink = value);
            this.slider("length", mine.length, 1, 24, 1, false, value -> mine.length = value);
            this.slider("gap", mine.gap, 0, 16, 1, false, value -> mine.gap = value);
            this.slider("thick", mine.thick, 1, 8, 0.5f, false, value -> mine.thick = value);
            this.toggle("dot", () -> mine.dot, () -> mine.dot ^= true);
            this.toggle("round", () -> mine.round, () -> mine.round ^= true);
            this.toggle("edge", () -> mine.edge, () -> mine.edge ^= true);
        } else if (this.entry.card.equals("hurt")) {
            Pvp.Hurt mine = Pvp.get().hurt;
            this.inks("color", () -> mine.ink, value -> mine.ink = value);
            this.slider("strength", mine.strength, 0.1f, 0.95f, 0.05f, true, value -> mine.strength = value);
        } else if (this.entry.card.equals("fire")) {
            Pvp.Fire mine = Pvp.get().fire;
            this.slider("height", mine.height, 0.2f, 1, 0.05f, true, value -> mine.height = value);
        } else if (this.entry.card.equals("pop")) {
            Pvp.Pop mine = Pvp.get().pop;
            this.slider("size", mine.size, 0, 1, 0.05f, true, value -> mine.size = value);
        } else {
            Pvp.Hands mine = Pvp.get().hands;
            this.slider("weapons", mine.weapons, 0.3f, 1.2f, 0.05f, true, value -> mine.weapons = value);
            this.slider("shield", mine.shield, 0.3f, 1.2f, 0.05f, true, value -> mine.shield = value);
            this.slider("totem", mine.totem, 0.3f, 1.2f, 0.05f, true, value -> mine.totem = value);
            this.slider("other", mine.other, 0.3f, 1.2f, 0.05f, true, value -> mine.other = value);
            this.slider("height", mine.height, -0.3f, 0.3f, 0.02f, true, value -> mine.height = value);
        }
    }

    private void toggle(String word, BooleanSupplier on, Runnable flip) {
        this.addRenderableWidget(new Switch(word, on, flip).place(EDGE + IN, 84 + this.row, WIDE - 2 * IN, 28));
        this.row += 40;
    }

    private void slider(String word, float value, float least, float most, float step, boolean percent, Consumer<Float> change) {
        this.addRenderableWidget(new Slide(word, value, least, most, step, percent, change).place(EDGE + IN, 84 + this.row, WIDE - 2 * IN, 40));
        this.row += 50;
    }

    private void inks(String word, IntSupplier now, IntConsumer change) {
        float step = 27;
        for (int i = 0; i < Pvp.INKS.length; i++) {
            this.addRenderableWidget(new Dot(word, i, now, change)
                .place(EDGE + WIDE - IN - 24 - (Pvp.INKS.length - 1 - i) * step, 84 + this.row, 24, 24));
        }
        this.row += 40;
    }

    private void choice(String word, String prefix, Enum<?>[] all, IntSupplier now, IntConsumer change) {
        this.addRenderableWidget(new Choice(word, prefix, all, now, change).place(EDGE + IN, 84 + this.row, WIDE - 2 * IN, 34));
        this.row += 46;
    }

    /** Right in front of you. */
    private void play() {
        var player = this.minecraft.player;
        Pvp.Effect mine = this.burst.mine();
        if (player == null) {
            this.burst.sound(mine);
            return;
        }
        boolean on = mine.on;
        mine.on = true;
        this.burst.at(player.getEyePosition().add(player.getLookAngle().scale(this.burst == Burst.CRYSTAL ? 6 : 3.5)));
        mine.on = on;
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
                canvas.rect(0, 0, canvas.width + 1, canvas.height + 1, Look.fade(Look.PAGE, 0.35f));
                float middle = (canvas.width + EDGE + WIDE) / 2;
                if (this.burst != null) {
                    this.burst.preview(canvas, middle, canvas.height / 2, 2.6f);
                } else if (this.entry.card.equals("crosshair")) {
                    Crosshair.draw(canvas, middle, canvas.height / 2, 2);
                } else if (!this.entry.card.equals("hands")) {
                    try (Canvas big = canvas.zoomed(middle, canvas.height / 2, 2.6f)) {
                        Pvp.draw(big, this.entry.card);
                    }
                } else {
                    canvas.text(Words.get("arete.tune.world"), middle, canvas.height / 2, 20, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
                }
            }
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
            canvas.round(EDGE, this.top, WIDE, this.high, 30, Look.PAGE);
            canvas.text(this.entry.name, EDGE + IN, this.top + 42, 24, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            for (var child : this.children()) {
                if (child instanceof Dot dot && dot.number == 0) {
                    canvas.text(dot.getMessage().getString(), EDGE + IN, dot.top + 12, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
                }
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

    @Override
    public void onClose() {
        AreteUi.SETTINGS.save();
        var mc = this.minecraft;
        mc.gui.setScreen(this.parent);
    }

    /** The game goes on, or an effect would stand still. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class Switch extends RoundButton {
        private final BooleanSupplier on;

        Switch(String word, BooleanSupplier on, Runnable flip) {
            super(Style.SWITCH, null, Words.of("arete.tune." + word), on, () -> {
                flip.run();
                AreteUi.SETTINGS.save();
            });
            this.on = on;
        }

        @Override
        protected void draw(Canvas canvas) {
            canvas.text(this.getMessage().getString(), this.left, this.top + 14, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            boolean focus = this.isFocused() && net.minecraft.client.Minecraft.getInstance().getLastInputType().isKeyboard();
            ModsScreen.drawSwitch(canvas, this.left + this.wide - 42, this.top + 2, 42, 24, this.on.getAsBoolean(), focus ? 1 : this.glow);
        }
    }

    private static final class Dot extends RoundButton {
        private final int number;
        private final IntSupplier now;

        Dot(String word, int number, IntSupplier now, IntConsumer change) {
            super(Style.BARE, null, Words.of("arete.tune." + word), () -> false, () -> {
                change.accept(number);
                AreteUi.SETTINGS.save();
            });
            this.number = number;
            this.now = now;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            boolean here = this.now.getAsInt() == this.number;
            if (here) {
                canvas.ring(this.left + 12, this.top + 12, 24, 2, Pvp.INKS[this.number]);
            }
            float size = here ? 14 : 18 + 2 * this.glow;
            canvas.pill(this.left + 12 - size / 2, this.top + 12 - size / 2, size, size, Pvp.INKS[this.number]);
        }
    }

    /** A click goes to the next one, the left half to the one before. */
    private static final class Choice extends RoundButton {
        private final String prefix;
        private final Enum<?>[] all;
        private final IntSupplier now;
        private final IntConsumer change;

        Choice(String word, String prefix, Enum<?>[] all, IntSupplier now, IntConsumer change) {
            super(Style.SOFT, null, Words.of("arete.tune." + word), () -> false, () -> {
            });
            this.prefix = prefix;
            this.all = all;
            this.now = now;
            this.change = change;
        }

        private void go(int step) {
            this.change.accept(Math.floorMod(this.now.getAsInt() + step, this.all.length));
            AreteUi.SETTINGS.save();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean twice) {
            this.go((float) event.x() / Canvas.guiUnit() < this.left + this.wide - 95 ? -1 : 1);
        }

        @Override
        public void onPress(net.minecraft.client.input.InputWithModifiers input) {
            this.go(1);
        }

        @Override
        protected void draw(Canvas canvas) {
            float x = this.left + this.wide - 190, middle = this.top + this.high / 2;
            canvas.text(this.getMessage().getString(), this.left, middle, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            canvas.pill(x, this.top, 190, this.high, Look.mix(Look.CARD, Look.CARD_HOVER, this.glow));
            String name = this.all[Math.clamp(this.now.getAsInt(), 0, this.all.length - 1)].name().toLowerCase(Locale.ROOT);
            canvas.text(Words.get(this.prefix + name), x + 95, middle, 14, Letters.SEMI, Look.TEXT, Canvas.Align.CENTER);
            canvas.text("\u2039", x + 20, middle, 20, Letters.SEMI, Look.GOLD, Canvas.Align.CENTER);
            canvas.text("\u203a", x + 170, middle, 20, Letters.SEMI, Look.GOLD, Canvas.Align.CENTER);
        }
    }

    private static final class Slide extends RoundButton {
        private final float least;
        private final float most;
        private final float step;
        private final boolean percent;
        private final Consumer<Float> change;
        private float value;

        Slide(String word, float value, float least, float most, float step, boolean percent, Consumer<Float> change) {
            super(Style.BARE, null, Words.of("arete.tune." + word), () -> false, () -> {
            });
            this.value = value;
            this.least = least;
            this.most = most;
            this.step = step;
            this.percent = percent;
            this.change = change;
        }

        private void set(float value) {
            this.value = Math.clamp(Math.round(value / this.step) * this.step, this.least, this.most);
            this.change.accept(this.value);
        }

        private void follow(MouseButtonEvent event) {
            float at = ((float) event.x() / Canvas.guiUnit() - this.left - 8) / (this.wide - 16);
            this.set(this.least + (this.most - this.least) * at);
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
                this.set(this.value + (event.isLeft() ? -this.step : this.step));
                AreteUi.SETTINGS.save();
                return true;
            }
            return false;
        }

        @Override
        protected void draw(Canvas canvas) {
            canvas.text(this.getMessage().getString(), this.left, this.top + 9, 14, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
            String text = this.percent ? Math.round(this.value * 100) + "%"
                : this.value == Math.round(this.value) ? String.valueOf(Math.round(this.value)) : String.valueOf(this.value);
            canvas.text(text, this.left + this.wide, this.top + 9, 13, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.RIGHT);
            float knob = this.left + 8 + (this.wide - 16) * (this.value - this.least) / (this.most - this.least), middle = this.top + 31;
            canvas.pill(this.left, middle - 3, this.wide, 6, Look.CARD_LIT);
            canvas.pill(this.left, middle - 3, knob - this.left, 6, Look.GOLD);
            float size = 16 + 3 * this.glow;
            canvas.pill(knob - size / 2, middle - size / 2, size, size, this.isFocused() ? Look.GOLD_HOVER : Look.TEXT);
        }
    }
}
