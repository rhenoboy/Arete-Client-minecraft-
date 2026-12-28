package io.github.rhenoboy.arete.photo;

import java.awt.Desktop;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.SystemFlavorMap;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/**
 * A small program beside the game that puts a photo on the clipboard or in the trash. Java has both, but Minecraft turns
 * that part of Java off for itself. It reads one line, `copy` or `trash` with a tab and the file, and answers `done` or
 * `failed` with the reason.
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        // Not as an argument: Windows loses letters there that are not in its own old alphabet
        String line = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        String[] words = line == null ? new String[0] : line.split("\t", 2);
        CountDownLatch replaced = new CountDownLatch(1);
        try {
            if (words.length < 2) {
                throw new IOException("nothing to do");
            }
            File file = new File(words[1]);
            switch (words[0]) {
                case "copy" -> copy(file, replaced);
                case "trash" -> trash(file);
                default -> throw new IOException("unknown order");
            }
        } catch (IOException | RuntimeException | java.awt.AWTError e) {
            say("failed\t" + e);
            System.exit(1);
        }
        say("done");
        // Windows and macOS keep a copy of their own. On Linux the picture lives in this program until something else is copied
        if (words[0].equals("copy") && !isWindows() && !system().startsWith("mac")) {
            replaced.await(1, TimeUnit.HOURS);
        }
        System.exit(0);
    }

    private static String system() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    }

    private static boolean isWindows() {
        return system().startsWith("windows");
    }

    private static void say(String line) {
        System.out.println(line.replace('\n', ' '));
        System.out.flush();
    }

    private static void copy(File file, CountDownLatch replaced) throws IOException, InterruptedException {
        BufferedImage read = ImageIO.read(file);
        if (read == null) {
            throw new IOException("not a picture");
        }
        // Without see-through, some programs show that as black
        BufferedImage plain = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = plain.createGraphics();
        graphics.drawImage(read, 0, 0, null);
        graphics.dispose();
        if (isWindows() && SystemFlavorMap.getDefaultFlavorMap() instanceof SystemFlavorMap formats) {
            // Java makes the picture in five formats at once, that takes seconds. Every program on Windows can read this one
            formats.setNativesForFlavor(DataFlavor.imageFlavor, new String[] {"DIB"});
        }
        Transferable photo = new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[] {DataFlavor.imageFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return DataFlavor.imageFlavor.equals(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                if (!this.isDataFlavorSupported(flavor)) {
                    throw new UnsupportedFlavorException(flavor);
                }
                return plain;
            }
        };
        for (int again = 9;; again--) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(photo, (clipboard, old) -> replaced.countDown());
                return;
            } catch (IllegalStateException e) {
                // Another program holds the clipboard for a moment
                if (again == 0) {
                    throw e;
                }
                Thread.sleep(100);
            }
        }
    }

    /** The photo can always be taken back out of the trash, so it is never really deleted here. */
    private static void trash(File file) throws IOException {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)) {
            if (!Desktop.getDesktop().moveToTrash(file)) {
                throw new IOException("the trash does not take it");
            }
            return;
        }
        try {
            Process gio = new ProcessBuilder("gio", "trash", file.getPath())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (gio.waitFor() != 0) {
                throw new IOException("the trash does not take it");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
