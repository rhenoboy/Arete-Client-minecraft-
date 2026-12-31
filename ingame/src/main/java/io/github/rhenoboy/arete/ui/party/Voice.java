package io.github.rhenoboy.arete.ui.party;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.voice.Main;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * The voice call of your party. Discord does the call, in a small program of our own ({@link Main}) beside the game.
 * It starts when you are in a party or link your account, and never without Discord's library.
 */
public final class Voice {
    /** Arete Client at Discord. This number is public. */
    private static final String APP = "1586756993584996414";
    /** Discord's library inside our own mod file. Discord wants it to come with Arete and never by itself. */
    private static final URL INSIDE = Voice.class.getResource("/arete/voice/discord_partner_sdk.dll");
    /** The library when it is already on this computer. */
    private static final Path GIVEN = given();
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows") && System.getProperty("os.arch").equals("amd64");
    private static final boolean MISSING = GIVEN == null && INSIDE == null && FabricLoader.getInstance().getModContainer("arete-ui")
        .orElseThrow().getMetadata().getVersion().getFriendlyString().contains("-test");
    private static final long AGAIN = 30_000;

    public enum Account {
        UNKNOWN, UNLINKED, LINKING, CONNECTING, READY
    }

    public enum Call {
        OFF, JOINING, ON, FAILED
    }

    private static final Set<UUID> IN = new HashSet<>();
    private static final Set<UUID> SPEAKING = new HashSet<>();
    private static final Set<UUID> MUTED = new HashSet<>();
    private static Process program;
    private static Account account = Account.UNKNOWN;
    private static Call call = Call.OFF;
    private static String secret;
    private static boolean linkFirst;
    private static boolean asked;
    /** The last try to link went wrong, so the button says so. */
    private static boolean linkFailed;
    private static boolean muted;
    private static boolean deaf;
    private static long started;
    private static int changes;

    private Voice() {
    }

    private static Path given() {
        Path file = Path.of(System.getProperty("arete.voice.sdk", home().resolve("discord_partner_sdk.dll").toString()));
        return Files.isRegularFile(file) ? file : null;
    }

    /** Whether voice can work at all in this game. */
    public static boolean exists() {
        return GIVEN != null || INSIDE != null && WINDOWS;
    }

    /**
     * Whether a tester still has to run the installer that brings voice. Others see nothing about voice until Discord
     * lets everybody use it.
     */
    static boolean missing() {
        return MISSING;
    }

    /** Where the library is. Takes it out of the mod file when it is not there yet or from another version. */
    private static Path library() throws IOException {
        if (INSIDE == null || !WINDOWS || !System.getProperty("arete.voice.sdk", "").isEmpty()) {
            return GIVEN;
        }
        byte[] bytes;
        try (InputStream in = INSIDE.openStream()) {
            bytes = in.readAllBytes();
        }
        Path file = home().resolve("discord_partner_sdk.dll");
        if (!Files.isRegularFile(file) || !Arrays.equals(bytes, Files.readAllBytes(file))) {
            Files.createDirectories(home());
            Path fresh = Files.createTempFile(home(), "sdk", ".tmp");
            try {
                Files.write(fresh, bytes);
                Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(fresh);
            }
        }
        return file;
    }

    public static Account account() {
        return account;
    }

    public static Call call() {
        return call;
    }

    public static boolean muted() {
        return muted;
    }

    public static boolean deaf() {
        return deaf;
    }

    public static boolean isIn(UUID player) {
        return IN.contains(player);
    }

    public static boolean isSpeaking(UUID player) {
        return SPEAKING.contains(player);
    }

    public static boolean isMuted(UUID player) {
        return player.equals(Social.self()) ? muted || deaf : MUTED.contains(player);
    }

    static boolean linkFailed() {
        return linkFailed;
    }

    static int changes() {
        return changes;
    }

    /** Follows the party: joins its call, goes to the next one, or hangs up. */
    static void tick() {
        if (!exists()) {
            if (!asked && Social.on()) {
                asked = true;
                AreteUi.LOG.info("Voice: off, Discord's library is not on this computer");
            }
            return;
        }
        State state = Social.state();
        String wanted = state == null || state.party() == null ? null : state.party().voice();
        if (wanted != null && program == null && System.currentTimeMillis() - started > AGAIN) {
            start();
        }
        if (program != null && !Objects.equals(wanted, secret)) {
            secret = wanted;
            order(wanted == null ? "leave" : "join " + wanted + " " + Social.self());
        }
    }

    public static void link() {
        if (program == null) {
            linkFirst = true;
            start();
        } else {
            order("link");
        }
    }

