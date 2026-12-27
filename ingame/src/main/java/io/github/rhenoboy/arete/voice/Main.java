package io.github.rhenoboy.arete.voice;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Holds the voice call, as a small program beside the game. So a mistake in Discord's library can't take the game down,
 * and nothing of it is loaded for somebody who does not use voice. It stops by itself when the game stops.
 *
 * <p>The game writes one order per line, the words apart with spaces: `link`, `unlink`, `join secret player`, `leave`,
 * `mute true`, `deaf true`. It gets lines back:
 * `account unlinked|linking|connecting|ready`, `call off|joining|on|failed`, `in player`, `out player`,
 * `speaking player true`, `muted player true` and `problem what`.
 */
public final class Main {
    private static final int READY = 3;
    private static final int DISCONNECTED = 0;
    private static final int CALL_CONNECTED = 4;
    private static final long TURN = 20;
    private static final long[] WAITS = {5_000, 30_000, 120_000};

    private final BlockingQueue<String> orders = new LinkedBlockingQueue<>();
    private final PrintStream out;
    private final Path tokenFile;
    private final Sdk sdk;
    /** Who a Discord user is in Minecraft, for everyone in the call. */
    private final Map<Long, String> players = new HashMap<>();
    private final Map<Runnable, Long> later = new HashMap<>();

    private boolean ready;
    private boolean linking;
    private String secret;
    private String player;
    private String joining;
    private Sdk.Call call;
    private int accountTries;
    private int callTries;

    private Main(PrintStream out, Path library, long app, Path tokenFile) {
        this.out = out;
        this.tokenFile = tokenFile;
        this.sdk = new Sdk(library, app);
    }

