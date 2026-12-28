package io.github.rhenoboy.arete.ui.music;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Letters;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.draw.SkyText;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The words of the song in the sky, big and round. They stand far away in the world, so hills and trees cover them. A
 * line comes up from behind the land, and the dot of the logo jumps along with the words.
 */
public final class SkyLyrics {
    /** Seen from the player: how wide a line may be and how high the letters are, as a part of the distance. */
    private static final float WIDEST = 1.2f;
    private static final float LETTERS = 0.17f;
    private static final float SMALLEST = 0.07f;
    /** Letters smaller than this go on two rows. */
    private static final float TOO_SMALL = 0.11f;
    /** How high the line stands. The first where the land leaves enough of it to read. */
    private static final float[] HEIGHTS = {0.12f, 0.22f, 0.34f, 0.48f, 0.66f};
    /** From one row to the next. The dot needs its place between them. */
    private static final float ROW = 1.4f;
    private static final int LOOKS = 9;
    private static final int ENOUGH = 6;
    /** Turned further away than this, the next line comes where you look. */
    private static final float AWAY = 30;
    private static final float COMING = 450;
    /** On a picture: the biggest letters, and those smaller than this go on two rows. */
    private static final float FLAT_LETTERS = 62;
    private static final float FLAT_TWO_ROWS = 44;
    /** How high a capital letter is. */
    private static final float CAPITAL = 0.7f;

    private record Word(String text, float x, int row) {
    }

    /** Where every word of a line goes, for letters of size 1. */
    private record Laid(Lyrics.Line line, List<String> rows, List<Word> words, float widest) {
    }

    private static Laid laid;
    private static Laid flat;
    private static float flatWide;
    private static float yaw = Float.NaN;
    /** 0 when there is no room in the sky, like in a cave. */
    private static float height;

    private SkyLyrics() {
    }

    /** The line that is sung now, when it can't stand in the sky. Null when it does. */
    static String elsewhere(Music.Song song) {
        if (AreteUi.SETTINGS.lyrics && song.lyrics() == null && Music.saysMissing()) {
            return Words.get("arete.music.nolyrics");
        }
        Lyrics.Line line = song.lyrics() == null || !AreteUi.SETTINGS.lyrics ? null : song.lyrics().at(song.now());
        // The sky gets a new line a moment later than this asks for it
        return line == null || song.now() - line.from() < 150 || laid != null && laid.line == line && height > 0 ? null : line.text();
    }

    public static void draw(PoseStack pose, SubmitNodeCollector out) {
        Minecraft mc = Minecraft.getInstance();
        Music.Song song = Music.song();
        if (song == null || song.lyrics() == null || !AreteUi.SETTINGS.lyrics || mc.level == null || mc.player == null) {
            return;
        }
        long now = song.now();
        Lyrics.Line line = song.lyrics().at(now);
        if (line == null || !SkyText.has(line.text())) {
            laid = null;
            return;
        }
        if (laid == null || laid.line != line) {
            float looks = mc.player.getYRot();
            if (Float.isNaN(yaw) || Math.abs(Mth.wrapDegrees(looks - yaw)) > AWAY) {
                yaw = looks;
            }
            laid = lay(line, WIDEST / TOO_SMALL);
            height = room(mc, laid);
        }
        if (height == 0) {
            return;
        }

        float far = far(mc), size = far * letters(laid);
        float in = Look.ease((now - line.from()) / COMING), gone = Math.clamp((line.to() - now) / COMING, 0, 1);
        double turn = Math.toRadians(yaw);
        Vector3f middle = new Vector3f((float) -Math.sin(turn) * far, far * height - (1 - in) * size, (float) Math.cos(turn) * far);
        SkyText.Sheet sheet = new SkyText.Sheet(middle, new Vector3f((float) -Math.cos(turn), 0, (float) -Math.sin(turn)));

        long day = Math.floorMod(mc.level.getOverworldClockTime(), 24000L);
        boolean dark = mc.level.dimension() != Level.OVERWORLD || day > 12800 && day < 23200;
        int color = Look.fade(color(song, dark), Math.min(in, gone));
        float step = size * ROW, top = (laid.rows.size() - 1) * step;
        for (int row = 0; row < laid.rows.size(); row++) {
            SkyText.text(pose, out, sheet, laid.rows.get(row), 0, top - row * step, size, color);
        }
        // A little closer than the letters, so that it never goes behind them
        SkyText.Sheet front = new SkyText.Sheet(new Vector3f(middle).mul(0.99f), sheet.right());
        Dot dot = dot(laid, now);
        SkyText.dot(pose, out, front, dot.x * size, top + dot.y * size, size * dot.wide, Look.fade(Look.GOLD, Math.min(in, gone)));
    }

    private static float far(Minecraft mc) {
        if (mc.level.dimension() != Level.OVERWORLD) {
            // The fog of the Nether and the End swallows what is further away
            return 40;
        }
        return Math.clamp(mc.options.getEffectiveRenderDistance() * 16 * 0.45f, 48, 128);
    }

    private static float letters(Laid laid) {
        return Math.clamp(WIDEST / laid.widest, SMALLEST, LETTERS);
    }

