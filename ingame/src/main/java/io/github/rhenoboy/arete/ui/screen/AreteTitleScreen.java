package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.party.Lineup;
import io.github.rhenoboy.arete.ui.party.PartyScreen;
import io.github.rhenoboy.arete.ui.party.Social;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;
import com.mojang.realmsclient.RealmsMainScreen;
//#if 26.2
import net.minecraft.client.gui.screens.friends.FriendsOverlayScreen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
//#endif

/**
 * The title screen. You stand in a place of this Minecraft version, and next to you are the worlds and servers you used
 * last. One click goes back to the chosen one.
 */
public class AreteTitleScreen extends TitleScreen {
    private static final int MOST = 5;
    private static final float LEFT = 60;
    private static final float PLAY = 54;
    private static final float BUBBLE = 42;
    private static final float TILE = 40;
    private static final float TITLE = 46;
    private static final ExecutorService PINGS = Executors.newSingleThreadExecutor(
        new ThreadFactoryBuilder().setNameFormat("Arete ping").setDaemon(true).build());

    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final Player player;
    private final Lineup lineup = new Lineup();
    private List<Recent> recents;
    private int chosen;
    private Recent pinged;
    private float middle;
    private float room;

    public AreteTitleScreen() {
        this.player = new Player(this.minecraft);
    }

    private void open(Screen screen) {
        Minecraft mc = this.minecraft;
        mc.gui.setScreen(screen);
    }

    @Override
    public void added() {
        // Worlds and servers can have changed on another screen
        Recent.load(this.minecraft, MOST).thenAcceptAsync(found -> {
            if (this.recents != null) {
                this.recents.forEach(Recent::close);
            }
            this.recents = found;
            this.chosen = 0;
            this.pinged = null;
            if (this.width > 0) {
                this.rebuildWidgets();
            }
        }, this.minecraft);
    }

    @Override
    protected void init() {
        float unit = Canvas.unitNow();
        float width = this.minecraft.getWindow().getWidth() / unit, height = this.minecraft.getWindow().getHeight() / unit;

        this.middle = height * 0.5f;
        this.room = Math.min(width * 0.45f, 640) - LEFT;

        float x = LEFT;
        x = this.tile(x, "world", "menu.singleplayer", () -> this.open(new SelectWorldScreen(this)), true);
        x = this.tile(x, "friends", "menu.multiplayer", this::openMultiplayer, this.minecraft.allowsMultiplayer());
        x = this.tile(x, "mods", "arete.mods", () -> this.open(new ModsScreen(this)), true);
        if (Social.on()) {
            this.tile(x, "party", "arete.party", () -> PartyScreen.open(this), true);
        }

        x = width - 34;
        x = this.small(x, "close", "menu.quit", this.minecraft::stop, true);
        x = this.small(x, "options", "options.title", () -> this.open(new OptionsScreen(this, this.minecraft.options
            //#if 26.3
            //#else
            //$ , false
            //#endif
            )), true);
        x = this.small(x, "accessibility", "options.accessibility",
            () -> this.open(new AccessibilityOptionsScreen(this, this.minecraft.options)), true);
        x = this.small(x, "language", "options.language",
            () -> this.open(new LanguageSelectScreen(this, this.minecraft.options, this.minecraft.getLanguageManager())), true);
        x = this.small(x, "realms", "menu.online", () -> this.open(new RealmsMainScreen(this)), this.minecraft.allowsMultiplayer());
        //#if 26.2
        x = this.small(x, "friends", "arete.friends", () -> OnlineOptionsScreen.confirmFriendsListEnabled(
            //#if 26.4
            this.minecraft, () -> this.open(new FriendsOverlayScreen(this.minecraft, this)), this),
            //#else
            //$ this.minecraft, () -> this.open(new FriendsOverlayScreen(this)), this),
            //#endif
            this.minecraft.allowsMultiplayer());
        //#endif

        boolean empty = this.recents == null || this.recents.isEmpty();
        RoundButton play = new RoundButton(Style.GOLD, empty ? "plus" : "play",
            Words.of(empty ? "arete.new_world" : "arete.play"), () -> false, this::play) {
            @Override
            protected float size() {
                return 17;
            }
        };
        float playWidth = Math.max(156, play.wants()), top = this.middle + 14;
        this.addRenderableWidget(play.place(LEFT, top, playWidth, PLAY));
        int count = empty ? 0 : this.recents.size();
        for (int i = 0; i < count; i++) {
            int index = i;
            this.addRenderableWidget(new Bubble(this.recents.get(i), () -> this.chosen == index, () -> this.choose(index))
                .place(LEFT + playWidth + 14 + i * (BUBBLE + 8), top + (PLAY - BUBBLE) / 2, BUBBLE, BUBBLE));
        }

        RoundButton credits = new CreditsButton(() -> this.open(new CreditsAndAttributionScreen(this)));
        this.addRenderableWidget(credits.place(LEFT, height - 40, 300, 16));
        this.ping();
    }

