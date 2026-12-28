package io.github.rhenoboy.arete.ui.photos;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.photo.Main;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.hud.HudPart;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Knows when you make a photo, and copies photos and throws them away. */
public final class Photos {
    public static final KeyMapping OPEN = new KeyMapping("key.arete.photos", InputConstants.KEY_U, AreteUi.KEYS);
    public static final KeyMapping COPY = new KeyMapping("key.arete.photos.copy", InputConstants.KEY_Y, AreteUi.KEYS);

    private static Runnable again;
    private static int frames;

    private Photos() {
    }

    public static void tick() {
        while (OPEN.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.screen() == null) {
                PhotosScreen.open(null, PhotoCard.showing() ? PhotoCard.photo() : null);
            }
        }
        while (COPY.consumeClick()) {
            PhotoCard.copy();
        }
    }

    /** True when the photo has to wait: the card of the last one is on the screen, and it should not be in this one. */
    public static boolean waits(Runnable take) {
        if (again == null && PhotoCard.showing() && HudPart.PHOTO.isOn()) {
            PhotoCard.hide();
            again = take;
            frames = 2;
            return true;
        }
        return false;
    }

    /** After every frame of the game. */
    public static void frame() {
        if (again != null && --frames <= 0) {
            Runnable take = again;
            again = null;
            take.run();
        }
    }

    /** What Minecraft says about a new photo goes to the card instead of the chat, when the card can be seen. */
    public static Consumer<Component> hear(Consumer<Component> chat) {
        return message -> {
            Path file = file(message);
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (file == null || mc.level == null || !HudPart.PHOTO.isOn() || hidden(mc)) {
                    chat.accept(message);
                } else {
                    PhotoCard.show(Photo.of(file));
                }
            });
        };
    }

    private static boolean hidden(Minecraft mc) {
        //#if 26.2
        return mc.gui.hud.isHidden();
        //#else
        //$ return mc.options.hideGui;
        //#endif
    }

    private static Path file(Component message) {
        if (message.getContents() instanceof TranslatableContents words && words.getKey().equals("screenshot.success")
            && words.getArgs().length > 0 && words.getArgs()[0] instanceof Component name
            && name.getStyle().getClickEvent() instanceof ClickEvent.OpenFile open) {
            File file = open.file();
            return file.toPath();
        }
        return null;
    }

    /** Puts the photo itself on the clipboard. Tells on the game's thread if it worked. */
    static void copy(Photo photo, Consumer<Boolean> done) {
        order("copy", photo, done);
    }

    /** Moves the photo to the trash of this computer, so it can be taken back. */
    static void trash(Photo photo, Consumer<Boolean> done) {
        order("trash", photo, done);
    }

    private static void order(String what, Photo photo, Consumer<Boolean> done) {
        Thread thread = new Thread(() -> {
            boolean worked = run(what, photo.file());
            Minecraft.getInstance().execute(() -> done.accept(worked));
        }, "Arete photo " + what);
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean run(String what, Path file) {
        try {
            Process program = new ProcessBuilder(
                ProcessHandle.current().info().command().orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString()),
                "-Xmx512m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=false", "-Dapple.awt.UIElement=true",
                "-cp", Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString(), Main.class.getName())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try (var out = program.getOutputStream()) {
                out.write((what + "\t" + file + "\n").getBytes(StandardCharsets.UTF_8));
            }
            // Not closed: on Linux the program lives on for as long as the photo is on the clipboard
            BufferedReader in = program.inputReader(StandardCharsets.UTF_8);
            String answer = in.readLine();
            if ("done".equals(answer)) {
                return true;
            }
            AreteUi.LOG.warn("Could not {} the photo {}: {}", what, file, answer);
        } catch (IOException | URISyntaxException e) {
            AreteUi.LOG.warn("Could not {} the photo {}", what, file, e);
        }
        return false;
    }
}
