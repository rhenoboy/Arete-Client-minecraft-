package io.github.rhenoboy.arete.ui.music;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.music.Main;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * The song that plays on this computer, from Spotify or any other player that tells Windows about it. A small program of
 * our own ({@link Main}) beside the game follows it, only while the player is turned on.
 */
public final class Music {
    public static final KeyMapping PAUSE = new KeyMapping("key.arete.music.pause", InputConstants.KEY_DOWN, AreteUi.KEYS);
    public static final KeyMapping NEXT = new KeyMapping("key.arete.music.next", InputConstants.KEY_RIGHT, AreteUi.KEYS);
    public static final KeyMapping PREVIOUS = new KeyMapping("key.arete.music.previous", InputConstants.KEY_LEFT, AreteUi.KEYS);

    /** For testing: a program that talks like {@link Main}, so there can be music without Windows. */
    private static final String STAND_IN = System.getProperty("arete.music.program", "");
    private static final boolean EXISTS = !STAND_IN.isEmpty()
        || System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    private static final long AGAIN = 30_000;
    /** The length of a song often comes a moment after its name. In nanoseconds. */
    private static final long WITHOUT_LENGTH = 3_000_000_000L;
    /** Just after a change Windows can still tell the length of the song before. Then it looks again. In nanoseconds. */
    private static final long SETTLED = 700_000_000L;
    private static final long OTHER_LENGTH = 1_000;
    private static final long ASK_AGAIN = 20_000_000_000L;
    /** How long it says that a song has no words. In nanoseconds. */
    private static final long SAYS_MISSING = 5_000_000_000L;

    /** What is known of the song. Times in milliseconds, a length of 0 when the player does not tell it. */
    public record Song(String title, String artist, Pixels cover, Lyrics lyrics, boolean playing, long position, long length,
        boolean next, boolean previous, long told) {
        /** Where the song is now. */
        public long now() {
            long at = this.position + (this.playing ? (System.nanoTime() - this.told) / 1_000_000 : 0);
            return Math.clamp(at, 0, this.length);
        }

        private Song with(Lyrics lyrics) {
            return new Song(this.title, this.artist, this.cover, lyrics, this.playing, this.position, this.length, this.next, this.previous, this.told);
        }

        private Song with(Pixels cover) {
            return new Song(this.title, this.artist, cover, this.lyrics, this.playing, this.position, this.length, this.next, this.previous, this.told);
        }
    }

    private static Process program;
    private static Song song;
    private static long started;
    private static long since;
    private static boolean looked;
    private static long lookedLength;
    private static long lengthSince;
    private static long failed;
    private static long missing;

    private Music() {
    }

    /** Whether this computer can tell which song plays. */
    public static boolean exists() {
        return EXISTS;
    }

    /** Null when nothing plays. */
    public static Song song() {
        return song;
    }

    /** Just after it turned out that this song has no words. */
    static boolean saysMissing() {
        return looked && missing != 0 && System.nanoTime() - missing < SAYS_MISSING;
    }

    public static void tick() {
        if (!EXISTS) {
            return;
        }
        boolean wanted = HudPart.MUSIC.isOn();
        if (wanted && program == null && (started == 0 || System.nanoTime() - started > AGAIN * 1_000_000)) {
            start();
        }
        if (!wanted && program != null) {
            stop();
        }
        if (!AreteUi.SETTINGS.lyrics) {
            looked = false;
        } else if (song != null && !looked && (failed == 0 || System.nanoTime() - failed > ASK_AGAIN)
            && (song.length > 0 ? System.nanoTime() - lengthSince > SETTLED : System.nanoTime() - since > WITHOUT_LENGTH)) {
            looked = true;
            lookedLength = song.length;
            failed = 0;
            long asked = since, length = song.length;
            LyricsFinder.find(song.title, song.artist, song.length, found -> {
                if (song == null || since != asked || lookedLength != length) {
                    return;
                }
                if (found == null) {
                    looked = false;
                    failed = System.nanoTime();
                } else {
                    song = song.with(found.orElse(null));
                    missing = found.isEmpty() ? System.nanoTime() : 0;
                }
            });
        }
        press(PAUSE, "pause");
        press(NEXT, "next");
        press(PREVIOUS, "previous");
    }

