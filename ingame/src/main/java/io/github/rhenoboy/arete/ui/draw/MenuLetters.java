package io.github.rhenoboy.arete.ui.draw;

import io.github.rhenoboy.arete.ui.AreteUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;

/**
 * The launcher's letters in Minecraft's own menus. Chat, signs, books and chests keep Minecraft's letters, because their
 * layout is made for those. Letters that ours do not have come from Minecraft too.
 */
public final class MenuLetters {
    private static final int MOST = 8;
    private static final FontDescription[] FONTS = new FontDescription[MOST + 1];
    private static boolean inFrame;
    private static boolean inMenu;

    static {
        for (int i = 1; i <= MOST; i++) {
            FONTS[i] = new FontDescription.Resource(Identifier.fromNamespaceAndPath("arete", "ui" + i));
        }
    }

    private MenuLetters() {
    }

    private static boolean suits(Screen screen) {
        return screen != null && !(screen instanceof AbstractContainerScreen) && !(screen instanceof ChatScreen)
            && !(screen instanceof AbstractSignEditScreen) && !(screen instanceof BookEditScreen)
            && !(screen instanceof BookViewScreen) && !(screen instanceof AbstractCommandBlockEditScreen);
    }

    public static void frame(boolean drawing) {
        inFrame = drawing;
    }

    public static void enter(Screen screen) {
        inMenu = suits(screen);
    }

    public static void leave() {
        inMenu = false;
    }

    /** While a menu is drawn, and between frames while a menu is open: that is when it measures its texts. */
    public static boolean active() {
        var mc = Minecraft.getInstance();
        return AreteUi.SETTINGS.letters && mc != null && mc.isSameThread() && (inMenu || !inFrame && suits(mc.gui.screen()));
    }

    /** One for every GUI scale, so a letter always has as many pixels as it takes on the screen. */
    private static FontDescription font() {
        return FONTS[Math.clamp((int) Minecraft.getInstance().getWindow().getGuiScale(), 1, MOST)];
    }

    /** The font to use for this one, or null to leave it. */
    public static FontDescription instead(FontDescription font) {
        return FontDescription.DEFAULT.equals(font) && active() ? font() : null;
    }

    public static boolean isOurs(FontDescription font) {
        for (FontDescription ours : FONTS) {
            if (font.equals(ours)) {
                return true;
            }
        }
        return false;
    }

    /** Text is drawn after the menu is done, so it has to remember its letters. */
    public static FormattedCharSequence remember(FormattedCharSequence text) {
        FontDescription font = font();
        return sink -> text.accept((position, style, letter) -> sink.accept(position, swap(style, font), letter));
    }

    private static Style swap(Style style, FontDescription font) {
        return FontDescription.DEFAULT.equals(style.getFont()) ? style.withFont(font) : style;
    }

    /** Our letters, with Minecraft's for what is missing. */
    public record Mixed(GlyphSource ours, GlyphSource theirs) implements GlyphSource {
        @Override
        public BakedGlyph getGlyph(int letter) {
            return (Letters.MEDIUM.has(letter) ? this.ours : this.theirs).getGlyph(letter);
        }

        @Override
        public BakedGlyph getRandomGlyph(RandomSource random, int width) {
            return this.theirs.getRandomGlyph(random, width);
        }
    }
}
