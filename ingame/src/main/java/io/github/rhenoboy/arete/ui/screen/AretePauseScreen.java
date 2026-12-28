package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import io.github.rhenoboy.arete.ui.mixin.PauseScreenAccess;
import io.github.rhenoboy.arete.ui.music.Music;
import io.github.rhenoboy.arete.ui.music.MusicButton;
import io.github.rhenoboy.arete.ui.music.MusicPart;
import io.github.rhenoboy.arete.ui.party.PartyScreen;
import io.github.rhenoboy.arete.ui.party.Social;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.social.SocialInteractionsScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
//#if 26.3
import net.minecraft.client.gui.screens.WorldOptionsScreen;
//#else
//#if 26.2
//$ import net.minecraft.client.gui.screens.MultiplayerOptionsScreen;
//#else
//$ import net.minecraft.client.gui.screens.ShareToLanScreen;
//#endif
//#endif

/** The pause menu. Your world stays in the middle, everything you can do is on the steps around it. */
public class AretePauseScreen extends PauseScreen {
    private static final float STEP_HEIGHT = 112;
    private static final float BUBBLE = 54;
    private static final float SPACE = 96;

    private float topStep;
    private float bottomStep;
    private float musicX;
    private float musicY;
    private List<MusicButton> music = List.of();

    public AretePauseScreen() {
        super(true);
    }

    private record Choice(String icon, String label, Runnable action) {
    }

    private void open(Screen screen) {
        var mc = this.minecraft;
        mc.gui.setScreen(screen);
    }

    @Override
    protected void init() {
        // Other mods add their buttons to Minecraft's menu
        super.init();
        List<AbstractButton> others = OtherButtons.of(this.children());
        this.clearWidgets();

        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;
        this.topStep = 80 + Canvas.textWidth(Words.get("menu.paused"), 20, Letters.WIDE, unit) + 32;

        RoundButton leave = RoundButton.text(Style.SOFT, "leave",
            Component.literal(Words.english(CommonComponents.disconnectButtonLabel(this.minecraft.isLocalServer()))), this::leave);
        float leaveWidth = leave.wants();
        this.addRenderableWidget(leave.place(width - Look.EDGE - 14 - leaveWidth, 26, leaveWidth, 42));

        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice("advancements", "gui.advancements",
            () -> this.open(new AdvancementsScreen(this.minecraft.player.connection.getAdvancements(), this))));
        choices.add(new Choice("stats", "gui.stats", () -> this.open(new StatsScreen(this, this.minecraft.player.getStats()))));
        choices.add(this.worldChoice());
        ((PauseScreenAccess) this).arete$customAdditions().ifPresent(dialog -> choices.add(new Choice("link", "arete.server_links",
            () -> this.minecraft.player.connection.showDialog((net.minecraft.core.Holder<net.minecraft.server.dialog.Dialog>) dialog, this))));
        if (Social.on()) {
            choices.add(new Choice("party", "arete.party", () -> PartyScreen.open(this)));
        }
        choices.add(new Choice("mods", "arete.mods", () -> this.open(new ModsScreen(this))));
        choices.add(new Choice("options", "options.title", () -> this.open(new OptionsScreen(this, this.minecraft.options
            //#if 26.3
            //#else
            //$ , true
            //#endif
            ))));

