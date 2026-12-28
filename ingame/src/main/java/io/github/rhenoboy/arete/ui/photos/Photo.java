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
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/** A screenshot: its file, the version it was made in, and when. */
public record Photo(Path file, String version, boolean here, long time, long size) {
    /** Photos of the version that you play, and of the launcher's other versions, the newest first. */
    static List<Photo> all(Path game) {
        List<Photo> found = new ArrayList<>();
        Path own = game.toAbsolutePath().normalize(), beside = own.getParent();
        read(own, true, found);
        // The launcher keeps every version in a folder of its own in `clusters`. Started in another way, only this one counts
        if (!System.getProperty("arete.dir", "").isEmpty() && beside != null && beside.endsWith("clusters")) {
            try (DirectoryStream<Path> folders = Files.newDirectoryStream(beside)) {
                for (Path folder : folders) {
                    if (!folder.equals(own)) {
                        read(folder, false, found);
                    }
                }
            } catch (IOException e) {
                AreteUi.LOG.warn("Could not look for photos in {}", beside, e);
            }
        }
        found.sort(Comparator.comparingLong(Photo::time).reversed());
        return found;
    }

    private static void read(Path game, boolean here, List<Photo> into) {
        Path folder = game.resolve("screenshots");
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")) {
                    add(file, game, here, into);
                }
            }
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not look for photos in {}", folder, e);
        }
    }

    private static void add(Path file, Path game, boolean here, List<Photo> into) {
        try {
            BasicFileAttributes about = Files.readAttributes(file, BasicFileAttributes.class);
            if (about.isRegularFile() && about.size() > 0) {
                into.add(new Photo(file, game.getFileName().toString(), here, about.lastModifiedTime().toMillis(), about.size()));
            }
        } catch (IOException e) {
            // Gone in the meantime
        }
    }

    /** One that was made just now. */
    static Photo of(Path file) {
        Path game = Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
        List<Photo> found = new ArrayList<>();
        add(file.toAbsolutePath().normalize(), game, true, found);
        return found.isEmpty() ? null : found.getFirst();
    }

    LocalDateTime when() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(this.time), ZoneId.systemDefault());
    }
}