    /** Takes the library of Discord, the id of the app at Discord and the file for the sign-in. */
    public static void main(String[] args) throws InterruptedException {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        // Whatever else is printed must not get between the lines for the game
        System.setOut(System.err);
        Main main = new Main(out, Path.of(args[0]), Long.parseLong(args[1]), Path.of(args[2]));
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null;) {
                    main.orders.add(line);
                }
            } catch (IOException e) {
                // The game is gone
            }
            main.orders.add("stop");
        }, "orders");
        reader.setDaemon(true);
        reader.start();
        main.work();
    }

    private void tell(String line) {
        this.out.println(line);
    }

    private void work() throws InterruptedException {
        this.sdk.onStatus((status, error) -> this.statusChanged(status));
        this.sdk.onTokenEnds(this::signIn);
        this.signIn();
        while (true) {
            String order = this.orders.poll(TURN, TimeUnit.MILLISECONDS);
            if (order != null && !this.follow(order.split(" "))) {
                return;
            }
            long now = System.currentTimeMillis();
            Map.copyOf(this.later).forEach((what, when) -> {
                if (when <= now) {
                    this.later.remove(what);
                    what.run();
                }
            });
            this.sdk.run();
        }
    }

    /** False when it is time to stop. */
    private boolean follow(String[] order) throws InterruptedException {
        switch (order[0]) {
            case "link" -> this.link();
            case "unlink" -> {
                this.hangUp();
                this.forget();
                this.ready = false;
                this.sdk.disconnect();
                this.tell("account unlinked");
            }
            case "join" -> {
                if (!order[1].equals(this.secret)) {
                    this.hangUp();
                    this.secret = order[1];
                    this.player = order[2];
                    this.callTries = 0;
                    this.join();
                }
            }
            case "leave" -> {
                this.secret = null;
                this.hangUp();
            }
            case "mute" -> this.sdk.muteSelf(Boolean.parseBoolean(order[1]));
            case "deaf" -> this.sdk.deafenSelf(Boolean.parseBoolean(order[1]));
            case "stop" -> {
                this.secret = null;
                this.hangUp();
                // Gives the SDK a moment to tell Discord
                for (int i = 0; i < 25; i++) {
                    this.sdk.run();
                    Thread.sleep(TURN);
                }
                return false;
            }
            default -> {
            }
        }
        return true;
    }

    // ---- The account

    private void link() {
        if (this.linking || this.ready) {
            return;
        }
        this.linking = true;
        this.tell("account linking");
        this.sdk.link((error, access, refresh) -> {
            this.linking = false;
            if (error != null) {
                this.tell("problem link " + error);
                this.tell("account unlinked");
                return;
            }
            this.accountTries = 0;
            this.use(access, refresh);
        });
    }

    /** Signs in with what was saved, without asking the player. */
    private void signIn() {
        String saved = null;
        try {
            saved = Files.exists(this.tokenFile) ? Files.readString(this.tokenFile).strip() : null;
        } catch (IOException e) {
            e.printStackTrace();
        }
        if (saved == null || saved.isEmpty()) {
            this.tell("account unlinked");
            return;
        }
        this.tell("account connecting");
        this.sdk.refresh(saved, (error, access, refresh) -> {
            if (error == null) {
                this.use(access, refresh);
            } else if (error.contains("invalid_grant")) {
                // The player took the permission back in Discord
                this.forget();
                this.tell("account unlinked");
            } else {
                this.tell("problem account " + error);
                this.again(this::signIn, this.accountTries++);
            }
        });
    }

    private void again(Runnable what, int tries) {
        this.later.put(what, System.currentTimeMillis() + WAITS[Math.min(tries, WAITS.length - 1)]);
    }

    private void use(String access, String refresh) {
        this.save(refresh);
        this.tell("account connecting");
        this.sdk.use(access, error -> {
            if (error != null) {
                this.tell("problem account " + error);
                this.again(this::signIn, this.accountTries++);
            } else if (!this.ready) {
                this.sdk.connect();
            } else {
                this.tell("account ready");
            }
        });
    }

    private void statusChanged(int status) {
        boolean now = status == READY;
        if (now == this.ready) {
            return;
        }
        this.ready = now;
        if (now) {
            this.accountTries = 0;
            this.tell("account ready");
            if (this.call == null) {
                this.join();
            }
        } else if (Files.exists(this.tokenFile)) {
            this.tell("account connecting");
            if (status == DISCONNECTED) {
                this.dropCall();
                this.again(this::signIn, this.accountTries++);
            }
        }
    }

    private void save(String token) {
        try {
            Files.createDirectories(this.tokenFile.getParent());
            Path fresh = this.tokenFile.resolveSibling(this.tokenFile.getFileName() + ".new");
            Files.deleteIfExists(fresh);
            // Only for this user. On Windows the folder of the user is already private
            if (fresh.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.createFile(fresh, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            }
            Files.writeString(fresh, token);
            Files.move(fresh, this.tokenFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void forget() {
        try {
            Files.deleteIfExists(this.tokenFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // ---- The call

    private void join() {
        String to = this.secret;
        if (to == null || !this.ready || this.call != null || to.equals(this.joining)) {
            return;
        }
        this.joining = to;
        this.tell("call joining");
        this.sdk.join(to, this.player, (error, lobby) -> {
            this.joining = null;
            if (error != null) {
                if (to.equals(this.secret)) {
                    this.failed(error);
                }
            } else if (to.equals(this.secret)) {
                this.start(lobby);
            } else {
                // The player went somewhere else in the meantime
                this.sdk.leave(lobby, ignored -> { });
                this.join();
            }
        });
    }

    private void start(long lobby) {
        Sdk.Call started = this.sdk.start(lobby);
        if (started == null) {
            this.sdk.leave(lobby, ignored -> { });
            this.failed("no call");
            return;
        }
        this.call = started;
        started.on(
            (status, error) -> {
                if (this.call == started) {
                    if (status == CALL_CONNECTED) {
                        this.callTries = 0;
                        this.tell("call on");
                        for (long user : started.users()) {
                            this.came(user);
                        }
                    } else if (status == DISCONNECTED) {
                        this.dropCall();
                        this.sdk.leave(lobby, ignored -> { });
                        this.failed("error " + error);
                    }
                }
            },
            (user, added) -> {
                if (this.call == started && added) {
                    this.came(user);
                } else if (this.call == started) {
                    String gone = this.players.remove(user);
                    if (gone != null) {
                        this.tell("out " + gone);
                    }
                }
            },
            (user, speaks) -> {
                if (this.call == started) {
                    this.came(user);
                    if (this.players.containsKey(user)) {
                        this.tell("speaking " + this.players.get(user) + " " + speaks);
                    }
                }
            },
            (user, changed) -> {
                if (this.call == started && this.players.containsKey(user)) {
                    this.tell("muted " + this.players.get(user) + " " + started.muted(user));
                }
            });
    }

    private void came(long user) {
        if (!this.players.containsKey(user)) {
            String who = this.sdk.playerOf(this.call.lobby, user);
            // The other side wrote this, so only a real id goes on to the game
            if (who != null && who.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
                this.players.put(user, who);
                this.tell("in " + who);
                this.tell("muted " + who + " " + this.call.muted(user));
            }
        }
    }

    /** Tries a few times and then stops, because Discord counts every try. */
    private void failed(String error) {
        this.tell("problem call " + error);
        this.tell("call failed");
        if (this.callTries < WAITS.length) {
            this.again(this::join, this.callTries++);
        }
    }

    private void hangUp() {
        Sdk.Call old = this.call;
        if (old != null) {
            this.dropCall();
            old.end(() -> this.sdk.leave(old.lobby, ignored -> { }));
        }
    }

    private void dropCall() {
        if (this.call != null) {
            this.call = null;
            this.players.clear();
            this.tell("call off");
        }
    }
}
