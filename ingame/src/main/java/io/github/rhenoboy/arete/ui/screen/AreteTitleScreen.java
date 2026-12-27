package io.github.rhenoboy.arete.ui.screen;

import static io.github.rhenoboy.arete.ui.screen.RoundButton.Style;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.List;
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
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;
import com.mojang.realmsclient.RealmsMainScreen;
//#if 26.2
import net.minecraft.client.gui.screens.friends.FriendsOverlayScreen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
//#endif

/**
 * The title screen: the launcher's home, inside the game. You stand on the step at the bottom, next to the worlds and
 * servers you used last. One click goes back to the chosen one.
 */
public class AreteTitleScreen extends TitleScreen {
    private static final int MOST = 5;
    private static final float STEP_HEIGHT = 96;
    private static final float BUBBLE = 64;
    private static final ExecutorService PINGS = Executors.newSingleThreadExecutor(
        new ThreadFactoryBuilder().setNameFormat("Arete ping").setDaemon(true).build());

    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final Player player;
    private List<Recent> recents;
    private int chosen;
    private Recent pinged;
    private float topStep;
    private float bottomStep;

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

        float x = 186;
        x = this.nav(x, "menu.singleplayer", () -> this.open(new SelectWorldScreen(this)), true);
        x = this.nav(x, "menu.multiplayer", this::openMultiplayer, this.minecraft.allowsMultiplayer());
        if (Links.hasMods()) {
            x = this.nav(x, "arete.mods", () -> this.open(Links.mods(this)), true);
        }
        this.topStep = x + 14;

        x = width - Look.EDGE - 14;
        x = this.small(x, "close", "menu.quit", this.minecraft::stop, true);
        x = this.small(x, "options", "options.title", () -> this.open(new OptionsScreen(this, this.minecraft.options
            //#if 26.3
            //#else
            //$ , false
            //#endif
            )), true);
        x = this.small(x, "sliders", "arete.menu", () -> this.open(new AreteMenuScreen(this)), true);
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
        RoundButton play = RoundButton.text(Style.GOLD, empty ? "plus" : "play",
            Component.translatable(empty ? "arete.new_world" : "arete.play"), this::play);
        float playWidth = Math.max(190, play.wants());
        float top = height - STEP_HEIGHT;
        this.addRenderableWidget(play.place(width - Look.EDGE - playWidth, top + 14, playWidth, BUBBLE));
        int count = empty ? 0 : this.recents.size();
        this.bottomStep = Look.EDGE + playWidth + 18 + count * (BUBBLE + 8);
        for (int i = 0; i < count; i++) {
            int index = i;
            this.addRenderableWidget(new Bubble(this.recents.get(i), () -> this.chosen == index, () -> this.choose(index))
                .place(width - this.bottomStep + 16 + i * (BUBBLE + 8), top + 14, BUBBLE, BUBBLE));
        }

        RoundButton credits = new CreditsButton(() -> this.open(new CreditsAndAttributionScreen(this)));
        this.addRenderableWidget(credits.place(Look.EDGE + 28, height - Look.EDGE - 34, 250, 16));
        this.ping();
    }

    private float nav(float x, String label, Runnable action, boolean active) {
        RoundButton button = RoundButton.text(Style.BARE, null, Component.translatable(label), action);
        float wide = button.wants();
        this.addRenderableWidget(button.place(x, 15, wide, 40)).active = active;
        return x + wide + 4;
    }

    private float small(float x, String icon, String label, Runnable action, boolean active) {
        RoundButton button = RoundButton.icon(Style.BARE, icon, Component.translatable(label), action);
        this.addRenderableWidget(button.place(x - 38, 25, 38, 38)).active = active;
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
            Backdrop.draw(canvas);
            canvas.steps(this.topStep, 70, this.bottomStep, STEP_HEIGHT);
            float left = this.smallLeft - 6;
            canvas.pill(left, 20, canvas.width - Look.EDGE - 8 - left, 48, Look.GLASS);
            canvas.icon("logo", 42, 35, 32, Look.GOLD);
            canvas.text("arete", 66, 36, 26, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
            this.drawChosen(canvas);
        }
        float width = this.minecraft.getWindow().getWidth() / Canvas.unitNow();
        float height = this.minecraft.getWindow().getHeight() / Canvas.unitNow();
        this.player.draw(graphics, width - this.bottomStep / 2 - 20, height - STEP_HEIGHT + 12, 250, mouseX / gui, mouseY / gui);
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

    private void drawChosen(Canvas canvas) {
        Recent recent = this.chosen();
        float x = Look.EDGE + 28, bottom = canvas.height - Look.EDGE;
        float room = canvas.width - this.bottomStep - Look.ROUND - x;
        if (recent == null) {
            if (this.recents != null) {
                String first = canvas.fit(I18n.get("arete.first"), 50, Letters.WIDE, room);
                canvas.text(first, x, bottom - 98, 50, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
                canvas.text(I18n.get("arete.first.more"), x, bottom - 58, 17, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
            }
            return;
        }
        // Long names get smaller before they are cut off
        float size = Math.clamp(58 * room / canvas.textWidth(recent.name, 58, Letters.WIDE), 34, 58);
        canvas.text(canvas.fit(recent.name, size, Letters.WIDE, room), x, bottom - 98, size, Letters.WIDE, Look.TEXT, Canvas.Align.LEFT);
        String kind = I18n.get(recent.world != null ? "menu.singleplayer" : "menu.multiplayer");
        String more = recent.time > 0 ? Recent.ago(recent.time).getString() : "";
        if (recent.server != null && recent.server.players != null) {
            kind = I18n.get("arete.online", String.format("%,d", recent.server.players.online()));
            more = recent.server.ping > 0 ? recent.server.ping + " ms" : more;
        }
        canvas.text(kind, x, bottom - 58, 17, Letters.SEMI, Look.TEXT, Canvas.Align.LEFT);
        canvas.text(more, x + canvas.textWidth(kind, 17, Letters.SEMI) + 12, bottom - 58, 17, Letters.SEMI, Look.TEXT_SOFT, Canvas.Align.LEFT);
    }

    /** The version, and the line about Mojang that belongs on every title screen. */
    private static final class CreditsButton extends RoundButton {
        CreditsButton(Runnable action) {
            super(Style.BARE, null, Component.translatable("title.credits"), () -> false, action);
        }

        @Override
        protected void draw(Canvas canvas) {
            String version = "Minecraft " + SharedConstants.getCurrentVersion().name()
                + (Minecraft.checkModStatus().shouldReportAsModified() ? I18n.get("menu.modded") : "");
            int color = Look.mix(Look.TEXT_SOFT, Look.TEXT, this.glow);
            canvas.text(version, this.left, this.top + 8, 11, Letters.MEDIUM, color, Canvas.Align.LEFT);
            canvas.text(this.getMessage().getString(), this.left + canvas.textWidth(version, 11, Letters.MEDIUM) + 14,
                this.top + 8, 11, Letters.MEDIUM, color, Canvas.Align.LEFT);
        }
    }
}
