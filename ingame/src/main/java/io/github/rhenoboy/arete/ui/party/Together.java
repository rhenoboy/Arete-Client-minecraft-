package io.github.rhenoboy.arete.ui.party;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Keeps a party on the same server. The leader's game says where it plays, and the others go along: by themselves from
 * the menu or when they played with the leader, and with a button when they are busy somewhere else.
 */
final class Together {
    /** Addresses that only mean something at home. They are not told and not followed. */
    private static final Pattern AT_HOME = Pattern.compile(
        "localhost|[^.:]+|.*\\.local|0\\..*|10\\..*|127\\..*|169\\.254\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|::1?|f[cde].*:.*");
    private static final boolean CHECK = Boolean.getBoolean("arete.check");
    private static final long APART = 2_000;
    private static final long AGAIN = 10_000;

    private static String told;
    private static long toldSince;
    /** The server of the leader that the player already knows about. */
    private static String known;
    /** Where the leader played last. */
    private static String before;
    private static String waiting;

    private Together() {
    }

    static void tick() {
        State state = Social.state();
        State.Party party = !Social.on() || state == null ? null : state.party();
        if (party == null || party.server() == null) {
            told = known = before = waiting = null;
            return;
        }
        if (party.leader().equals(Social.self())) {
            known = before = waiting = null;
            tell(party);
            return;
        }
        told = null;
        follow(party);
    }

    private static void tell(State.Party party) {
        String here = here();
        long now = System.currentTimeMillis();
        if (!here.equals(party.server()) && now - toldSince > (here.equals(told) ? AGAIN : APART)) {
            told = here;
            toldSince = now;
            Social.server(here);
        }
    }

    private static void follow(State.Party party) {
        Minecraft mc = Minecraft.getInstance();
        String server = party.server();
        if (server.isEmpty()) {
            known = waiting = null;
            return;
        }
        if (!server.equals(known)) {
            boolean played = before != null && same(here(), before);
            known = before = server;
            waiting = null;
            if (canGo(party)) {
                if (mc.level == null || played) {
                    waiting = server;
                } else {
                    News.server(party.leader());
                }
            }
        }
        if (waiting != null && !busy(mc)) {
            waiting = null;
            mc.gui.setScreen(new FollowScreen(mc.gui.screen(), party.leader(), server));
        }
    }

    /** While the game loads or connects no other screen may come over it. */
    private static boolean busy(Minecraft mc) {
        var screen = mc.gui.screen();
        //#if 26.2
        boolean loads = mc.gui.overlay() != null;
        //#else
        //$ boolean loads = mc.getOverlay() != null;
        //#endif
        return loads || mc.level == null && screen == null || screen instanceof ConnectScreen || screen instanceof LevelLoadingScreen;
    }

    /** Whether the leader plays somewhere that you are not. */
    static boolean canGo(State.Party party) {
        String server = party.server();
        return server != null && !server.isEmpty() && !party.leader().equals(Social.self()) && forEverybody(server)
            && Minecraft.getInstance().allowsMultiplayer() && !same(here(), server);
    }

    /** Whether the leader still plays there. */
    static boolean isAt(UUID leader, String server) {
        State state = Social.state();
        return state != null && state.party() != null && state.party().leader().equals(leader) && server.equals(state.party().server());
    }

    static void go(String server) {
        Minecraft mc = Minecraft.getInstance();
        ServerData data = new ServerData(server, server, ServerData.Type.OTHER);
        ServerList list = new ServerList(mc);
        list.load();
        for (int i = 0; i < list.size(); i++) {
            if (same(list.get(i).ip, server)) {
                data = list.get(i);
            }
        }
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(server), data, false, null);
    }

    /** The server you play on, or empty. */
    private static String here() {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        if (mc.level == null || mc.isLocalServer() || server == null || server.isLan() || server.isRealm()) {
            return "";
        }
        String address = server.ip.strip().toLowerCase(Locale.ROOT);
        address = address.substring(address.lastIndexOf('@') + 1);
        return forEverybody(address) ? address : "";
    }

    private static boolean forEverybody(String address) {
        return ServerAddress.isValidAddress(address)
            && (CHECK || !AT_HOME.matcher(ServerAddress.parseString(address).getHost().toLowerCase(Locale.ROOT)).matches());
    }

    private static boolean same(String one, String two) {
        return !one.isEmpty() && !two.isEmpty() && ServerAddress.parseString(one).equals(ServerAddress.parseString(two));
    }
}
