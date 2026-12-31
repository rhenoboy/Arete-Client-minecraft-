package io.github.rhenoboy.arete.ui;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** The words on Arete's own screens. They are English, whatever language Minecraft is set to. */
public final class Words {
    private static final Map<String, String> ENGLISH = load();

    private Words() {
    }

    public static Component of(String key, Object... with) {
        return Component.literal(get(key, with));
    }

    public static boolean has(String key) {
        return ENGLISH.containsKey(key);
    }

    public static String get(String key, Object... with) {
        String text = ENGLISH.get(key);
        if (text == null) {
            return key;
        }
        Object[] english = new Object[with.length];
        for (int i = 0; i < with.length; i++) {
            english[i] = with[i] instanceof Component part ? english(part) : with[i];
        }
        return with.length == 0 ? text : String.format(text, english);
    }

    /** A text that Minecraft made, in English. Text that a server or player wrote stays as it is. */
    public static String english(Component text) {
        if (text.getContents() instanceof TranslatableContents words && ENGLISH.containsKey(words.getKey())) {
            StringBuilder all = new StringBuilder(get(words.getKey(), words.getArgs()));
            text.getSiblings().forEach(part -> all.append(english(part)));
            return all.toString();
        }
        return text.getString();
    }

    private static Map<String, String> load() {
        Map<String, String> words = new HashMap<>();
        for (String mod : new String[] {"minecraft", "arete"}) {
            String file = "/assets/" + mod + "/lang/en_us.json";
            try (InputStream in = (mod.equals("arete") ? Words.class : Minecraft.class).getResourceAsStream(file)) {
                Language.loadFromJson(in, words::put);
            } catch (IOException | RuntimeException e) {
                AreteUi.LOG.error("Could not read {}", file, e);
            }
        }
        return words;
    }
}
