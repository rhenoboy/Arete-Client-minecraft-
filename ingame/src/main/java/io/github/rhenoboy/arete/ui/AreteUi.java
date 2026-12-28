package io.github.rhenoboy.arete.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.rhenoboy.arete.ui.hud.Clicks;
import io.github.rhenoboy.arete.ui.music.Music;
import io.github.rhenoboy.arete.ui.music.SkyLyrics;
import io.github.rhenoboy.arete.ui.party.PartyScreen;
import io.github.rhenoboy.arete.ui.party.Social;
import io.github.rhenoboy.arete.ui.photos.Photos;
import io.github.rhenoboy.arete.ui.screen.Backdrop;
import io.github.rhenoboy.arete.ui.screen.ModsScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.MixinEnvironment;

public final class AreteUi implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Arete UI");
    public static final Settings SETTINGS = Settings.load();
    public static final KeyMapping.Category KEYS =
        KeyMapping.Category.register(Identifier.fromNamespaceAndPath("arete", "arete"));

    @Override
    public void onInitializeClient() {
        Backdrop.prepare();
        KeyMapping menu = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.arete.menu", InputConstants.KEY_RSHIFT, KEYS));
        KeyMappingHelper.registerKeyMapping(Photos.OPEN);
        KeyMappingHelper.registerKeyMapping(Photos.COPY);
        if (Social.exists()) {
            KeyMappingHelper.registerKeyMapping(PartyScreen.KEY);
            ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Social.stop());
        }
        if (Music.exists()) {
            for (KeyMapping key : java.util.List.of(Music.PAUSE, Music.NEXT, Music.PREVIOUS)) {
                KeyMappingHelper.registerKeyMapping(key);
            }
            LevelRenderEvents.COLLECT_SUBMITS.register(context -> SkyLyrics.draw(context.poseStack(), context.submitNodeCollector()));
            ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Music.stop());
        }
        if (Boolean.getBoolean("arete.check")) {
            // For testing: finds every change that does not fit this Minecraft version at the start of the game
            ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
                MixinEnvironment.getCurrentEnvironment().audit();
                LOG.info("All changes fit this Minecraft version");
            });
        }
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Clicks.tick();
            Social.tick();
            Music.tick();
            Photos.tick();
            while (PartyScreen.KEY.consumeClick()) {
                if (Social.on() && mc.gui.screen() == null) {
                    PartyScreen.open(null);
                }
            }
            while (menu.consumeClick()) {
                if (mc.gui.screen() == null) {
                    mc.gui.setScreen(new ModsScreen(null));
                }
            }
        });
    }
}
