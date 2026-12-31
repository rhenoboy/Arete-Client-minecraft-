package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;

/** Tells you in the corner of the screen when a friend wants something or something changed. */
public final class News implements Toast {
    private static final float WIDE = 340;
    private static final float HIGH = 72;
    private static final long SHOWN = 6000;
    private static final long INVITE_SHOWN = 12000;

    private final UUID player;
    private final String what;
    private final boolean more;
    /** What a friend wrote, or null. */
    private final String said;
    private Visibility wanted = Visibility.SHOW;

    private News(UUID player, String what, boolean more, String said) {
        this.said = said;
        this.player = player;
        this.what = what;
        this.more = more;
    }

    private static void show(UUID player, String what, boolean more) {
        show(player, what, more, null);
    }

    private static void show(UUID player, String what, boolean more, String said) {
        Minecraft mc = Minecraft.getInstance();
        // The screen itself already shows it
        if (!(mc.gui.screen() instanceof PartyScreen)) {
            mc.gui.toastManager().addToast(new News(player, what, more, said));
        }
    }

    /** The leader went to a server while you play somewhere else. */
    static void server(UUID leader) {
        show(leader, "server", true);
    }

    /** Voice only needs your Discord now. */
    static void voice() {
        show(Social.self(), "voice", true);
    }

    /** Somebody in the party wrote something. */
    static void said(UUID by, String text) {
        show(by, "said", false, text);
    }

    static void compare(State before, State now) {
        List<State.Invite> invited = before == null ? List.of() : before.invites();
        now.invites().stream().filter(invite -> !invited.contains(invite)).forEach(invite -> show(invite.by(), "invites", true));
        if (before == null) {
            return;
        }
        now.askedYou().stream().filter(player -> !before.askedYou().contains(player)).forEach(player -> show(player, "asks", true));
        now.friends().stream().map(State.Friend::player)
            .filter(player -> !before.isFriend(player) && before.youAsked().contains(player))
            .forEach(player -> show(player, "friends", false));
        if (before.party() != null && now.party() != null && before.party().id().equals(now.party().id())) {
            Set<UUID> old = players(before.party()), here = players(now.party());
            here.stream().filter(player -> !old.contains(player)).forEach(player -> show(player, "joined", false));
            old.stream().filter(player -> !here.contains(player)).forEach(player -> show(player, "left", false));
        } else if (before.party() != null && now.party() == null) {
            players(before.party()).stream().filter(player -> !player.equals(Social.self())).findFirst()
                .ifPresent(player -> show(player, "over", false));
        }
    }

    private static Set<UUID> players(State.Party party) {
        Set<UUID> players = new HashSet<>();
        party.members().forEach(member -> players.add(member.player()));
        return players;
    }

    static void no(String reason, UUID player) {
        PartyScreen.problem(Words.has("arete.party.no." + reason) ? reason : "wrong", player);
    }

    @Override
    public Visibility getWantedVisibility() {
        return this.wanted;
    }

    @Override
    public void update(ToastManager toasts, long shown) {
        Minecraft mc = Minecraft.getInstance();
        boolean over = shown > (this.more ? INVITE_SHOWN : SHOWN) * toasts.getNotificationDisplayTimeMultiplier();
        this.wanted = over || mc.gui.screen() instanceof PartyScreen ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public int width() {
        return Math.round((WIDE + Look.EDGE) * Canvas.guiUnit());
    }

    @Override
    public int height() {
        return Math.round((HIGH + 8) * Canvas.guiUnit());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long shown) {
        try (Canvas canvas = Canvas.open(graphics)) {
            float y = 8, middle = y + HIGH / 2;
            canvas.round(0, y, WIDE, HIGH, 24, Look.PAGE);
            Faces.draw(canvas, this.player, 38, middle, 44, Look.PAGE);
            float room = WIDE - 72 - 20;
            canvas.text(canvas.fit(Names.name(this.player), 17, Letters.SEMI, room), 72, middle - 11, 17, Letters.SEMI,
                Look.TEXT, Canvas.Align.LEFT);
            // The key only works while you play
            Minecraft mc = Minecraft.getInstance();
            boolean key = this.more && mc.gui.screen() == null;
            String what = this.said != null ? this.said : Words.get("arete.party.news." + this.what) + (key ? Words.get("arete.party.news.key", PartyScreen.key()) : "");
            canvas.text(canvas.fit(what, 13, Letters.SEMI, room), 72, middle + 12, 13, Letters.SEMI,
                this.more ? Look.GOLD : this.said != null ? Look.TEXT : Look.TEXT_SOFT, Canvas.Align.LEFT);
        }
    }
}
