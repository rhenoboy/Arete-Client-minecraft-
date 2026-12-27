package io.github.rhenoboy.arete.ui.mods;

import io.github.rhenoboy.arete.ui.AreteUi;
import io.github.rhenoboy.arete.ui.Words;
import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Pixels;
import io.github.rhenoboy.arete.ui.draw.Textures;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModDependency;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/** A mod that is loaded, or one that the launcher has turned off. */
public final class Installed extends Entry {
    private static final int ICON = 128;
    private static final Set<String> SKIP = Set.of("java", "minecraft", "fabricloader", "arete-ui");
    /** Mods that other mods are built on, but that do not say so themselves. */
    private static final Set<String> HELPERS = Set.of("fabric-api", "fabric-language-kotlin", "modmenu", "forgeconfigapiport");
    private static List<Installed> all;

    private final ModContainer mod;
    private final Launcher.Known known;
    private final List<Installed> neededBy = new ArrayList<>();
    private final CompletableFuture<Icon> icon;

    /** The picture of a mod and the color that fits with it. */
    public record Icon(Pixels pixels, int color) {
    }

    private Installed(String id, String name, Kind kind, ModContainer mod, Launcher.Known known) {
        super(id, name, kind);
        this.mod = mod;
        this.known = known;
        this.icon = CompletableFuture.supplyAsync(this::readIcon);
    }