        RoundButton back = RoundButton.text(Style.GOLD, "play", Words.of("menu.returnToGame"), this::onClose);
        float backWidth = Math.max(210, back.wants()), top = height - STEP_HEIGHT;
        this.addRenderableWidget(back.place(width - Look.EDGE - backWidth, height - Look.EDGE - 68, backWidth, 68));
        this.bottomStep = Look.EDGE + backWidth + 24 + choices.size() * SPACE;
        for (int i = 0; i < choices.size(); i++) {
            Choice choice = choices.get(i);
            float middle = width - this.bottomStep + 14 + (i + 0.5f) * SPACE;
            this.addRenderableWidget(new Labelled(choice).place(middle - BUBBLE / 2, top + 14, BUBBLE, BUBBLE));
        }
        float free = HudPart.MUSIC.isOn() ? top - 40 - MusicPart.Card.HEIGHT : top - 20;
        OtherButtons.column(others, width - Look.EDGE - 14, 80, free).forEach(this::addRenderableWidget);
        if (HudPart.MUSIC.isOn()) {
            this.musicX = width - Look.EDGE - 20 - MusicPart.Card.WIDTH;
            this.musicY = top - 20 - MusicPart.Card.HEIGHT;
            this.music = MusicButton.all(this.musicX, this.musicY);
            this.music.forEach(this::addRenderableWidget);
        }
    }

    private Choice worldChoice() {
        boolean own = this.minecraft.hasSingleplayerServer();
        //#if 26.3
        if (own) {
            return new Choice("world", "arete.world", () -> this.open(new WorldOptionsScreen(this, this.minecraft.level)));
        }
        //#else
        //#if 26.2
        //$ if (own) {
        //$     return new Choice("lan", "arete.lan", () -> this.open(new MultiplayerOptionsScreen(this)));
        //$ }
        //#else
        //$ if (own && !this.minecraft.getSingleplayerServer().isPublished()) {
        //$     return new Choice("lan", "arete.lan", () -> this.open(new ShareToLanScreen(this)));
        //$ }
        //#endif
        //#endif
        return new Choice("friends", "arete.players", () -> this.open(new SocialInteractionsScreen(this)));
    }

    private void leave() {
        this.minecraft.getReportingContext().draftReportHandled(this.minecraft, this,
            () -> this.minecraft.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE), true);
    }

    //#if 26.4
    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        this.extractBlurredBackground(graphics);
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        try (Canvas canvas = Canvas.open(graphics)) {
            canvas.shade(0, canvas.height * 0.45f, canvas.width, canvas.height * 0.55f, Look.fade(Look.PAGE, 0), Look.fade(Look.PAGE, 0.7f));
            canvas.steps(this.topStep, 70, this.bottomStep, STEP_HEIGHT);
            canvas.icon("logo", 42, 35, 32, Look.GOLD);
            canvas.text(Words.get("menu.paused"), 68, 36, 20, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            this.drawPlace(canvas);
            Music.Song song = Music.song();
            this.music.forEach(button -> button.follow(song));
            if (song != null && !this.music.isEmpty()) {
                MusicPart.Card.draw(canvas, song, this.musicX, this.musicY);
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

    /** The name of the world and what day it is there. */
    private void drawPlace(Canvas canvas) {
        var mc = this.minecraft;
        String name = mc.hasSingleplayerServer() ? mc.getSingleplayerServer().getWorldData().getLevelName()
            : mc.getCurrentServer() != null ? mc.getCurrentServer().name : "Minecraft";
        float x = Look.EDGE + 28, bottom = canvas.height - Look.EDGE;
        float room = canvas.width - this.bottomStep - Look.ROUND - x;
        if (room < 120 || mc.level == null) {
            return;
        }
        float size = Math.clamp(46 * room / canvas.textWidth(name, 46, Letters.WIDE), 26, 46);
        canvas.text(canvas.fit(name, size, Letters.WIDE, room), x, bottom - 74, size, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        long time = mc.level.getOverworldClockTime();
        String day = Words.get("arete.day", time / 24000 + 1);
        canvas.text(day, x, bottom - 36, 17, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(clock(time), x + canvas.textWidth(day, 17, Letters.SEMI) + 12, bottom - 36, 17, Letters.SEMI,
            Look.TEXT_SOFT, Canvas.Align.LEFT);
    }

    /** The time in the world. A day starts at 6 in the morning. */
    public static String clock(long time) {
        long minutes = (time % 24000 * 60 / 1000 + 6 * 60) % (24 * 60);
        return String.format("%02d:%02d", minutes / 60, minutes % 60);
    }

    /** A round icon with its name below. */
    private static final class Labelled extends RoundButton {
        private final String icon;

        Labelled(Choice choice) {
            super(Style.SOFT, choice.icon, Words.of(choice.label), () -> false, choice.action);
            this.icon = choice.icon;
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            float x = this.left + this.wide / 2, y = this.top + this.high / 2;
            canvas.pill(this.left, this.top, this.wide, this.high, Look.mix(Look.CARD, Look.CARD_HOVER, this.glow));
            canvas.icon(this.icon, x, y, 24, Look.TEXT);
            String label = canvas.fit(this.getMessage().getString(), 12, Letters.SEMI, SPACE - 6);
            canvas.text(label, x, this.top + this.high + 14, 12, Letters.SEMI,
                Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow), Canvas.Align.CENTER);
        }
    }
}
