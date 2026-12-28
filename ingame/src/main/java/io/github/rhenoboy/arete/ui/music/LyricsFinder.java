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
import java.util.regex.Pattern;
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
    /** `Song - Slowed`, `Song (sped up)`, `Song slowed + reverb` */
    private static final Pattern OTHER_SPEED = Pattern.compile(
        "(?i)\\s*(?:[(\\[][^)\\]]*\\b(?:slowed|sped[ -]up|speed[ -]up)\\b[^)\\]]*[)\\]]"
            + "|\\s-\\s[^-]*\\b(?:slowed|sped[ -]up|speed[ -]up)\\b.*|\\s(?:(?:super|ultra)\\s)?(?:slowed|sped[ -]up|speed[ -]up)\\b.*)");
    /** How much longer or shorter such a song can be than the normal one. */
    private static final double SLOWEST = 1.7, FASTEST = 0.55;
    private static final Map<String, Optional<Lyrics>> FOUND = new LinkedHashMap<>(16, 0.75f, true);
    private static ExecutorService thread;
    private static HttpClient http;

    private LyricsFinder() {
    }

    /**
     * Then gets the lyrics on the game's own thread, empty when there are none and null when it could not ask. Length in
     * milliseconds, 0 if not known.
     */
    static void find(String title, String artist, long length, Consumer<Optional<Lyrics>> then) {
        String key = artist + "\n" + title + "\n" + length / 1000;
        Optional<Lyrics> known = FOUND.get(key);
        if (known != null) {
            then.accept(known);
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
                // No internet, or the site is down: it tries again later
                AreteUi.LOG.info("Could not look for lyrics: {}", e.toString());
                sure = false;
            } catch (InterruptedException e) {
                return;
            }
            Optional<Lyrics> lyrics = sure ? Optional.ofNullable(found) : null;
            Minecraft.getInstance().execute(() -> {
                if (lyrics != null) {
                    FOUND.put(key, lyrics);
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
        String normal = OTHER_SPEED.matcher(title).replaceFirst("").strip();
        return seconds <= 0 || normal.isEmpty() || normal.equals(title) ? null : otherSpeed(normal, artist, seconds);
    }

    /** The words of the normal song, slower or faster so that they fit. */
    private static Lyrics otherSpeed(String title, String artist, double seconds) throws IOException, InterruptedException {
        JsonElement many = ask("/api/search?track_name=" + coded(title) + "&artist_name=" + coded(artist));
        // The list also has long and live versions: the length that most have is the normal song
        Map<Long, Integer> lengths = new LinkedHashMap<>();
        Map<Long, String> texts = new LinkedHashMap<>();
        for (JsonElement one : many == null ? new JsonArray() : many.getAsJsonArray()) {
            JsonElement synced = one.getAsJsonObject().get("syncedLyrics"), length = one.getAsJsonObject().get("duration");
            if (synced == null || synced.isJsonNull() || length == null || length.isJsonNull() || length.getAsDouble() < 1) {
                continue;
            }
            long whole = Math.round(length.getAsDouble());
            lengths.merge(whole, 1, Integer::sum);
            texts.putIfAbsent(whole, synced.getAsString());
        }
        long normal = 0;
        for (Map.Entry<Long, Integer> length : lengths.entrySet()) {
            if (normal == 0 || length.getValue() > lengths.get(normal)) {
                normal = length.getKey();
            }
        }
        double speed = normal == 0 ? 0 : seconds / normal;
        Lyrics lyrics = speed < FASTEST || speed > SLOWEST ? null : Lyrics.parse(texts.get(normal));
        return lyrics == null ? null : lyrics.stretched(speed);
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
