package io.github.rhenoboy.arete.ui.party;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.wear.Share;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.ProfileKeyPair;

/**
 * The connection to Arete's own service for friends and parties. It is open while the game is open, so that friends see
 * that you are here. Everything outside {@link Line} runs on the game's own thread.
 */
public final class Social {
    /** The property is for testing. Empty means no service: then nothing is ever sent. */
    private static final String SERVICE = System.getProperty("arete.players", "https://arete-players.rhenoboy-fortnite.workers.dev");
    private static final Gson GSON = new Gson();
    private static final long PING = TimeUnit.SECONDS.toMillis(45);
    private static final long FIRST_WAIT = TimeUnit.SECONDS.toMillis(5);
    private static final long LONGEST_WAIT = TimeUnit.MINUTES.toMillis(5);
    /** The service says so when the same player opened a second game. */
    private static final int STARTED_ELSEWHERE = 4409;

    public enum Status {
        OFF, CONNECTING, ON, ELSEWHERE
    }

    private static HttpClient client;
    private static Line line;
    private static State state;
    private static Status status = Status.OFF;
    private static int changes;
    private static long nextTry;
    private static long wait = FIRST_WAIT;

    private Social() {
    }

    /** Whether there is a service at all. Without it nothing of friends and parties is shown. */
    public static boolean exists() {
        return !SERVICE.isEmpty();
    }

    /** Whether the player wants friends and parties too. */
    public static boolean on() {
        return exists() && AreteUi.SETTINGS.friends;
    }

    public static Status status() {
        return status;
    }

    /** Null until the service answered. */
    public static State state() {
        return state;
    }

    /** Whether this friend or member of your party has the game open now. */
    public static boolean plays(UUID player) {
        return state != null && status == Status.ON && (has(state.friends(), player) || state.party() != null && has(state.party().members(), player));
    }

    private static boolean has(List<State.Friend> players, UUID player) {
        for (State.Friend friend : players) {
            if (friend.here() && friend.player().equals(player)) {
                return true;
            }
        }
        return false;
    }

    /** Goes up with every change, so a screen knows when to draw itself again. */
    public static int changes() {
        return changes;
    }

    public static UUID self() {
        return Minecraft.getInstance().getUser().getProfileId();
    }

    public static void tick() {
        if (!exists()) {
            return;
        }
        Voice.tick();
        Together.tick();
        if (!on()) {
            forget();
            return;
        }
        long now = System.currentTimeMillis();
        if (line != null) {
            line.keep(now);
        } else if (status != Status.ELSEWHERE && now >= nextTry) {
            connect();
        }
    }

    /** The player turned it off. */
    private static void forget() {
        if (line != null || state != null || status != Status.OFF) {
            if (line != null) {
                line.close();
            }
            line = null;
            state = null;
            nextTry = 0;
            wait = FIRST_WAIT;
            set(Status.OFF);
        }
    }

    /** Tries again now instead of later. */
    public static void retry() {
        if (on() && line == null) {
            connect();
        }
    }

    public static void stop() {
        Voice.stop();
        if (line != null) {
            line.close();
        }
    }

