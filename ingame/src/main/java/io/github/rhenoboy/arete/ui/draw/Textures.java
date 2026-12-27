package io.github.rhenoboy.arete.ui.draw;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
//#if 26.4
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
//#else
//$ import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif
import net.minecraft.resources.Identifier;

/** Pictures that the mod makes while the game runs. */
public final class Textures {
    private static final Map<String, Identifier> KEPT = new HashMap<>();
    private static final ArrayDeque<Waiting> LEAVING = new ArrayDeque<>();
    //#if 26.4
    private static final Map<Identifier, TextureResources> OPEN = new HashMap<>();
    //#endif
    private static int count;

    private record Waiting(Identifier id, long since) {
    }

    private Textures() {
    }

    /** Makes a picture once and keeps it. */
    public static Identifier keep(String name, Supplier<Pixels> make) {
        return keep(name, make, false);
    }

    public static Identifier keep(String name, Supplier<Pixels> make, boolean smooth) {
        Identifier id = KEPT.get(name);
        if (id == null) {
            id = upload(make.get(), smooth);
            KEPT.put(name, id);
        }
        return id;
    }

    public static Identifier upload(Pixels pixels, boolean smooth) {
        clean();
        NativeImage image = new NativeImage(pixels.width(), pixels.height(), false);
        for (int i = 0; i < pixels.argb().length; i++) {
            image.setPixel(i % pixels.width(), i / pixels.width(), pixels.argb()[i]);
        }
        Identifier id = Identifier.fromNamespaceAndPath("arete", "made/" + count++);
        FilterMode filter = smooth ? FilterMode.LINEAR : FilterMode.NEAREST;
        //#if 26.4
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(filter);
        TextureResources texture = TextureResources.from2dImage(id::toString, image, sampler);
        image.close();
        OPEN.put(id, texture);
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        //#else
        //$ Minecraft.getInstance().getTextureManager().register(id, new Made(id, image, filter));
        //#endif
        return id;
    }

    /** Lets go of a picture, a moment later because the frame of now may still show it. */
    public static void release(Identifier id) {
        if (id != null) {
            LEAVING.add(new Waiting(id, System.nanoTime()));
        }
    }

    private static void clean() {
        while (!LEAVING.isEmpty() && System.nanoTime() - LEAVING.peek().since > 2_000_000_000L) {
            Identifier id = LEAVING.poll().id;
            Minecraft.getInstance().getTextureManager().release(id);
            //#if 26.4
            TextureResources texture = OPEN.remove(id);
            if (texture != null) {
                texture.close();
            }
            //#endif
        }
    }
    //#if 26.4
    //#else
    //$
    //$ private static class Made extends DynamicTexture {
    //$     Made(Identifier id, NativeImage image, FilterMode filter) {
    //$         super(id::toString, image);
    //$         this.sampler = RenderSystem.getSamplerCache().getClampToEdge(filter);
    //$     }
    //$ }
    //#endif
}