    private float tile(float x, String icon, String label, Runnable action, boolean active) {
        Tile tile = new Tile(icon, Words.of(label), action);
        float wide = tile.wants();
        this.addRenderableWidget(tile.place(x, this.middle + 14 + PLAY + 14, wide, TILE)).active = active;
        return x + wide + 8;
    }

    private float small(float x, String icon, String label, Runnable action, boolean active) {
        RoundButton button = RoundButton.icon(Style.BARE, icon, Words.of(label), action);
        this.addRenderableWidget(button.place(x - 38, 29, 38, 38)).active = active;
        this.smallLeft = x - 38;
        return x - 42;
    }

    private float smallLeft;

    private void openMultiplayer() {
        this.open(this.minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this));
    }

    private Recent chosen() {
        return this.recents == null || this.recents.isEmpty() ? null : this.recents.get(this.chosen);
    }

    private void choose(int index) {
        // A second click on the same bubble goes there
        if (this.chosen == index) {
            this.play();
            return;
        }
        this.chosen = index;
        this.ping();
    }

    private void play() {
        Recent recent = this.chosen();
        if (recent == null) {
            this.open(new SelectWorldScreen(this));
        } else if (recent.world != null) {
            this.minecraft.createWorldOpenFlows().openWorld(recent.world, () -> this.open(this));
        } else {
            ConnectScreen.startConnecting(this, this.minecraft, ServerAddress.parseString(recent.server.ip), recent.server, false, null);
        }
    }

    /** Asks the chosen server who is there. */
    private void ping() {
        Recent recent = this.chosen();
        if (recent == null || recent.server == null || recent == this.pinged) {
            return;
        }
        this.pinged = recent;
        var server = recent.server;
        server.players = null;
        server.ping = -1;
        PINGS.execute(() -> {
            try {
                this.pinger.pingServer(server, () -> { }, () -> this.minecraft.execute(recent::refreshIcon),
                    EventLoopGroupHolder.remote(this.minecraft.options.useNativeTransport()));
            } catch (Exception e) {
                AreteUi.LOG.debug("{} does not answer", server.ip, e);
            }
        });
    }

    @Override
    public void tick() {
        this.pinger.tick();
    }

    @Override
    public void removed() {
        this.pinger.removeAll();
    }

    //#if 26.4
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        float mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
    //#else
    //$ @Override
    //$ public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    //#endif
        float gui = Canvas.guiUnit();
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.picture(canvas);
            canvas.sideShade(0, 0, canvas.width * 0.62f, canvas.height, Look.fade(Look.PAGE, 0.62f));
        }
        float feetX, feetY, tall;
        try (Canvas canvas = Canvas.open(graphics)) {
            feetX = Backdrop.feetX(canvas);
            feetY = Backdrop.feetY(canvas);
            tall = Backdrop.playerHeight(canvas);
        }
        List<UUID> party = Lineup.others();
        this.lineup.around(graphics, party, feetX, feetY, tall, mouseX / gui, mouseY / gui, Backdrop::shadow);
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.shadow(canvas, 0, 0);
        }
        this.player.draw(graphics, feetX, feetY, tall, mouseX / gui, mouseY / gui);
        try (Canvas canvas = Canvas.open(graphics)) {
            Backdrop.drift(canvas);
            Lineup.names(canvas, party, feetX, feetY, tall);
            this.drawName(canvas, feetX, feetY - tall - 30);
            float left = this.smallLeft - 6;
            canvas.pill(left, 24, canvas.width - 28 - left, 48, Look.GLASS);
            canvas.icon("logo", LEFT + 17, 48, 38, Look.GOLD);
            canvas.text("arete", LEFT + 46, 49, 30, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            this.drawChosen(canvas);
        }
        // Other mods can put their own things on the title screen too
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

    /** Your name with the logo, as others see it in the game. */
    private void drawName(Canvas canvas, float middle, float y) {
        String name = this.minecraft.getUser().getName();
        float wide = canvas.textWidth(name, 16, Letters.SEMI) + 26;
        float left = middle - wide / 2;
        canvas.pill(left - 13, y - 16, wide + 26, 32, Look.GLASS);
        canvas.icon("logo", left + 8, y, 18, Look.GOLD);
        canvas.text(name, left + 26, y, 16, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
    }

    private void drawChosen(Canvas canvas) {
        Recent recent = this.chosen();
        String title, kind, more = "";
        if (recent == null) {
            if (this.recents == null) {
                return;
            }
            title = Words.get("arete.first");
            kind = Words.get("arete.first.more");
        } else {
            title = recent.name;
            kind = Words.get(recent.world != null ? "menu.singleplayer" : "menu.multiplayer");
            more = recent.time > 0 ? Recent.ago(recent.time).getString() : "";
            if (recent.server != null && recent.server.players != null) {
                kind = Words.get("arete.online", String.format("%,d", recent.server.players.online()));
                more = recent.server.ping > 0 ? recent.server.ping + " ms" : more;
            }
        }
        // Long names get smaller before they are cut off
        float size = Math.clamp(TITLE * this.room / canvas.textWidth(title, TITLE, Letters.WIDE), 28, TITLE);
        canvas.text(canvas.fit(title, size, Letters.WIDE, this.room), LEFT, this.middle - 50, size, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(kind, LEFT, this.middle - 12, 15, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(more, LEFT + canvas.textWidth(kind, 15, Letters.SEMI) + 10, this.middle - 12, 15, Letters.SEMI, Look.TEXT_SOFT,
            Canvas.Align.LEFT);
    }

    /** A click on yourself: you wave. */
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        if (super.mouseClicked(event, twice)) {
            return true;
        }
        this.player.wave();
        return false;
    }

    /** A slim button of glass. */
    private static final class Tile extends RoundButton {
        private static final float SIZE = 13.5f;
        private final String picture;

        Tile(String picture, Component label, Runnable action) {
            super(Style.SOFT, null, label, () -> false, action);
            this.picture = picture;
        }

        @Override
        public float wants() {
            return 54 + Canvas.textWidth(this.getMessage().getString(), SIZE, Letters.SEMI, Canvas.unitNow());
        }

        @Override
        protected void draw(Canvas canvas) {
            this.drawFocus(canvas);
            float middle = this.top + this.high / 2;
            canvas.pill(this.left, this.top, this.wide, this.high, Look.mix(Look.GLASS, Look.fade(Look.CARD_HOVER, 0.92f), this.glow));
            canvas.icon(this.picture, this.left + 23, middle, 16, Look.mix(Look.TEXT, Look.GOLD, this.glow));
            canvas.text(this.getMessage().getString(), this.left + 38, middle, SIZE, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        }
    }

    /** The version, and the line about Mojang that belongs on every title screen. */
    private static final class CreditsButton extends RoundButton {
        CreditsButton(Runnable action) {
            super(Style.BARE, null, Words.of("title.credits"), () -> false, action);
        }

        @Override
        protected void draw(Canvas canvas) {
            String version = "Minecraft " + SharedConstants.getCurrentVersion().name()
                + (Minecraft.checkModStatus().shouldReportAsModified() ? Words.get("menu.modded") : "");
            int color = Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow);
            canvas.text(version, this.left, this.top + 8, 11, Letters.MEDIUM, color, Canvas.Align.LEFT);
            canvas.text(this.getMessage().getString(), this.left + canvas.textWidth(version, 11, Letters.MEDIUM) + 14,
                this.top + 8, 11, Letters.MEDIUM, color, Canvas.Align.LEFT);
        }
    }
}