    /** Looks along the line whether the land is in front of it. Once for every line. */
    private static float room(Minecraft mc, Laid laid) {
        Vec3 eye = mc.player.getEyePosition();
        double turn = Math.toRadians(yaw), far = far(mc);
        float size = letters(laid);
        for (float high : HEIGHTS) {
            int free = 0;
            for (int i = 0; i < LOOKS; i++) {
                double side = (i / (LOOKS - 1.0) - 0.5) * laid.widest * size, up = high + size * ((laid.rows.size() - 1) * ROW + 0.36);
                Vec3 to = eye.add(far * (-Math.sin(turn) - Math.cos(turn) * side), far * up, far * (Math.cos(turn) - Math.sin(turn) * side));
                if (mc.level.clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType()
                    == HitResult.Type.MISS) {
                    free++;
                }
            }
            if (free >= ENOUGH) {
                return high;
            }
        }
        return 0;
    }

    /** The place of the dot for letters of size 1, seen from the middle of the first row, where the letters stand. */
    private record Dot(float x, float y, float wide) {
    }

    /** Jumps from word to word. When each word is sung is not known, a longer word takes longer. */
    private static Dot dot(Laid laid, long now) {
        int letters = 0;
        for (Word word : laid.words) {
            letters += word.text.length() + 2;
        }
        float sung = (now - laid.line.from()) / (float) Math.max(1, laid.line.to() - laid.line.from()) * letters;
        int i = 0;
        while (i < laid.words.size() - 1 && sung > laid.words.get(i).text.length() + 2) {
            sung -= laid.words.get(i).text.length() + 2;
            i++;
        }
        Word word = laid.words.get(i), next = laid.words.get(Math.min(i + 1, laid.words.size() - 1)), at = word;
        float t = Math.clamp(sung / (word.text.length() + 2), 0, 1), up = 4 * t * (1 - t);
        float x = Mth.lerp(t, word.x, next.x), wide = 0.24f;
        if (next.row != word.row) {
            // Between two rows it does not fly through the letters: it goes away here and comes back there
            at = t < 0.5f ? word : next;
            x = at.x;
            wide *= Math.abs(1 - 2 * t);
            up = 0;
        }
        return new Dot(x, 1.02f + (at.row == 0 ? 0.38f : 0.12f) * up - at.row * ROW, wide);
    }

    /** On a picture of the sky. Whether there was something to draw. */
    public static boolean draw(Canvas canvas, float middle, float y, float wide) {
        Music.Song song = Music.song();
        if (song == null || song.lyrics() == null || !AreteUi.SETTINGS.lyrics) {
            return false;
        }
        long now = song.now();
        Lyrics.Line line = song.lyrics().at(now);
        if (line == null || !SkyText.has(line.text())) {
            return false;
        }
        if (flat == null || flat.line != line || flatWide != wide) {
            flat = lay(line, wide / FLAT_TWO_ROWS);
            flatWide = wide;
        }
        float size = Math.min(wide / flat.widest, FLAT_LETTERS), alpha = Math.min(Look.ease((now - line.from()) / COMING), Math.clamp((line.to() - now) / COMING, 0, 1));
        int color = Look.fade(color(song, false), alpha);
        float top = y - (flat.rows.size() - 1) * ROW * size / 2;
        for (int row = 0; row < flat.rows.size(); row++) {
            canvas.text(flat.rows.get(row), middle, top + row * ROW * size, size, Letters.WIDE, color, Canvas.Align.CENTER);
        }
        Dot dot = dot(flat, now);
        float dotWide = dot.wide * size, dotX = middle + dot.x * size, dotY = top + (CAPITAL / 2 - dot.y) * size;
        canvas.pill(dotX - dotWide / 2, dotY - dotWide / 2, dotWide, dotWide, Look.fade(Look.GOLD, alpha));
        return true;
    }

    private static int color(Music.Song song, boolean bright) {
        int light = Disc.color(song.cover());
        return bright ? light : Look.mix(light, 0xFF170A1E, 0.86f);
    }

    /** Text wider than this gets two rows. For letters of size 1. */
    private static Laid lay(Lyrics.Line line, float most) {
        String text = line.text();
        List<String> rows = new ArrayList<>(List.of(text));
        if (SkyText.width(text) > most && text.contains(" ")) {
            // Two rows, as equal as they can be
            int best = -1;
            float least = Float.MAX_VALUE;
            for (int at = text.indexOf(' '); at >= 0; at = text.indexOf(' ', at + 1)) {
                float wide = Math.max(SkyText.width(text.substring(0, at)), SkyText.width(text.substring(at + 1)));
                if (wide < least) {
                    least = wide;
                    best = at;
                }
            }
            rows = List.of(text.substring(0, best), text.substring(best + 1));
        }
        List<Word> words = new ArrayList<>();
        float widest = 0;
        for (int row = 0; row < rows.size(); row++) {
            String whole = rows.get(row);
            float width = SkyText.width(whole);
            widest = Math.max(widest, width);
            for (int from = 0; from < whole.length();) {
                int to = whole.indexOf(' ', from) < 0 ? whole.length() : whole.indexOf(' ', from);
                if (to > from) {
                    String word = whole.substring(from, to);
                    words.add(new Word(word, SkyText.width(whole.substring(0, from)) + SkyText.width(word) / 2 - width / 2, row));
                }
                from = to + 1;
            }
        }
        return new Laid(line, rows, words, widest);
    }
}
