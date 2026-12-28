package io.github.rhenoboy.arete.ui.music;

import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.screen.RoundButton;
import java.util.List;
import net.minecraft.client.gui.components.Tooltip;

/** A button on the song in the pause menu. */
public final class MusicButton extends RoundButton {
    private enum Does {
        PREVIOUS, PAUSE, NEXT
    }

    private final Does does;
    private boolean playing;

    private MusicButton(Does does) {
        super(Style.SOFT, null, Words.of("arete.music." + does.name().toLowerCase(java.util.Locale.ROOT)), () -> false, switch (does) {
            case PREVIOUS -> Music::previous;
            case PAUSE -> Music::pause;
            case NEXT -> Music::next;
        });
        this.does = does;
        this.playing = true;
        this.setTooltip(Tooltip.create(this.getMessage()));
    }

    /** The three of them on a card at x, y. They hide while nothing plays, see {@link #follow}. */
    public static List<MusicButton> all(float x, float y) {
        List<MusicButton> all = List.of(new MusicButton(Does.PREVIOUS), new MusicButton(Does.PAUSE), new MusicButton(Does.NEXT));
        for (int i = 0; i < all.size(); i++) {
            all.get(i).place(x + MusicPart.Card.buttonX(i), y + MusicPart.Card.buttonY(), MusicPart.Card.BUTTON, MusicPart.Card.BUTTON);
            all.get(i).follow(Music.song());
        }
        return all;
    }

    public void follow(Music.Song song) {
        this.visible = song != null;
        if (song == null) {
            return;
        }
        this.active = this.does == Does.PAUSE || (this.does == Does.NEXT ? song.next() : song.previous());
        if (this.does == Does.PAUSE && song.playing() != this.playing) {
            this.playing = song.playing();
            this.setMessage(Words.of(this.playing ? "arete.music.pause" : "arete.music.play"));
            this.setTooltip(Tooltip.create(this.getMessage()));
        }
    }

    @Override
    protected void draw(Canvas canvas) {
        this.drawFocus(canvas);
        canvas.pill(this.left, this.top, this.wide, this.high, Look.mix(Look.CARD, Look.CARD_HOVER, this.glow));
        String icon = switch (this.does) {
            case PREVIOUS -> "previous";
            case PAUSE -> this.playing ? "pause" : "play";
            case NEXT -> "next";
        };
        canvas.icon(icon, this.left + this.wide / 2, this.top + this.high / 2, this.high * 0.46f, Look.TEXT);
    }
}