    private static void connect() {
        Line opening = new Line();
        line = opening;
        set(Status.CONNECTING);
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        }
        Minecraft.getInstance().getProfileKeyPairManager().prepareKeyPair().thenCompose(keys -> {
            opening.keys = keys.orElseThrow(() -> new IllegalStateException("Minecraft has no key for this player"));
            return client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10))
                .buildAsync(URI.create(SERVICE.replaceFirst("^http", "ws") + "/social"), opening);
        }).exceptionally(e -> {
            opening.lost(-1, e);
            return null;
        });
    }

    private static void set(Status now) {
        status = now;
        changes++;
    }

    public static void add(UUID player) {
        say("add", "player", player.toString());
    }

    public static void remove(UUID player) {
        say("remove", "player", player.toString());
    }

    public static void invite(UUID player) {
        say("invite", "player", player.toString());
    }

    public static void kick(UUID player) {
        say("kick", "player", player.toString());
    }

    public static void join(String party) {
        say("join", "party", party);
    }

    public static void decline(String party) {
        say("decline", "party", party);
    }

    public static void leave() {
        say("leave", "party", "");
    }

    /** The leader tells the party on which server they play. */
    static void server(String address) {
        say("server", "address", address);
    }

    /** Writes something to everybody in the party. */
    static void write(String text) {
        say("say", "text", text);
    }

    /** Whether what you wear reaches other players now. */
    public static boolean shares() {
        return line != null && status == Status.ON && line.shares;
    }

    /** For what players wear and do, see {@link Share}. */
    public static void share(JsonObject message) {
        if (shares()) {
            line.send(message.toString());
        }
    }

    private static void say(String what, String key, String value) {
        if (line != null && status == Status.ON) {
            line.send(GSON.toJson(Map.of("do", what, key, value)));
        }
    }

    private static void hear(JsonObject message) {
        if (message.has("state")) {
            State before = state;
            state = GSON.fromJson(message.get("state"), State.class);
            wait = FIRST_WAIT;
            if (status != Status.ON) {
                Share.start();
                AreteUi.LOG.info("Friends: connected");
            }
            set(Status.ON);
            Chat.follow(state);
            News.compare(before, state);
        } else if (message.has("said")) {
            JsonObject said = message.getAsJsonObject("said");
            Chat.hear(said.get("party").getAsString(), UUID.fromString(said.get("by").getAsString()), said.get("text").getAsString());
        } else if (message.has("wear")) {
            Share.hear(message.getAsJsonObject("wear"));
        } else if (message.has("no")) {
            var player = message.get("player");
            News.no(message.get("no").getAsString(),
                player == null || player.isJsonNull() ? null : UUID.fromString(player.getAsString()));
        }
    }

    /** One connection. Its methods are called by the network, and hand everything over to the game's thread. */
    private static final class Line implements WebSocket.Listener {
        private final StringBuilder text = new StringBuilder();
        private volatile ProfileKeyPair keys;
        private volatile WebSocket socket;
        private volatile boolean shares;
        private volatile long heard = System.currentTimeMillis();
        private long pinged = System.currentTimeMillis();
        private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);

        @Override
        public void onOpen(WebSocket socket) {
            this.socket = socket;
            socket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket socket, CharSequence part, boolean last) {
            this.heard = System.currentTimeMillis();
            this.text.append(part);
            if (last) {
                String all = this.text.toString();
                this.text.setLength(0);
                if (!all.equals("pong")) {
                    this.read(all);
                }
            }
            socket.request(1);
            return null;
        }

        private void read(String all) {
            try {
                JsonObject message = GSON.fromJson(all, JsonObject.class);
                if (message.has("nonce")) {
                    this.shares = message.has("shares");
                    this.send(login(message.get("nonce").getAsString(), this.keys));
                } else {
                    Minecraft.getInstance().execute(() -> {
                        if (line == this) {
                            hear(message);
                        }
                    });
                }
            } catch (JsonParseException | IllegalStateException | GeneralSecurityException e) {
                this.lost(-1, e);
            }
        }

        @Override
        public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
            this.lost(code, null);
            return null;
        }

        @Override
        public void onError(WebSocket socket, Throwable e) {
            this.lost(-1, e);
        }

        synchronized void send(String message) {
            WebSocket socket = this.socket;
            if (socket != null) {
                // One after the other: a WebSocket refuses a second text while it sends the first
                this.sending = this.sending.handle((done, e) -> null).thenCompose(done -> socket.sendText(message, true));
            }
        }

        void keep(long now) {
            if (now - this.pinged > PING) {
                this.pinged = now;
                this.send("ping");
            }
            if (now - this.heard > 2 * PING + 10_000) {
                this.lost(-1, null);
            }
        }

        void close() {
            WebSocket socket = this.socket;
            if (socket != null) {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "");
            }
        }

        void lost(int code, Throwable e) {
            Minecraft.getInstance().execute(() -> {
                if (line != this) {
                    return;
                }
                AreteUi.LOG.info("Friends: no connection, code {}{}", code, e == null ? "" : ", " + e);
                if (this.socket != null) {
                    this.socket.abort();
                }
                line = null;
                nextTry = System.currentTimeMillis() + wait;
                wait = Math.min(LONGEST_WAIT, wait * 2);
                set(code == STARTED_ELSEWHERE ? Status.ELSEWHERE : Status.OFF);
            });
        }
    }

    /**
     * Proves who you are with the key that Minecraft holds for you, which Mojang signed. The service never sees anything
     * that could sign in for you.
     */
    private static String login(String nonce, ProfileKeyPair keys) throws GeneralSecurityException {
        var owned = keys.publicKey().data();
        JsonObject message = new JsonObject();
        message.addProperty("service", "arete-social");
        message.addProperty("player", self().toString());
        message.addProperty("nonce", nonce);
        message.addProperty("key", base64(owned.key().getEncoded()));
        message.addProperty("keyExpires", owned.expiresAt().toEpochMilli());
        message.addProperty("keySignature", base64(owned.keySignature()));
        String text = GSON.toJson(message);
        Signature signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(keys.privateKey());
        signer.update(text.getBytes(StandardCharsets.UTF_8));
        return GSON.toJson(Map.of("text", text, "signature", base64(signer.sign())));
    }

    private static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }
}
