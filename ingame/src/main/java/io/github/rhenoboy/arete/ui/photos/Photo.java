package io.github.rhenoboy.arete.ui.photos;

import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;

/** A screenshot: its file, the version it was made in when that is known, and when. */
public record Photo(Path file, String version, long time) {
    /** Photos of the version that you play and of all others in the launcher, the newest first. */
    static List<Photo> all(Path game) {
        List<Photo> found = new ArrayList<>();
        for (Path folder : folders(game.toAbsolutePath().normalize())) {
            read(folder, found);
        }
        found.sort(Comparator.comparingLong(Photo::time).reversed());
        return found;
    }

    /**
     * The launcher lets versions share the folder `.minecraft` or a named one in `shared`, or gives them their own in `clusters`.
     * Started in another way, only the folder of this game counts.
     */
    private static Set<Path> folders(Path own) {
        Set<Path> all = new LinkedHashSet<>();
        all.add(own);
        Path launcher = own.getParent();
        if (launcher != null && !own.endsWith(".minecraft")) {
            launcher = launcher.getParent();
        }
        if (System.getProperty("arete.dir", "").isEmpty() || launcher == null || !Files.isDirectory(launcher.resolve("clusters"))) {
            return all;
        }
        all.add(launcher.resolve(".minecraft"));
        for (String more : new String[] {"clusters", "shared"}) {
            Path in = launcher.resolve(more);
            if (Files.isDirectory(in)) {
                try (DirectoryStream<Path> found = Files.newDirectoryStream(in)) {
                    found.forEach(all::add);
                } catch (IOException e) {
                    AreteUi.LOG.warn("Could not look for photos in {}", in, e);
                }
            }
        }
        return all;
    }

    private static void read(Path game, List<Photo> into) {
        Path folder = game.resolve("screenshots");
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) {
                    add(file, game, into);
                }
            }
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not look for photos in {}", folder, e);
        }
    }

    private static void add(Path file, Path game, List<Photo> into) {
        try {
            BasicFileAttributes about = Files.readAttributes(file, BasicFileAttributes.class);
            if (about.isRegularFile() && about.size() > 0) {
                // In a shared folder it can be from any version
                String version = game.getParent() != null && game.getParent().endsWith("clusters") ? game.getFileName().toString() : "";
                into.add(new Photo(file, version, about.lastModifiedTime().toMillis()));
            }
        } catch (IOException e) {
            // Gone in the meantime
        }
    }

    /** One that was made just now. */
    static Photo of(Path file) {
        Path game = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
        List<Photo> found = new ArrayList<>();
        add(file.toAbsolutePath().normalize(), game, found);
        return found.isEmpty() ? null : found.getFirst();
    }

    LocalDateTime when() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(this.time), ZoneId.systemDefault());
    }
}
