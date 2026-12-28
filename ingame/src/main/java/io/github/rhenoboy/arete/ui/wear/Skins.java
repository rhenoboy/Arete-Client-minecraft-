package io.github.rhenoboy.arete.ui.wear;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * The skins in your own folder. The one you choose goes to your Minecraft account, just as on minecraft.net, so everybody
 * sees it. Nothing of it goes to Arete.
 */
public final class Skins {
    private static final URI SERVICE =
        URI.create(System.getProperty("arete.skins", "https://api.minecraftservices.com/minecraft/profile/skins"));
    private static final long BIGGEST = 1 << 20;
    private static final Path FOLDER = folder();

    public enum Status {
        NONE, SENDING, DONE, SIGN_IN, TOO_FAST, REFUSED, OFFLINE, NOT_A_SKIN
    }

    private static final Map<Path, Skin> KNOWN = new HashMap<>();
    private static SkinTextureDownloader textures;
    private static HttpClient client;
    private static Status status = Status.NONE;
    /** What you put on since the game started. Minecraft itself only finds out at the next start. */
    private static Skin worn;
    private static boolean wornSlim;

    /** One picture in the folder. */
    public static final class Skin {
        private final Path file;
        private final long changed;
        public final String name;
        public boolean slim;
        private ClientAsset.Texture texture;

        private Skin(Path file, long changed, boolean slim) {
            this.file = file;
            this.changed = changed;
            this.slim = slim;
            String name = file.getFileName().toString();
            this.name = name.substring(0, name.length() - ".png".length());
        }

        /** Null until it is loaded. */
        PlayerSkin look() {
            return this.texture == null ? null : PlayerSkin.insecure(this.texture, null, null, model(this.slim));
        }
    }

    private Skins() {
    }

    /** The same folder for every Minecraft version when the launcher started the game. */
    private static Path folder() {
        try {
            // It gives <Arete>/clusters/<version>/arete
            Path version = Path.of(System.getProperty("arete.dir", ""));
            if (version.getNameCount() > 3) {
                return version.getParent().getParent().getParent().resolve("skins");
            }
        } catch (InvalidPathException e) {
            AreteUi.LOG.warn("Not a folder: {}", e.getInput());
        }
        return FabricLoader.getInstance().getConfigDir().resolve("arete-skins");
    }

    private static PlayerModelType model(boolean slim) {
        return slim ? PlayerModelType.SLIM : PlayerModelType.WIDE;
    }

    public static Status status() {
        return status;
    }

    public static boolean wears(Skin skin) {
        return worn == skin && wornSlim == skin.slim;
    }

    /** Your skin as it is now, given the one that Minecraft knows. */
    public static PlayerSkin own(PlayerSkin known) {
        if (worn == null || worn.texture == null) {
            return known;
        }
        return new PlayerSkin(worn.texture, known.cape(), known.elytra(), model(wornSlim), known.secure());
    }

    /** Everything in the folder, the newest first. */
    public static List<Skin> list() {
        List<Skin> found = new ArrayList<>();
        if (Files.isDirectory(FOLDER)) {
            try (var files = Files.list(FOLDER)) {
                for (Path file : files.filter(file -> isPicture(file)).toList()) {
                    Skin skin = open(file);
                    if (skin != null) {
                        found.add(skin);
                    }
                }
            } catch (IOException e) {
                AreteUi.LOG.warn("Could not look for skins", e);
            }
        }
        found.sort(Comparator.comparingLong((Skin skin) -> skin.changed).reversed().thenComparing(skin -> skin.name));
        return found;
    }

    private static boolean isPicture(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png");
    }

