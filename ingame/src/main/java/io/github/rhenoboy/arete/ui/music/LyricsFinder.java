package io.github.rhenoboy.arete.ui.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.rhenoboy.arete.ui.AreteUi;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Finds the words of a song: first a file of the player, `lyrics/artist - title.lrc` in the game folder, then LRCLIB, a
 * free list made by volunteers. Only runs while the player has turned lyrics on. LRCLIB gets the name, the artist and the
 * length of the song, and nothing about the player. Nothing it sends is saved on the disk.
 */
final class LyricsFinder {
    private static final String SITE = System.getProperty("arete.lyrics.site", "https://lrclib.net");
    private static final Path FILES = FabricLoader.getInstance().getGameDir().resolve("lyrics");
    private static final Duration PATIENCE = Duration.ofSeconds(15);
    private static final int KEEP = 50;
    /** A version of the song with another length has its words at other moments. In seconds. */
    private static final double SAME_LENGTH = 3;
    private static final Map<String, Optional<Lyrics>> FOUND = new LinkedHashMap<>(16, 0.75f, true);
    private static ExecutorService thread;
    private static HttpClient http;

    private LyricsFinder() {
    }

    /** Then gets the lyrics on the game's own thread, or null when there are none. Length in milliseconds, 0 if not known. */
    static void find(String title, String artist, long length, Consumer<Lyrics> then) {
        String key = artist + "\n" + title + "\n" + length / 1000;
        Optional<Lyrics> known = FOUND.get(key);
        if (known != null) {
            then.accept(known.orElse(null));
            return;
        }
        if (thread == null) {
            thread = Executors.newSingleThreadExecutor(work -> {
                Thread made = new Thread(work, "Arete lyrics");
                made.setDaemon(true);
                return made;
            });
        }
        thread.execute(() -> {
            Lyrics found = null;
            boolean sure = true;
            try {
                found = own(title, artist);
                if (found == null) {
                    found = online(title, artist, length / 1000.0);
                }
            } catch (IOException | RuntimeException e) {
                // No internet, or the site is down: the next time this song plays it tries again
                AreteUi.LOG.info("Could not look for lyrics: {}", e.toString());
                sure = false;
            } catch (InterruptedException e) {
                return;
            }
            Lyrics lyrics = found;
            boolean remember = sure;
            Minecraft.getInstance().execute(() -> {
                if (remember) {
                    FOUND.put(key, Optional.ofNullable(lyrics));
                    if (FOUND.size() > KEEP) {
                        FOUND.remove(FOUND.keySet().iterator().next());
                    }
                }
                then.accept(lyrics);
            });
        });
    }

    private static Lyrics own(String title, String artist) throws IOException {
        Path file = FILES.resolve((artist + " - " + title).replaceAll("[\\\\/:*?\"<>|]", "_") + ".lrc");
        return Files.isRegularFile(file) ? Lyrics.parse(Files.readString(file)) : null;
    }

    private static Lyrics online(String title, String artist, double seconds) throws IOException, InterruptedException {
        String song = "track_name=" + coded(title) + "&artist_name=" + coded(artist);
        if (seconds > 0) {
            JsonElement exact = ask("/api/get?" + song + "&duration=" + Math.round(seconds));
            Lyrics lyrics = exact == null ? null : words(exact.getAsJsonObject(), seconds);
            if (lyrics != null) {
                return lyrics;
            }
        }
        JsonElement many = ask("/api/search?" + song);
        for (JsonElement one : many == null ? new JsonArray() : many.getAsJsonArray()) {
            Lyrics lyrics = words(one.getAsJsonObject(), seconds);
            if (lyrics != null) {
                return lyrics;
            }
        }
        return null;
    }

    private static Lyrics words(JsonObject song, double seconds) {
        JsonElement synced = song.get("syncedLyrics"), length = song.get("duration");
        if (synced == null || synced.isJsonNull()
            || seconds > 0 && length != null && !length.isJsonNull() && Math.abs(length.getAsDouble() - seconds) > SAME_LENGTH) {
            return null;
        }
        return Lyrics.parse(synced.getAsString());
    }

    private static String coded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** Null when the site does not know the song. */
    private static JsonElement ask(String path) throws IOException, InterruptedException {
        if (http == null) {
            http = HttpClient.newBuilder().connectTimeout(PATIENCE).followRedirects(HttpClient.Redirect.NORMAL).build();
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(SITE + path)).timeout(PATIENCE)
            .header("User-Agent", "minecraft-lyrics-mod/1").build();
        HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (answer.statusCode() == 404) {
            return null;
        }
        if (answer.statusCode() != 200) {
            throw new IOException("the site answers " + answer.statusCode());
        }
        return JsonParser.parseString(answer.body());
    }
}
