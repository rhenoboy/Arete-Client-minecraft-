package io.github.rhenoboy.arete.music;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;

/**
 * Follows the song that plays on this computer, as a small program beside the game. So a mistake here can't take the game
 * down, and nothing of it runs for somebody who does not use it. Nothing leaves the computer. It stops when the game stops.
 *
 * <p>The game writes one order per line: `pause` (or play again), `next`, `previous` and `stop`. It gets lines back, the
 * parts apart with tabs: `song title artist album`, `cover pixels` ({@link #COVER} by {@link #COVER} pixels of three bytes,
 * in base 64, or nothing), `state playing position length next previous` with times in milliseconds, `none` when there is
 * no player, and `problem what`.
 */
public final class Main {
    /** How many pixels a cover is wide and high. */
    public static final int COVER = 192;
    private static final long TURN = 400;
    /** A song often gets its picture a moment later than its name. */
    private static final int LOOKS = 12;
    private static final long DRIFT = 1_200;
    private static final int MOST_PIXELS = 4096;

    private final BlockingQueue<String> orders = new LinkedBlockingQueue<>();
    private final PrintStream out;
    private final Windows windows;

    private Windows.Song song;
    private byte[] cover;
    private int looks;
    private Windows.State state;
    private long stateAt;
    private boolean silent;
    private String problem;

    private Main(PrintStream out) throws Windows.Refused {
        this.out = out;
        this.windows = new Windows();
    }

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        // Whatever else is printed must not get between the lines for the game
        System.setOut(System.err);
        System.setProperty("java.awt.headless", "true");
        ImageIO.setUseCache(false);
        Main main;
        try {
            main = new Main(out);
        } catch (Windows.Refused | RuntimeException e) {
            out.println("problem\t" + plain(String.valueOf(e.getMessage())));
            return;
        }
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

    private static String plain(String text) {
        return text.replaceAll("\\p{Cntrl}+", " ").strip();
    }

    private void tell(String... parts) {
        this.out.println(String.join("\t", parts));
    }

    private void work() throws InterruptedException {
        while (true) {
            String order = this.orders.poll(TURN, TimeUnit.MILLISECONDS);
            if ("stop".equals(order) || this.out.checkError()) {
                this.windows.close();
                return;
            }
            try {
                this.look(order);
                this.problem = null;
            } catch (Windows.Refused e) {
                // A player that just closed, most of the time
                if (!e.getMessage().equals(this.problem)) {
                    this.problem = e.getMessage();
                    this.tell("problem", plain(this.problem));
                }
            }
        }
    }

    private void look(String order) throws Windows.Refused {
        MemorySegment player = this.windows.player();
        if (player == null) {
            this.nobody();
            return;
        }
        try {
            if (order != null) {
                switch (order) {
                    case "pause" -> this.windows.press(player, Windows.PLAY_OR_PAUSE);
                    case "next" -> this.windows.press(player, Windows.NEXT);
                    case "previous" -> this.windows.press(player, Windows.PREVIOUS);
                    default -> {
                    }
                }
            }
            MemorySegment details = this.windows.details(player);
            try {
                Windows.Song now = this.windows.song(details);
                if (now.title().isBlank()) {
                    this.nobody();
                    return;
                }
                this.silent = false;
                if (!now.equals(this.song)) {
                    this.song = now;
                    this.looks = LOOKS;
                    this.state = null;
                    this.tell("song", plain(now.title()), plain(now.artist()), plain(now.album()));
                }
                if (this.looks > 0) {
                    this.looks--;
                    this.lookAtCover(details);
                }
            } finally {
                this.windows.leave(details);
            }
            this.tellState(this.windows.state(player));
        } finally {
            this.windows.leave(player);
        }
    }

    private void nobody() {
        if (!this.silent) {
            this.silent = true;
            this.song = null;
            this.cover = null;
            this.state = null;
            this.tell("none");
        }
    }

    private void lookAtCover(MemorySegment details) throws Windows.Refused {
        byte[] file = this.windows.cover(details);
        // The first look tells the game about a song without a picture too
        if (this.looks < LOOKS - 1 && (file == null || Arrays.equals(file, this.cover))) {
            return;
        }
        this.cover = file;
        String pixels = "";
        if (file != null) {
            try {
                pixels = Base64.getEncoder().encodeToString(square(file));
            } catch (IOException | RuntimeException e) {
                this.tell("problem", "cover " + plain(String.valueOf(e.getMessage())));
            }
        }
        this.tell("cover", pixels);
    }

    /** The middle of the picture, in the size that the game wants. */
    static byte[] square(byte[] file) throws IOException {
        BufferedImage picture;
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("is no picture");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if (reader.getWidth(0) > MOST_PIXELS || reader.getHeight(0) > MOST_PIXELS) {
                    throw new IOException("is too big");
                }
                picture = reader.read(0);
            } finally {
                reader.dispose();
            }
        }
        int side = Math.min(picture.getWidth(), picture.getHeight());
        int left = (picture.getWidth() - side) / 2, top = (picture.getHeight() - side) / 2;
        // In steps of a half, so no pixel is skipped
        int size = side;
        BufferedImage now = picture;
        do {
            size = size / 2 > COVER ? size / 2 : COVER;
            BufferedImage smaller = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = smaller.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(now, 0, 0, size, size, left, top, left + side, top + side, null);
            graphics.dispose();
            now = smaller;
            left = top = 0;
            side = size;
        } while (size != COVER);
        int[] colors = now.getRGB(0, 0, COVER, COVER, null, 0, COVER);
        byte[] out = new byte[3 * colors.length];
        for (int i = 0; i < colors.length; i++) {
            out[3 * i] = (byte) (colors[i] >> 16);
            out[3 * i + 1] = (byte) (colors[i] >> 8);
            out[3 * i + 2] = (byte) colors[i];
        }
        return out;
    }

    /** Only when the game could not have known it by itself. */
    private void tellState(Windows.State now) {
        long time = System.currentTimeMillis();
        if (this.state != null) {
            long expected = this.state.position() + (this.state.playing() ? time - this.stateAt : 0);
            if (now.playing() == this.state.playing() && now.length() == this.state.length()
                && now.next() == this.state.next() && now.previous() == this.state.previous()
                && Math.abs(Math.min(expected, now.length()) - now.position()) < DRIFT) {
                return;
            }
        }
        this.state = now;
        this.stateAt = time;
        this.tell("state", String.valueOf(now.playing()), String.valueOf(now.position()), String.valueOf(now.length()),
            String.valueOf(now.next()), String.valueOf(now.previous()));
    }
}