    /** Null when it is not a skin. */
    private static Skin open(Path file) {
        try {
            long changed = Files.getLastModifiedTime(file).toMillis();
            Skin known = KNOWN.get(file);
            if (known != null && known.changed == changed) {
                return known;
            }
            Skin skin = new Skin(file, changed, isSlim(file));
            KNOWN.put(file, skin);
            Minecraft mc = Minecraft.getInstance();
            if (textures == null) {
                textures = new SkinTextureDownloader(Proxy.NO_PROXY, mc.getTextureManager(), mc);
            }
            // It never looks at the address, because the file is there
            textures.downloadAndRegisterSkin(Identifier.fromNamespaceAndPath("arete", "skins/" + UUID.randomUUID()), file, "", true)
                .whenCompleteAsync((texture, e) -> {
                    skin.texture = texture;
                    if (e != null) {
                        AreteUi.LOG.warn("Could not show the skin {}", skin.name, e);
                    }
                }, mc);
            return skin;
        } catch (IOException e) {
            AreteUi.LOG.debug("Not a skin: {}", file, e);
            return null;
        }
    }

    /** Whether the skin is made for thin arms: those leave a part of the picture empty. Throws when it is not a skin. */
    private static boolean isSlim(Path file) throws IOException {
        if (Files.size(file) > BIGGEST) {
            throw new IOException("Too big");
        }
        try (var stream = Files.newInputStream(file); NativeImage image = NativeImage.read(stream)) {
            if (image.getWidth() != 64 || image.getHeight() != 64 && image.getHeight() != 32) {
                throw new IOException("A skin is 64 by 64 pixels");
            }
            return image.getHeight() == 64 && image.getPixel(54, 24) >>> 24 == 0 && image.getPixel(55, 30) >>> 24 == 0;
        }
    }

    /** Copies the pictures into the folder. Gives the last one that is a skin, or null. */
    public static Skin add(List<Path> files) {
        Skin added = null;
        for (Path file : files) {
            try {
                if (!isPicture(file)) {
                    continue;
                }
                isSlim(file);
                Files.createDirectories(FOLDER);
                String name = file.getFileName().toString();
                name = name.substring(0, name.length() - ".png".length());
                Path to = FOLDER.resolve(name + ".png");
                for (int i = 2; Files.exists(to); i++) {
                    to = FOLDER.resolve(name + " " + i + ".png");
                }
                Files.write(to, Files.readAllBytes(file));
                added = open(to);
            } catch (IOException e) {
                AreteUi.LOG.info("Not added as a skin: {}", e.getMessage());
            }
        }
        status = added == null ? Status.NOT_A_SKIN : Status.NONE;
        return added;
    }

    public static void openFolder() {
        try {
            Files.createDirectories(FOLDER);
            com.mojang.blaze3d.Blaze3D.openPath(FOLDER);
        } catch (IOException e) {
            AreteUi.LOG.warn("Could not make the folder for skins", e);
        }
    }

    /** Another skin is chosen, so what happened to the last one no longer counts. */
    static void quiet() {
        if (status != Status.SENDING) {
            status = Status.NONE;
        }
    }

    /** Puts the skin on your Minecraft account. */
    public static void wear(Skin skin) {
        if (status == Status.SENDING) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean slim = skin.slim;
        HttpRequest request;
        try {
            String edge = "arete" + UUID.randomUUID();
            request = HttpRequest.newBuilder(SERVICE).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + mc.getUser().getAccessToken())
                .header("Content-Type", "multipart/form-data; boundary=" + edge)
                .POST(HttpRequest.BodyPublishers.ofByteArray(form(edge, slim, Files.readAllBytes(skin.file)))).build();
        } catch (IOException e) {
            status = Status.NOT_A_SKIN;
            return;
        }
        status = Status.SENDING;
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        }
        client.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenCompleteAsync((answer, e) -> {
            if (e != null) {
                AreteUi.LOG.warn("Could not reach Minecraft to change the skin", e);
                status = Status.OFFLINE;
                return;
            }
            int code = answer.statusCode();
            status = code / 100 == 2 ? Status.DONE : code == 401 || code == 403 ? Status.SIGN_IN : code == 429 ? Status.TOO_FAST
                : code >= 500 ? Status.OFFLINE : Status.REFUSED;
            if (status == Status.DONE) {
                worn = skin;
                wornSlim = slim;
            } else {
                AreteUi.LOG.warn("Minecraft did not change the skin, code {}", code);
            }
        }, mc);
    }

    private static byte[] form(String edge, boolean slim, byte[] picture) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n--" + edge
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(picture);
        out.write(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