    /** Every mod by name. The launcher can tell more about them while the game runs. */
    static List<Installed> list() {
        if (!Launcher.refresh() && all != null) {
            return all;
        }
        List<Launcher.Known> known = new ArrayList<>(Launcher.mods());
        List<Installed> found = new ArrayList<>();
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            var data = mod.getMetadata();
            if (SKIP.contains(data.getId()) || data.getType().equals("builtin") || mod.getContainingMod().isPresent()
                || data.getId().startsWith("fabric-") && !HELPERS.contains(data.getId())) {
                continue;
            }
            Launcher.Known same = known.stream().filter(one -> one.ids().contains(data.getId())).findFirst().orElse(null);
            known.remove(same);
            found.add(new Installed(data.getId(), data.getName(), isHelper(mod) ? Kind.HELPER : Kind.MOD, mod, same));
        }
        for (Launcher.Known off : known) {
            if (!off.enabled() && !off.locked()) {
                found.add(new Installed(off.ids().isEmpty() ? off.key() : off.ids().getFirst(), off.name(), Kind.MOD, null, off));
            }
        }
        for (Installed one : found) {
            if (one.mod != null) {
                Set<String> gives = new HashSet<>();
                gives(one.mod, gives);
                for (Installed other : found) {
                    if (other != one && other.mod != null && needs(other.mod, gives)) {
                        one.neededBy.add(other);
                    }
                }
            }
        }
        found.sort(Comparator.comparing(one -> one.name, String.CASE_INSENSITIVE_ORDER));
        all = List.copyOf(found);
        return all;
    }

    private static boolean isHelper(ModContainer mod) {
        var data = mod.getMetadata();
        CustomValue menu = data.getCustomValue("modmenu");
        if (menu != null && menu.getType() == CustomValue.CvType.OBJECT) {
            CustomValue badges = menu.getAsObject().get("badges");
            if (badges != null && badges.getType() == CustomValue.CvType.ARRAY) {
                for (CustomValue badge : badges.getAsArray()) {
                    if (badge.getType() == CustomValue.CvType.STRING && badge.getAsString().equals("library")) {
                        return true;
                    }
                }
            }
        }
        return HELPERS.contains(data.getId());
    }

    /** The ids of a mod and of the mods inside it. */
    private static void gives(ModContainer mod, Set<String> ids) {
        ids.add(mod.getMetadata().getId());
        ids.addAll(mod.getMetadata().getProvides());
        mod.getContainedMods().forEach(inside -> gives(inside, ids));
    }

    private static boolean needs(ModContainer mod, Set<String> ids) {
        Set<String> own = new HashSet<>();
        gives(mod, own);
        return needs(mod, ids, own);
    }

    private static boolean needs(ModContainer mod, Set<String> ids, Set<String> own) {
        for (ModDependency on : mod.getMetadata().getDependencies()) {
            if (on.getKind() == ModDependency.Kind.DEPENDS && ids.contains(on.getModId()) && !own.contains(on.getModId())) {
                return true;
            }
        }
        return mod.getContainedMods().stream().anyMatch(inside -> needs(inside, ids, own));
    }

    /** The mods that stop working without this one. */
    private List<Installed> waiting() {
        return this.neededBy.stream().filter(Installed::isOn).toList();
    }

    @Override
    public String about() {
        String text = this.mod != null ? this.mod.getMetadata().getDescription() : this.known.description();
        return text == null || text.isBlank() ? Words.get("arete.mod.no_about") : text;
    }

    @Override
    public String made() {
        if (this.mod == null) {
            return null;
        }
        var data = this.mod.getMetadata();
        String version = data.getVersion().getFriendlyString().replaceFirst("[+].*", "");
        String people = data.getAuthors().stream().map(Person::getName).limit(2).collect(Collectors.joining(", "));
        return people.isEmpty() ? version : Words.get("arete.mod.made", version, people);
    }

    @Override
    public boolean isOn() {
        return this.known == null ? this.mod != null : this.known.wanted();
    }

    /** False when an older launcher started the game: it can't turn mods on or off for us. */
    public boolean hasSwitch() {
        return this.known != null;
    }

    /** True when a restart is needed for what the player chose. */
    public boolean waits() {
        return this.known != null && this.known.wanted() != this.known.enabled();
    }

    @Override
    public boolean canSwitch() {
        return this.known != null && !this.known.locked() && (!this.isOn() || this.waiting().isEmpty());
    }

    @Override
    public void flip() {
        this.known.want(!this.known.wanted());
    }

    @Override
    public String note() {
        List<Installed> waiting = this.waiting();
        if (this.waits()) {
            return Words.get(this.known.wanted() ? "arete.mod.on_later" : "arete.mod.off_later");
        }
        if (!waiting.isEmpty()) {
            String first = waiting.getFirst().name;
            return waiting.size() == 1 ? Words.get("arete.mod.needed", first) : waiting.size() == 2
                ? Words.get("arete.mod.needed.two", first, waiting.get(1).name)
                : Words.get("arete.mod.needed.more", first, waiting.size() - 1);
        }
        return this.known == null ? Words.get("arete.mod.launcher") : this.known.locked() ? Words.get("arete.mod.locked") : null;
    }

    @Override
    public boolean hasSettings() {
        return this.mod != null && ModSettings.has(this.mod);
    }

    @Override
    public Screen settings(Screen parent) {
        return ModSettings.open(this.mod, parent);
    }

    private Icon readIcon() {
        try {
            Path file = null;
            if (this.mod != null) {
                file = this.mod.getMetadata().getIconPath(ICON).flatMap(this.mod::findPath).orElse(null);
            }
            if (file == null && this.known != null && this.known.icon() != null) {
                file = Path.of(this.known.icon());
            }
            if (file == null) {
                return null;
            }
            Pixels all = Pixels.decode(Files.readAllBytes(file));
            int side = Math.min(all.width(), all.height());
            Pixels square = all.cut((all.width() - side) / 2, (all.height() - side) / 2, side, side);
            Pixels small = side > ICON * 2 ? square.scaled(ICON * 2, ICON * 2) : square;
            return new Icon(small, small.mainColor());
        } catch (IOException | InvalidPathException e) {
            AreteUi.LOG.debug("No picture for {}", this.id, e);
            return null;
        }
    }

    /** Null while it is being read, and when the mod has none. */
    public Icon icon() {
        return this.icon.isDone() && !this.icon.isCompletedExceptionally() ? this.icon.join() : null;
    }

    public Identifier picture(Canvas canvas, Icon icon, float size) {
        int px = canvas.pixels(size);
        // Pixel art stays sharp when it gets bigger
        return Textures.keep("mod/" + this.id + "/" + px, () -> icon.pixels.scaled(px, px).rounded(px * 0.24f));
    }
}