    private static void press(KeyMapping key, String order) {
        while (key.consumeClick()) {
            order(order);
        }
    }

    public static void pause() {
        order("pause");
    }

    public static void next() {
        order("next");
    }

    public static void previous() {
        order("previous");
    }

    private static void start() {
        started = System.nanoTime();
        try {
            Process fresh = new ProcessBuilder(STAND_IN.isEmpty() ? List.of(
                ProcessHandle.current().info().command().orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString()),
                "-Xms4m", "-Xmx40m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=12m", "--enable-native-access=ALL-UNNAMED",
                "-cp", Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString(),
                Main.class.getName()) : List.of(STAND_IN))
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            program = fresh;
            Thread reader = new Thread(() -> listen(fresh), "Arete music");
            reader.setDaemon(true);
            reader.start();
        } catch (IOException | URISyntaxException e) {
            AreteUi.LOG.warn("Could not follow the music", e);
        }
    }

    private static void listen(Process from) {
        try (BufferedReader in = from.inputReader(StandardCharsets.UTF_8)) {
            for (String line; (line = in.readLine()) != null;) {
                String[] words = line.split("\t", -1);
                // Off the game's own thread, it is a lot of numbers
                Pixels cover = words[0].equals("cover") ? cover(words[1]) : null;
                Minecraft.getInstance().execute(() -> {
                    if (program == from) {
                        hear(words, cover);
                    }
                });
            }
        } catch (IOException e) {
            AreteUi.LOG.debug("The music stopped", e);
        }
        Minecraft.getInstance().execute(() -> {
            if (program == from) {
                program = null;
                song = null;
            }
        });
    }

    private static Pixels cover(String text) {
        byte[] colors = Base64.getDecoder().decode(text);
        if (colors.length != 3 * Main.COVER * Main.COVER) {
            return null;
        }
        Pixels out = new Pixels(Main.COVER, Main.COVER);
        for (int i = 0; i < out.argb().length; i++) {
            out.argb()[i] = 0xFF000000 | (colors[3 * i] & 255) << 16 | (colors[3 * i + 1] & 255) << 8 | colors[3 * i + 2] & 255;
        }
        return out;
    }

    private static void hear(String[] words, Pixels cover) {
        switch (words[0]) {
            case "song" -> {
                since = System.nanoTime();
                lengthSince = since;
                failed = 0;
                looked = false;
                song = new Song(words[1], words[2], null, null, song == null || song.playing, 0, 0, true, true, System.nanoTime());
            }
            case "cover" -> song = song == null ? null : song.with(cover);
            case "state" -> {
                if (song == null) {
                    return;
                }
                long length = Long.parseLong(words[3]);
                Lyrics lyrics = song.lyrics;
                if (length != song.length) {
                    lengthSince = System.nanoTime();
                }
                if (looked && Math.abs(length - lookedLength) > OTHER_LENGTH) {
                    looked = false;
                    lyrics = null;
                }
                song = new Song(song.title, song.artist, song.cover, lyrics, Boolean.parseBoolean(words[1]), Long.parseLong(words[2]), length,
                    Boolean.parseBoolean(words[4]), Boolean.parseBoolean(words[5]), System.nanoTime());
            }
            case "none" -> song = null;
            case "problem" -> AreteUi.LOG.info("Music: {}", words[1]);
            default -> {
            }
        }
    }

    private static void order(String line) {
        if (program != null) {
            try {
                var out = program.getOutputStream();
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException e) {
                AreteUi.LOG.debug("The music does not listen any more", e);
            }
        }
    }

    /** The program also stops by itself once the game is gone. */
    public static void stop() {
        order("stop");
        program = null;
        song = null;
        started = 0;
    }
}