    public static void unlink() {
        order("unlink");
    }

    public static void mute(boolean mute) {
        muted = mute;
        // Who talks wants to hear the answer too
        if (!mute && deaf) {
            deafen(false);
        }
        order("mute " + mute);
        changes++;
    }

    public static void deafen(boolean deafen) {
        deaf = deafen;
        order("deaf " + deafen);
        changes++;
    }

    private static void start() {
        started = System.currentTimeMillis();
        try {
            Path token = home().resolve(Social.self() + ".discord");
            Process fresh = new ProcessBuilder(
                ProcessHandle.current().info().command().orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString()),
                "-Xmx64m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "--enable-native-access=ALL-UNNAMED",
                "-cp", String.join(File.pathSeparator, ourFiles()), Main.class.getName(),
                library().toString(), APP, token.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            program = fresh;
            Thread reader = new Thread(() -> listen(fresh), "Arete voice");
            reader.setDaemon(true);
            reader.start();
            secret = null;
            order("mute " + muted);
            order("deaf " + deaf);
        } catch (IOException | URISyntaxException e) {
            AreteUi.LOG.warn("Could not start voice", e);
            call = Call.FAILED;
            changes++;
        }
    }

    /** Our own mod file is all the program needs. */
    private static List<String> ourFiles() throws URISyntaxException {
        return List.of(Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString());
    }

    /** A folder of this user alone, not the game's, which people share with each other. */
    private static Path home() {
        String windows = System.getenv("LOCALAPPDATA");
        return windows != null ? Path.of(windows, "Arete", "voice") : Path.of(System.getProperty("user.home"), ".local", "share", "Arete", "voice");
    }

    private static void listen(Process from) {
        try (BufferedReader in = from.inputReader(StandardCharsets.UTF_8)) {
            for (String line; (line = in.readLine()) != null;) {
                String[] words = line.split(" ", 3);
                Minecraft.getInstance().execute(() -> {
                    if (program == from) {
                        hear(words);
                    }
                });
            }
        } catch (IOException e) {
            AreteUi.LOG.debug("Voice stopped", e);
        }
        Minecraft.getInstance().execute(() -> {
            if (program == from) {
                from.onExit().thenAccept(gone -> AreteUi.LOG.warn("Voice stopped by itself with {}", gone.exitValue()));
                program = null;
                secret = null;
                account = Account.UNKNOWN;
                over(Call.OFF);
            }
        });
    }

    private static void hear(String[] words) {
        switch (words[0]) {
            case "account" -> {
                account = Account.valueOf(words[1].toUpperCase(java.util.Locale.ROOT));
                linkFailed &= account == Account.UNLINKED;
                if (linkFirst && account != Account.UNKNOWN) {
                    linkFirst = false;
                    if (account == Account.UNLINKED) {
                        order("link");
                    }
                } else if (account == Account.UNLINKED && !asked) {
                    asked = true;
                    News.voice();
                }
            }
            case "call" -> {
                Call now = Call.valueOf(words[1].toUpperCase(java.util.Locale.ROOT));
                if (now != Call.ON) {
                    over(now);
                }
                call = now;
            }
            case "in" -> IN.add(UUID.fromString(words[1]));
            case "out" -> {
                UUID gone = UUID.fromString(words[1]);
                IN.remove(gone);
                SPEAKING.remove(gone);
                MUTED.remove(gone);
            }
            case "speaking" -> set(SPEAKING, words);
            case "muted" -> {
                if (!set(MUTED, words)) {
                    return;
                }
            }
            case "problem" -> {
                AreteUi.LOG.warn("Voice: {}", String.join(" ", words));
                linkFailed |= words[1].equals("link");
            }
            default -> {
            }
        }
        // Someone speaking is drawn every frame, the buttons do not change by it
        if (!words[0].equals("speaking")) {
            changes++;
        }
    }

    /** True when it was different before. */
    private static boolean set(Set<UUID> players, String[] words) {
        UUID player = UUID.fromString(words[1]);
        return Boolean.parseBoolean(words[2]) ? players.add(player) : players.remove(player);
    }

    private static void over(Call now) {
        call = now;
        IN.clear();
        SPEAKING.clear();
        MUTED.clear();
        changes++;
    }

    private static void order(String line) {
        if (program != null) {
            try {
                var out = program.getOutputStream();
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException e) {
                AreteUi.LOG.debug("Voice does not listen any more", e);
            }
        }
    }

    /** The program also stops by itself once the game is gone. */
    static void stop() {
        order("stop");
    }
}
